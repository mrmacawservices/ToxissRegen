package site.mrmacaw.toxiss.regen.region;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import site.mrmacaw.toxiss.regen.ToxissRegenPlugin;

/** After a point is picked in the define menu, the player's next (shift) left click sets it. */
public final class SelectionListener implements Listener {

    private record Pending(String region, Region.Point point) { }

    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();

    private final ToxissRegenPlugin plugin;

    public SelectionListener(ToxissRegenPlugin plugin) {
        this.plugin = plugin;
    }

    /** Waits for the player to click where the point goes. */
    public static void await(Player player, Region region, Region.Point point) {
        PENDING.put(player.getUniqueId(), new Pending(region.name(), point));
        String word = switch (point) {
            case MIN -> "minimum";
            case CENTER -> "center";
            case MAX -> "maximum";
        };
        player.sendRichMessage(ToxissRegenPlugin.PREFIX + " <gray>→ Shift + Left-Click to set the " + word + " at your location.</gray>");
        player.showTitle(Title.title(
                ToxissRegenPlugin.instance().core().messages().parse("<gradient:#8c75a5:#f46c90>ᴡᴀɪᴛɪɴɢ...</gradient>"),
                ToxissRegenPlugin.instance().core().messages().parse("<gray>ꜱʜɪꜰᴛ + ʟᴇꜰᴛ-ᴄʟɪᴄᴋ</gray>"),
                Title.Times.times(Duration.ZERO, Duration.ofSeconds(500), Duration.ZERO)));
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Action action = event.getAction();
        if (!(action == Action.LEFT_CLICK_BLOCK || action == Action.LEFT_CLICK_AIR && player.isSneaking())) {
            return;
        }
        Pending pending = PENDING.remove(player.getUniqueId());
        if (pending == null) {
            return;
        }
        event.setCancelled(true);
        Region region = plugin.regions().region(pending.region());
        if (region == null) {
            player.resetTitle();
            return;
        }
        plugin.regions().point(region.name(), pending.point(), player.getLocation());
        player.playSound(Sound.sound(Key.key("minecraft:entity.shulker.teleport"), Sound.Source.MASTER, 1.0f, 3.0f));
        player.sendRichMessage(ToxissRegenPlugin.PREFIX + " <gray>→ Set " + pending.point().name().toLowerCase(Locale.ROOT) + " to your location!</gray>");
        player.showTitle(Title.title(
                plugin.core().messages().parse("<b><gradient:#8c75a5:#f46c90>ꜱᴜᴄᴄᴇꜱꜱ</gradient></b>"),
                plugin.core().messages().parse("<gray>ʟᴏᴄᴀᴛɪᴏɴ ʜᴀꜱ ʙᴇᴇɴ ꜱᴇᴛ!</gray>"),
                Title.Times.times(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(1))));
        plugin.schedulers().runEntityLater(player, () -> plugin.menus().define(player, region), () -> { }, 10L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (PENDING.remove(event.getPlayer().getUniqueId()) != null) {
            event.getPlayer().resetTitle();
        }
    }
}
