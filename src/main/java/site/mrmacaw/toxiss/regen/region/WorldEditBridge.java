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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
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
        return withChunks(region, false, () -> {
            long start = System.currentTimeMillis();
            CuboidRegion cuboid = new CuboidRegion(BukkitAdapter.adapt(region.min()).toBlockPoint(), BukkitAdapter.adapt(region.max()).toBlockPoint());
            BlockArrayClipboard clipboard = new BlockArrayClipboard(cuboid);
            clipboard.setOrigin(BukkitAdapter.adapt(region.min()).toBlockPoint());
            ForwardExtentCopy extentCopy = new ForwardExtentCopy(BukkitAdapter.adapt(region.min().getWorld()), cuboid, clipboard, cuboid.getMinimumPoint());
            extentCopy.setCopyingBiomes(true);
            extentCopy.setCopyingEntities(false);
            Operations.complete(extentCopy);
            Path path = file(region.name());
            Files.createDirectories(path.getParent());
            try (OutputStream out = Files.newOutputStream(path); ClipboardWriter writer = BuiltInClipboardFormat.FAST_V3.getWriter(out)) {
                writer.write(clipboard);
            }
            forget(region.name());
            plugin.getLogger().info("Saved schematic for region " + region.name() + " (" + cuboid.getVolume() + " blocks) in "
                    + (System.currentTimeMillis() - start) + " ms.");
            return true;
        });
    }

    /**
     * Pastes the region's schematic at its min point, then removes non-player entities in it when
     * {@code regeneration.clear_entities} is on. Completes true once pasted, false if it could not be.
     */
    public CompletableFuture<Boolean> paste(Region region) {
        return withChunks(region, plugin.config().getBoolean("regeneration.clear_entities", true), () -> {
            long start = System.currentTimeMillis();
            Clipboard clipboard = cache.computeIfAbsent(region.name(), this::load);
            if (clipboard == null) {
                return false;
            }
            try (EditSession session = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(region.min().getWorld()))) {
                Operations.complete(new ClipboardHolder(clipboard).createPaste(session)
                        .ignoreAirBlocks(false)
                        .to(BukkitAdapter.adapt(region.min()).toBlockPoint())
                        .build());
            }
            plugin.debug("Regenerated schematic for region " + region.name() + " in " + (System.currentTimeMillis() - start) + " ms.");
            return true;
        });
    }

    /**
     * Loads every chunk in the box and holds it with a plugin ticket, runs work on FAWE's async pool,
     * then (on each chunk's own thread) optionally clears non-player entities in the box and lets the
     * chunk go. FAWE cannot load chunks itself from a background thread on Folia, so without this a
     * large arena never finishes. Any failure, Errors included, completes the future with false.
     */
    private CompletableFuture<Boolean> withChunks(Region region, boolean clearEntities, Callable<Boolean> work) {
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        if (!region.valid()) {
            done.complete(false);
            return done;
        }
        World world = region.min().getWorld();
        int x0 = Math.min(region.min().getBlockX(), region.max().getBlockX()) >> 4;
        int x1 = Math.max(region.min().getBlockX(), region.max().getBlockX()) >> 4;
        int z0 = Math.min(region.min().getBlockZ(), region.max().getBlockZ()) >> 4;
        int z1 = Math.max(region.min().getBlockZ(), region.max().getBlockZ()) >> 4;
        List<CompletableFuture<?>> loads = new ArrayList<>();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                loads.add(world.getChunkAtAsync(x, z, true).thenAccept(chunk -> chunk.addPluginChunkTicket(plugin)));
            }
        }
        BoundingBox box = BoundingBox.of(region.min(), region.max()).expand(0, 0, 0, 1, 1, 1);
        Runnable release = () -> {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    int cx = x;
                    int cz = z;
                    plugin.schedulers().runRegion(new Location(world, cx << 4, 0, cz << 4), () -> {
                        if (clearEntities && world.isChunkLoaded(cx, cz)) {
                            for (Entity entity : world.getChunkAt(cx, cz).getEntities()) {
                                if (!(entity instanceof Player) && box.contains(entity.getLocation().toVector())) {
                                    entity.remove();
                                }
                            }
                        }
                        world.removePluginChunkTicket(cx, cz, plugin);
                    });
                }
            }
        };
        CompletableFuture.allOf(loads.toArray(CompletableFuture[]::new)).whenComplete((loaded, loadFailure) -> {
            if (loadFailure != null) {
                plugin.getLogger().log(Level.SEVERE, "Could not load the chunks of region " + region.name(), loadFailure);
                release.run();
                done.complete(false);
                return;
            }
            FaweAPI.getTaskManager().async(() -> {
                boolean ok = false;
                try {
                    ok = work.call();
                } catch (Throwable failure) {
                    plugin.getLogger().log(Level.SEVERE, "Schematic work failed for region " + region.name(), failure);
                } finally {
                    release.run();
                    done.complete(ok);
                }
            });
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
}
