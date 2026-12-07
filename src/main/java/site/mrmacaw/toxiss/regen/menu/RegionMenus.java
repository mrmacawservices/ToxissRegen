package site.mrmacaw.toxiss.regen.menu;

import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import site.mrmacaw.toxiss.core.api.config.ConfigFile;
import site.mrmacaw.toxiss.core.api.menu.Menu;
import site.mrmacaw.toxiss.core.api.menu.MenuTemplate;
import site.mrmacaw.toxiss.regen.ToxissRegenPlugin;
import site.mrmacaw.toxiss.regen.region.Region;
import site.mrmacaw.toxiss.regen.region.SelectionListener;

/** The manage, define, schematic format and delete-confirm menus, laid out in {@code menus.yml}. */
public final class RegionMenus {

    private final ToxissRegenPlugin plugin;
    private final ConfigFile file;
    private MenuTemplate manage;
    private MenuTemplate define;
    private MenuTemplate format;
    private MenuTemplate confirm;

    public RegionMenus(ToxissRegenPlugin plugin, ConfigFile file) {
        this.plugin = plugin;
        this.file = file;
        load();
    }

    public void reload() {
        file.reload();
        load();
    }

    private void load() {
        manage = template("manage");
        define = template("define");
        format = template("format");
        confirm = template("confirm");
    }

    private MenuTemplate template(String path) {
        MenuTemplate template = plugin.core().menus().template(plugin, file, path);
        template.problems().forEach(problem -> plugin.getLogger().warning(problem));
        return template;
    }

    public void manage(Player player, Region region) {
        boolean defined = region.valid();
        boolean runnable = defined && plugin.worldEdit().hasSchematic(region.name());
        Menu menu = manage.create(player)
                .values(Map.of("region", region.name(), "display", region.displayName()))
                .item("name", Map.of(), click -> TextPrompt.ask(plugin, player, "Renaming " + region.name(), "Enter new name", name -> {
                    try {
                        manage(player, plugin.regions().rename(region.name(), name));
                    } catch (IllegalArgumentException | IllegalStateException refused) {
                        player.sendRichMessage(ToxissRegenPlugin.PREFIX + " <gray>→ " + refused.getMessage().replace("<", "\\<") + "</gray>");
                    }
                }))
                .item("display", Map.of(), click -> TextPrompt.ask(plugin, player, "Editing display name of " + region.name(), "Enter new display name", display -> {
                    plugin.regions().display(region.name(), display);
                    manage(player, region);
                }))
                .item("define", Map.of(), click -> define(player, region))
                .item("back", Map.of(), click -> click.menu().close())
                .item("delete", Map.of(), click -> confirmDelete(player, region));
        if (defined) {
            menu.item("schematic", Map.of(), click -> format(player, region));
        } else {
            menu.item("schematic-undefined", Map.of(), null);
        }
        if (runnable) {
            String state = plugin.tasks().running(region.name()) ? "<green>Running</green>" : "<red>Not Running</red>";
            menu.item("task", Map.of("state", state), click -> {
                if (plugin.tasks().running(region.name())) {
                    plugin.tasks().stop(region.name());
                } else {
                    plugin.tasks().start(region.name());
                }
                manage(player, region);
            });
        } else {
            menu.item("task-unavailable", Map.of(), null);
        }
        menu.open();
    }

    public void define(Player player, Region region) {
        boolean locked = plugin.tasks().running(region.name());
        Menu menu = define.create(player).values(Map.of("region", region.name()));
        for (Region.Point point : Region.Point.values()) {
            String key = point.name().toLowerCase(java.util.Locale.ROOT) + (locked ? "-locked" : "");
            menu.item(key, coordinates(region.point(point)), click -> {
                if (plugin.tasks().running(region.name())) {
                    return;
                }
                click.menu().close();
                SelectionListener.await(player, region, point);
            });
        }
        menu.item("back", Map.of(), click -> manage(player, region)).open();
    }

    @SuppressWarnings("deprecation") // FAST is deprecated but still offered, as Blossom did
    public void format(Player player, Region region) {
        Menu menu = format.create(player).values(Map.of("region", region.name()));
        Map.of("fast", BuiltInClipboardFormat.FAST, "fast-v2", BuiltInClipboardFormat.FAST_V2, "fast-v3", BuiltInClipboardFormat.FAST_V3)
                .forEach((key, clipboardFormat) -> menu.item(key, Map.of(), click -> {
                    plugin.worldEdit().save(region, clipboardFormat);
                    manage(player, region);
                }));
        menu.item("back", Map.of(), click -> manage(player, region)).open();
    }

    private void confirmDelete(Player player, Region region) {
        confirm.create(player)
                .item("yes", Map.of(), click -> {
                    plugin.regions().delete(region.name());
                    player.sendRichMessage(ToxissRegenPlugin.PREFIX + " <gray>→ The region has been deleted.</gray>");
                    click.menu().close();
                })
                .item("no", Map.of(), click -> manage(player, region))
                .open();
    }

    private static Map<String, String> coordinates(Location point) {
        if (point == null) {
            return Map.of("x", "None", "y", "None", "z", "None", "world", "None");
        }
        return Map.of("x", Double.toString(point.getX()), "y", Double.toString(point.getY()), "z", Double.toString(point.getZ()),
                "world", point.getWorld() != null ? point.getWorld().getName() : "None");
    }
}
