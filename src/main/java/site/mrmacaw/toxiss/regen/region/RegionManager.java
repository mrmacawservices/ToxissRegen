package site.mrmacaw.toxiss.regen.region;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import site.mrmacaw.toxiss.regen.ToxissRegenPlugin;

/**
 * The regions, kept as one JSON file each in {@code data/} (Blossom's format). Writes run off the
 * server threads, one after another in the order they were asked for.
 */
public final class RegionManager {

    /** Names become file names, so only these characters are allowed. */
    public static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final long DEFAULT_INTERVAL = 600_000L;

    private static final Gson GSON = new GsonBuilder()
            .registerTypeHierarchyAdapter(Location.class, (JsonSerializer<Location>) (location, type, context) -> {
                JsonObject json = new JsonObject();
                json.addProperty("world", location.getWorld() != null ? location.getWorld().getName() : "world");
                json.addProperty("x", location.getX());
                json.addProperty("y", location.getY());
                json.addProperty("z", location.getZ());
                json.addProperty("yaw", location.getYaw());
                json.addProperty("pitch", location.getPitch());
                return json;
            })
            .registerTypeHierarchyAdapter(Location.class, (JsonDeserializer<Location>) (json, type, context) -> {
                if (json == null || json instanceof JsonNull) {
                    return null;
                }
                JsonObject object = json.getAsJsonObject();
                return new Location(Bukkit.getWorld(object.get("world").getAsString()), object.get("x").getAsDouble(), object.get("y").getAsDouble(),
                        object.get("z").getAsDouble(), object.get("yaw").getAsFloat(), object.get("pitch").getAsFloat());
            })
            .setPrettyPrinting()
            .create();

    private final ToxissRegenPlugin plugin;
    private final Path folder;
    private final List<Region> regions = new CopyOnWriteArrayList<>();
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);

    public RegionManager(ToxissRegenPlugin plugin) throws IOException {
        this.plugin = plugin;
        this.folder = plugin.getDataFolder().toPath().resolve("data");
        Files.createDirectories(folder);
        try (Stream<Path> files = Files.list(folder)) {
            files.filter(file -> file.toString().endsWith(".json")).forEach(file -> {
                try {
                    Region region = GSON.fromJson(Files.readString(file), Region.class);
                    if (region != null && region.name() != null) {
                        regions.add(region);
                    }
                } catch (IOException | RuntimeException failure) {
                    plugin.getLogger().log(Level.WARNING, "Could not load region " + file.getFileName(), failure);
                }
            });
        }
    }

    public List<Region> regions() {
        return regions;
    }

    /** The region with this name (any case), or null. */
    public Region region(String name) {
        return regions.stream().filter(region -> region.name().equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    public synchronized Region create(String name, String displayName, Location min, Location max) {
        requireFree(name);
        Region region = new Region(name, displayName, DEFAULT_INTERVAL, min.clone(), max.clone());
        regions.add(region);
        save(region);
        return region;
    }

    public synchronized void delete(String name) {
        Region region = require(name);
        plugin.tasks().stop(region.name());
        plugin.worldEdit().forget(region.name());
        regions.remove(region);
        write(region.name(), null);
    }

    /** Renames the region and its schematic, restarting its task if it was runnable. */
    public synchronized Region rename(String currentName, String newName) {
        Region region = require(currentName);
        requireFree(newName);
        plugin.tasks().stop(region.name());
        plugin.worldEdit().forget(region.name());
        Path schematic = plugin.worldEdit().file(region.name());
        if (Files.exists(schematic)) {
            try {
                Files.move(schematic, plugin.worldEdit().file(newName));
            } catch (IOException failure) {
                throw new IllegalStateException("Could not rename the schematic: " + failure.getMessage(), failure);
            }
        }
        Region renamed = region.renamed(newName);
        regions.remove(region);
        regions.add(renamed);
        write(region.name(), null);
        save(renamed);
        plugin.tasks().start(newName);
        return renamed;
    }

    public void display(String name, String displayName) {
        Region region = require(name);
        region.displayName(displayName);
        save(region);
    }

    public void bounds(String name, Location min, Location max) {
        Region region = require(name);
        region.bounds(min.clone(), max.clone());
        save(region);
    }

    public void interval(String name, long interval) {
        Region region = require(name);
        region.interval(interval);
        save(region);
        if (plugin.tasks().running(region.name())) {
            plugin.tasks().start(region.name());
        }
    }

    /** Waits up to five seconds for pending writes, so nothing is lost on shutdown. */
    public void shutdown() {
        try {
            writes.get(5, TimeUnit.SECONDS);
        } catch (TimeoutException | InterruptedException | java.util.concurrent.ExecutionException failure) {
            plugin.getLogger().log(Level.WARNING, "Region files may not all be saved", failure);
        }
    }

    private void save(Region region) {
        write(region.name(), GSON.toJson(region));
    }

    /** Queues a write (or a delete when json is null) after the ones before it. */
    private synchronized void write(String name, String json) {
        Path file = folder.resolve(name + ".json");
        writes = writes.thenRunAsync(() -> {
            try {
                if (json == null) {
                    Files.deleteIfExists(file);
                } else {
                    Files.writeString(file, json);
                }
            } catch (IOException failure) {
                plugin.getLogger().log(Level.SEVERE, "Could not save region " + name, failure);
            }
        }, task -> plugin.schedulers().runAsync(task));
    }

    private Region require(String name) {
        Region region = region(name);
        if (region == null) {
            throw new IllegalArgumentException("Region " + name + " does not exist.");
        }
        return region;
    }

    private void requireFree(String name) {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Region names may only use letters, digits, _ and - (at most 32).");
        }
        if (region(name) != null) {
            throw new IllegalArgumentException("Region " + name + " already exists.");
        }
    }
}
