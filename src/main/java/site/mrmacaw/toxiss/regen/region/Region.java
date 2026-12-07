package site.mrmacaw.toxiss.regen.region;

import org.bukkit.Location;

/**
 * An arena: its schematic is pasted at {@code min} every {@code interval} milliseconds. Field names
 * match Blossom's JSON files, so imported regions load unchanged (their {@code center} is ignored:
 * it is now the middle of the box). Mutated only through {@link RegionManager}.
 */
public final class Region {

    private String name; // not final: Gson sets it when loading
    private String displayName;
    private Long interval;
    private Location min;
    private Location max;

    Region(String name, String displayName, long interval, Location min, Location max) {
        this.name = name;
        this.displayName = displayName;
        this.interval = interval;
        this.min = min;
        this.max = max;
    }

    public String name() {
        return name;
    }

    public String displayName() {
        return displayName;
    }

    void displayName(String displayName) {
        this.displayName = displayName;
    }

    public long interval() {
        return interval == null ? 0 : interval;
    }

    void interval(long interval) {
        this.interval = interval;
    }

    public Location min() {
        return min;
    }

    public Location max() {
        return max;
    }

    void bounds(Location min, Location max) {
        this.min = min;
        this.max = max;
    }

    /** The middle of the box, or null when it is not set. */
    public Location center() {
        return valid() ? min.clone().add(max).multiply(0.5) : null;
    }

    /** Both corners are set and their worlds are loaded. */
    public boolean valid() {
        return min != null && max != null && min.getWorld() != null && min.getWorld().equals(max.getWorld());
    }

    /** Inside the min/max box, in the same world. */
    public boolean contains(Location location) {
        if (!valid() || !min.getWorld().equals(location.getWorld())) {
            return false;
        }
        double x = location.getX();
        double y = location.getY();
        double z = location.getZ();
        return x >= Math.min(min.getX(), max.getX()) && x <= Math.max(min.getX(), max.getX())
                && y >= Math.min(min.getY(), max.getY()) && y <= Math.max(min.getY(), max.getY())
                && z >= Math.min(min.getZ(), max.getZ()) && z <= Math.max(min.getZ(), max.getZ());
    }

    /** A copy under a new name, for renames. */
    Region renamed(String newName) {
        return new Region(newName, displayName, interval(), min, max);
    }
}
