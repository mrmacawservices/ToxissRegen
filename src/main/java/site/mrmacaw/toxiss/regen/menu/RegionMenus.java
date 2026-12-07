package site.mrmacaw.toxiss.regen.menu;

import java.util.Map;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import site.mrmacaw.toxiss.core.api.config.ConfigFile;
import site.mrmacaw.toxiss.core.api.menu.Menu;
import site.mrmacaw.toxiss.core.api.menu.MenuTemplate;
import site.mrmacaw.toxiss.regen.ToxissRegenPlugin;
import site.mrmacaw.toxiss.regen.region.Region;

/** The manage and delete-confirm menus, laid out in {@code menus.yml}. */
public final class RegionMenus {

    private final ToxissRegenPlugin plugin;
    private final ConfigFile file;
    private MenuTemplate manage;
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
        confirm = template("confirm");
    }

    private MenuTemplate template(String path) {
        MenuTemplate template = plugin.core().menus().template(plugin, file, path);
        template.problems().forEach(problem -> plugin.getLogger().warning(problem));
        return template;
    }

    public void manage(Player player, Region region) {
        boolean runnable = region.valid() && plugin.worldEdit().hasSchematic(region.name());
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
                .item("selection", corners(region), click -> {
                    Location[] box = plugin.worldEdit().selection(player);
                    if (box == null) {
                        player.sendRichMessage(ToxissRegenPlugin.PREFIX + " <gray>→ Select the arena with //wand first (left and right click two corners).</gray>");
                        return;
                    }
                    click.menu().close();
                    plugin.regions().bounds(region.name(), box[0], box[1]);
                    plugin.tasks().capture(region, player);
                })
                .item("back", Map.of(), click -> click.menu().close())
                .item("delete", Map.of(), click -> confirmDelete(player, region));
        if (region.valid()) {
            menu.item("resave", Map.of(), click -> {
                click.menu().close();
                plugin.tasks().capture(region, player);
            });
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

    private void confirmDelete(Player player, Region region) {
        confirm.create(player)
                .item("accept", Map.of(), click -> {
                    plugin.regions().delete(region.name());
                    player.sendRichMessage(ToxissRegenPlugin.PREFIX + " <gray>→ The region has been deleted.</gray>");
                    click.menu().close();
                })
                .item("cancel", Map.of(), click -> manage(player, region))
                .open();
    }

    /** min and max as "x, y, z", and the world, for the selection item's lore. */
    private static Map<String, String> corners(Region region) {
        if (!region.valid()) {
            return Map.of("min", "None", "max", "None", "world", "None");
        }
        return Map.of("min", block(region.min()), "max", block(region.max()), "world", region.min().getWorld().getName());
    }

    private static String block(Location point) {
        return point.getBlockX() + ", " + point.getBlockY() + ", " + point.getBlockZ();
    }
}
