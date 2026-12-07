package site.mrmacaw.toxiss.regen.region;

import org.bukkit.Location;

/**
 * An arena: its schematic is pasted at {@code min} every {@code interval} milliseconds. Field names
 * match Blossom's JSON files, so imported regions load unchanged. Mutated only through
 * {@link RegionManager}.
 */
public final class Region {

    /** Which point a selection sets. */
    public enum Point { CENTER, MIN, MAX }

    private String name; // not final: Gson sets it when loading
    private String displayName;
    private Long interval;
    private Location center;
    private Location min;
    private Location max;

    Region(String name, String displayName, long interval, Location center, Location min, Location max) {
        this.name = name;
        this.displayName = displayName;
        this.interval = interval;
        this.center = center;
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

    public Location center() {
        return center;
    }

    public Location min() {
        return min;
    }

    public Location max() {
        return max;
    }

    public Location point(Point point) {
        return switch (point) {
            case CENTER -> center;
            case MIN -> min;
            case MAX -> max;
        };
    }

    void point(Point point, Location location) {
        switch (point) {
            case CENTER -> center = location;
            case MIN -> min = location;
            case MAX -> max = location;
        }
    }

    /** All three points are set and their worlds are loaded. */
    public boolean valid() {
        return center != null && min != null && max != null && center.getWorld() != null && min.getWorld() != null && max.getWorld() != null;
    }

    /** Inside the min/max box, in the same world. */
    public boolean contains(Location location) {
        if (min == null || max == null || min.getWorld() == null || !min.getWorld().equals(location.getWorld())) {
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
        return new Region(newName, displayName, interval(), center, min, max);
    }
}
