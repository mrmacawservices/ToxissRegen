package site.mrmacaw.toxiss.regen.region;

import com.fastasyncworldedit.core.FaweAPI;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardWriter;
import com.sk89q.worldedit.function.operation.ForwardExtentCopy;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.session.ClipboardHolder;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import site.mrmacaw.toxiss.regen.ToxissRegenPlugin;

/** Saves and pastes region schematics through FastAsyncWorldEdit. */
public final class WorldEditBridge {

    public static final String FILE_EXTENSION = ".schem";
    private static final boolean FOLIA = classExists("io.papermc.paper.threadedregions.RegionizedServer");

    private final ToxissRegenPlugin plugin;
    /** Loaded schematics; dropped whenever the file changes. */
    private final Map<String, Clipboard> cache = new ConcurrentHashMap<>();

    public WorldEditBridge(ToxissRegenPlugin plugin) {
        this.plugin = plugin;
    }

    public Path file(String region) {
        return plugin.schematics().resolve(region + FILE_EXTENSION);
    }

    public boolean hasSchematic(String region) {
        return Files.exists(file(region));
    }

    public void forget(String region) {
        cache.remove(region);
    }

    /** The player's WorldEdit selection in their world as {min, max}, or null when they have none. */
    public Location[] selection(Player player) {
        World world = player.getWorld();
        try {
            com.sk89q.worldedit.regions.Region selected = WorldEdit.getInstance().getSessionManager()
                    .get(BukkitAdapter.adapt(player)).getSelection(BukkitAdapter.adapt(world));
            return new Location[] {BukkitAdapter.adapt(world, selected.getMinimumPoint()), BukkitAdapter.adapt(world, selected.getMaximumPoint())};
        } catch (IncompleteRegionException none) {
            return null;
        }
    }

    /** Copies the region's blocks into its schematic file (FAWE's Fast v3 format). Completes true once written. */
    public CompletableFuture<Boolean> save(Region region) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        if (!region.valid()) {
            done.complete(false);
            return done;
        }
        Runnable copy = () -> {
            long start = System.currentTimeMillis();
            try {
                CuboidRegion cuboid = new CuboidRegion(BukkitAdapter.adapt(region.min()).toBlockPoint(), BukkitAdapter.adapt(region.max()).toBlockPoint());
                BlockArrayClipboard clipboard = new BlockArrayClipboard(cuboid);
                clipboard.setOrigin(BukkitAdapter.adapt(region.min()).toBlockPoint());
                ForwardExtentCopy extentCopy = new ForwardExtentCopy(BukkitAdapter.adapt(region.min().getWorld()), cuboid, clipboard, cuboid.getMinimumPoint());
                extentCopy.setCopyingBiomes(true);
                extentCopy.setCopyingEntities(false);
                FaweAPI.getTaskManager().async(() -> {
                    try {
                        Operations.complete(extentCopy);
                        Path path = file(region.name());
                        Files.createDirectories(path.getParent());
                        try (OutputStream out = Files.newOutputStream(path); ClipboardWriter writer = BuiltInClipboardFormat.FAST_V3.getWriter(out)) {
                            writer.write(clipboard);
                        }
                        forget(region.name());
                        plugin.debug("Saved schematic for region " + region.name() + " in " + (System.currentTimeMillis() - start) + " ms.");
                        done.complete(true);
                    } catch (Exception failure) {
                        plugin.getLogger().log(Level.SEVERE, "Failed to save schematic: " + region.name(), failure);
                        done.complete(false);
                    }
                });
            } catch (Exception failure) {
                plugin.getLogger().log(Level.SEVERE, "Failed to save schematic: " + region.name(), failure);
                done.complete(false);
            }
        };
        if (FOLIA) {
            plugin.schedulers().runRegion(region.center(), copy);
        } else {
            FaweAPI.getTaskManager().async(copy);
        }
        return done;
    }

    /**
     * Pastes the region's schematic at its min point, then removes non-player entities in it when
     * {@code regeneration.clear_entities} is on. Completes true once pasted, false if it could not be.
     */
    public CompletableFuture<Boolean> paste(Region region) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        FaweAPI.getTaskManager().async(() -> {
            long start = System.currentTimeMillis();
            try {
                if (!region.valid()) {
                    done.complete(false);
                    return;
                }
                Clipboard clipboard = cache.computeIfAbsent(region.name(), this::load);
                if (clipboard == null) {
                    done.complete(false);
                    return;
                }
                try (EditSession session = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(region.min().getWorld()))) {
                    Operations.complete(new ClipboardHolder(clipboard).createPaste(session)
                            .ignoreAirBlocks(false)
                            .to(BukkitAdapter.adapt(region.min()).toBlockPoint())
                            .build());
                }
                if (plugin.config().getBoolean("regeneration.clear_entities", true)) {
                    // shortcut: entities are cleared from the center's region thread; on Folia an arena spanning several regions only clears the center's part.
                    plugin.schedulers().runRegion(region.center(), () -> region.center().getWorld()
                            .getNearbyEntities(BoundingBox.of(region.min(), region.max())).stream()
                            .filter(entity -> !(entity instanceof Player))
                            .forEach(Entity::remove));
                }
                plugin.debug("Regenerated schematic for region " + region.name() + " in " + (System.currentTimeMillis() - start) + " ms.");
                done.complete(true);
            } catch (Exception failure) {
                plugin.getLogger().log(Level.SEVERE, "Failed to regenerate schematic: " + region.name(), failure);
                done.complete(false);
            }
        });
        return done;
    }

    private Clipboard load(String region) {
        Path path = file(region);
        ClipboardFormat format = ClipboardFormats.findByFile(path.toFile());
        if (format == null) {
            plugin.getLogger().severe("Failed to load clipboard: " + region + " (no readable schematic at " + path + ")");
            return null;
        }
        try (InputStream in = Files.newInputStream(path); ClipboardReader reader = format.getReader(in)) {
            return reader.read();
        } catch (IOException failure) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load clipboard: " + region, failure);
            return null;
        }
    }

    private static boolean classExists(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        }
    }
}
