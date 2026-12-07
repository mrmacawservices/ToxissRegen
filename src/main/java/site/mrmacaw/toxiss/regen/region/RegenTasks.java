package site.mrmacaw.toxiss.regen.region;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import site.mrmacaw.toxiss.core.api.config.ConfigFile;
import site.mrmacaw.toxiss.core.api.scheduler.TaskHandle;
import site.mrmacaw.toxiss.regen.ToxissRegenPlugin;
import site.mrmacaw.toxiss.regen.util.TimeFormatter;

/**
 * One repeating task per region: paste the schematic, then (on each player's own thread) lift
 * players in the arena to the top and tell them; warnings count down to the next paste.
 */
public final class RegenTasks {

    private final ToxissRegenPlugin plugin;
    private final Map<String, TaskHandle> tasks = new ConcurrentHashMap<>();
    private final Map<String, List<TaskHandle>> warnings = new ConcurrentHashMap<>();
    private final Map<String, Long> lastRun = new ConcurrentHashMap<>();

    public RegenTasks(ToxissRegenPlugin plugin) {
        this.plugin = plugin;
    }

    public void startAll() {
        plugin.regions().regions().forEach(region -> start(region.name()));
    }

    /** (Re)starts the region's task; does nothing unless it is defined, has a schematic and an interval. */
    public void start(String name) {
        Region region = plugin.regions().region(name);
        if (region == null || region.interval() <= 0 || !region.valid() || !plugin.worldEdit().hasSchematic(region.name())) {
            return;
        }
        stop(region.name());
        Duration interval = Duration.ofMillis(region.interval());
        tasks.put(region.name(), plugin.schedulers().runAsyncTimer(handle -> {
            lastRun.put(region.name(), System.currentTimeMillis());
            regenerate(region);
            warn(region);
        }, interval, interval));
        lastRun.put(region.name(), System.currentTimeMillis());
        warn(region);
    }

    public void stop(String name) {
        TaskHandle task = tasks.remove(name);
        if (task != null) {
            task.cancel();
        }
        cancelWarnings(name);
        lastRun.remove(name);
    }

    public void stopAll() {
        List.copyOf(tasks.keySet()).forEach(this::stop);
    }

    public boolean running(String name) {
        return tasks.containsKey(name);
    }

    /** Milliseconds to the next paste, or -1 when the region has no running task. */
    public long left(String name) {
        Region region = plugin.regions().region(name);
        Long last = region == null ? null : lastRun.get(region.name());
        return last == null ? -1 : Math.max(0, region.interval() - (System.currentTimeMillis() - last));
    }

    /** Saves the region's schematic from the world as it is now, then (re)starts its timer; tells the sender. */
    public void capture(Region region, CommandSender sender) {
        stop(region.name());
        long started = System.currentTimeMillis();
        TaskHandle progress = plugin.schedulers().runAsyncTimer(handle -> sender.sendRichMessage(ToxissRegenPlugin.PREFIX
                + " <gray>→ Still saving <gradient:#8c75a5:#f46c90>" + region.name() + "</gradient>... ("
                + (System.currentTimeMillis() - started) / 1000 + "s)</gray>"), Duration.ofSeconds(15), Duration.ofSeconds(15));
        plugin.worldEdit().save(region).thenAccept(saved -> {
            progress.cancel();
            if (!saved) {
                sender.sendRichMessage(ToxissRegenPlugin.PREFIX + " <gray>→ Could not save the schematic. See the console.</gray>");
                return;
            }
            start(region.name());
            sender.sendRichMessage(ToxissRegenPlugin.PREFIX + " <gray>→ Saved <gradient:#8c75a5:#f46c90>" + region.name()
                    + "</gradient>. It regenerates every <color:#f29db4>" + TimeFormatter.format(region.interval(), "h:m:s") + "</color>.</gray>");
        });
    }

    /** Pastes now; once done, handles the players inside. */
    public void regenerate(Region region) {
        plugin.worldEdit().paste(region).thenAccept(pasted -> {
            if (!pasted) {
                return;
            }
            ConfigFile config = plugin.config();
            playersIn(region, player -> {
                if (config.getBoolean("regeneration.teleport_to_top", true)) {
                    Location at = player.getLocation();
                    Location top = at.getWorld().getHighestBlockAt(at).getLocation().add(0.5, 1, 0.5);
                    top.setYaw(at.getYaw());
                    top.setPitch(at.getPitch());
                    player.teleportAsync(top);
                }
                if (config.getBoolean("broadcast.regenerated", true)) {
                    plugin.core().messages().configured(plugin, config, "messages.regenerated").send(player, name(region));
                    sound(player, "sounds.regeneration");
                }
            });
        });
    }

    /** Schedules the countdown warnings before the next paste (Blossom's steps). */
    private void warn(Region region) {
        cancelWarnings(region.name());
        if (!plugin.config().getBoolean("broadcast.regeneration_warning", true)) {
            return;
        }
        long intervalMs = region.interval();
        long intervalSec = intervalMs / 1000;
        List<Long> times;
        if (intervalSec >= 3600) {
            times = List.of(1800L, 600L, 300L, 60L, 10L);
        } else if (intervalSec >= 1800) {
            times = List.of(900L, 300L, 10L);
        } else if (intervalSec >= 600) {
            times = List.of(300L, 60L, 10L);
        } else if (intervalSec >= 300) {
            times = List.of(120L, 60L, 10L);
        } else {
            times = List.of(intervalSec / 2, 10L);
        }
        List<TaskHandle> scheduled = new ArrayList<>();
        for (long seconds : times) {
            long warningMs = seconds * 1000;
            if (warningMs >= intervalMs || seconds <= 0) {
                continue;
            }
            String time = seconds >= 3600 ? seconds / 3600 + "h" : seconds >= 60 ? seconds / 60 + "m" : seconds + "s";
            scheduled.add(plugin.schedulers().runAsyncLater(() -> playersIn(region, player -> {
                plugin.core().messages().configured(plugin, plugin.config(), "messages.regeneration_warning")
                        .send(player, name(region), Placeholder.unparsed("time", time));
                sound(player, "sounds.regeneration_warning");
            }), Duration.ofMillis(intervalMs - warningMs)));
        }
        warnings.put(region.name(), scheduled);
    }

    private void cancelWarnings(String name) {
        List<TaskHandle> old = warnings.remove(name);
        if (old != null) {
            old.forEach(TaskHandle::cancel);
        }
    }

    /** Runs the action on each online player's own thread if they are inside the region there. */
    private void playersIn(Region region, Consumer<Player> action) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.schedulers().runEntity(player, () -> {
                if (region.contains(player.getLocation())) {
                    action.accept(player);
                }
            }, () -> { });
        }
    }

    private static TagResolver name(Region region) {
        // Admins may colour display names, so they are parsed as MiniMessage (as Blossom did).
        return Placeholder.parsed("name", region.displayName());
    }

    /** Plays the sound configured at path, if enabled. */
    public void sound(Player player, String path) {
        ConfigFile config = plugin.config();
        if (!config.getBoolean(path + ".enabled", false)) {
            return;
        }
        try {
            player.playSound(Sound.sound(Key.key(config.getString(path + ".key", "")),
                    Sound.Source.valueOf(config.getString(path + ".source", "MASTER").toUpperCase(Locale.ROOT)),
                    (float) config.getDouble(path + ".volume", 1, 0, Float.MAX_VALUE), (float) config.getDouble(path + ".pitch", 1, 0, 10)));
        } catch (IllegalArgumentException bad) {
            plugin.getLogger().warning("Bad sound at " + path + ": " + bad.getMessage());
        }
    }
}
