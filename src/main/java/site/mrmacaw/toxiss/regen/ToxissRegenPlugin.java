package site.mrmacaw.toxiss.regen;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import site.mrmacaw.toxiss.core.api.ApiVersion;
import site.mrmacaw.toxiss.core.api.ToxissCore;
import site.mrmacaw.toxiss.core.api.ToxissPlugin;
import site.mrmacaw.toxiss.core.api.config.ConfigFile;
import site.mrmacaw.toxiss.core.api.permission.PermissionRenames;
import site.mrmacaw.toxiss.core.api.placeholder.PlaceholderRegistration;
import site.mrmacaw.toxiss.core.api.text.BrandRenames;
import site.mrmacaw.toxiss.regen.command.RegenCommand;
import site.mrmacaw.toxiss.regen.menu.RegionMenus;
import site.mrmacaw.toxiss.regen.region.RegenTasks;
import site.mrmacaw.toxiss.regen.region.RegionManager;
import site.mrmacaw.toxiss.regen.region.SelectionListener;
import site.mrmacaw.toxiss.regen.region.WorldEditBridge;
import site.mrmacaw.toxiss.regen.util.TimeFormatter;

/**
 * ToxissRegen: regenerates arenas from FastAsyncWorldEdit schematics on a timer. Ported from
 * Blossom (Darkxx14) onto ToxissCore; the owner accepted that Blossom ships no licence.
 *
 * <p>Not {@code final}: MockBukkit loads plugins through a generated subclass in tests.
 */
public class ToxissRegenPlugin extends ToxissPlugin {

    /** Every player-facing header uses this, in Blossom's formatting with the Toxiss feature name. */
    public static final String PREFIX = "<b><gradient:#8c75a5:#f46c90>Regen</gradient></b>";
    public static final String ADMIN = "toxissregen.admin";

    private static ToxissRegenPlugin instance;

    private ConfigFile config;
    private RegionManager regions;
    private RegenTasks tasks;
    private WorldEditBridge worldEdit;
    private RegionMenus menus;
    private PlaceholderRegistration placeholder;

    @Override
    protected ApiVersion requiredApiVersion() {
        return new ApiVersion(1, 8, 0);
    }

    @Override
    protected Map<String, String> permissionRenames() {
        return PermissionRenames.of("blossom.", "toxissregen.");
    }

    @Override
    protected Map<String, String> brandRenames() {
        return BrandRenames.of("Blossom", "Regen", "/blossom", "/regen", "%blossom_", "%toxissregen_");
    }

    @Override
    protected void enable(ToxissCore core) throws IOException {
        instance = this;
        importBlossom();
        config = core.configs().load(this, "config.yml");
        regions = new RegionManager(this);
        worldEdit = new WorldEditBridge(this);
        tasks = new RegenTasks(this);
        menus = new RegionMenus(this, core.configs().load(this, "menus.yml"));

        getServer().getPluginManager().registerEvents(new SelectionListener(this), this);
        core.commands().declare(this, "regen", List.of());
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(new RegenCommand(this).build(), "Arena regeneration"));
        placeholder = core.placeholders().register(this, "toxissregen", (player, params) -> {
            if (!params.startsWith("interval_")) {
                return "";
            }
            try {
                return TimeFormatter.format(tasks.left(params.substring("interval_".length())), config.getString("placeholders.interval.format", "h:m:s"));
            } catch (IllegalArgumentException badPattern) {
                return "";
            }
        });

        tasks.startAll();
    }

    @Override
    protected void disable() {
        if (placeholder != null) {
            placeholder.unregister();
        }
        if (tasks != null) {
            tasks.stopAll();
        }
        if (regions != null) {
            regions.shutdown();
        }
        instance = null;
    }

    /** Reloads the config and menu files. */
    public void reload() {
        config.reload();
        menus.reload();
    }

    /** Logs when {@code debug} is on. */
    public void debug(String message) {
        if (config.getBoolean("debug", false)) {
            getLogger().info(message);
        }
    }

    /**
     * Copies a Blossom install's config, regions and schematics on the first start, so live arenas
     * carry over. Blossom's own folder is left as it was.
     */
    private void importBlossom() throws IOException {
        Path ours = getDataFolder().toPath();
        Path blossom = ours.resolveSibling("Blossom");
        if (Files.exists(ours.resolve("data")) || !Files.isDirectory(blossom)) {
            return;
        }
        try (Stream<Path> files = Files.walk(blossom)) {
            for (Path from : (Iterable<Path>) files::iterator) {
                Path to = ours.resolve(blossom.relativize(from).toString());
                if (Files.isDirectory(from)) {
                    Files.createDirectories(to);
                } else if (!Files.exists(to)) {
                    Files.copy(from, to);
                }
            }
        }
        getLogger().info("Imported Blossom's config, regions and schematics from " + blossom);
    }

    public static ToxissRegenPlugin instance() {
        return instance;
    }

    public ConfigFile config() {
        return config;
    }

    public RegionManager regions() {
        return regions;
    }

    public RegenTasks tasks() {
        return tasks;
    }

    public WorldEditBridge worldEdit() {
        return worldEdit;
    }

    public RegionMenus menus() {
        return menus;
    }

    /** The folder schematics are kept in. */
    public Path schematics() {
        return getDataFolder().toPath().resolve("schematics");
    }
}
