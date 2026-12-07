package site.mrmacaw.toxiss.regen.util;

import java.util.StringJoiner;

/**
 * Formats milliseconds by a pattern of {@code :}-separated parts such as {@code h:m:s} or
 * {@code hh:mm:ss}: each part's last letter is the unit (d, h, m, s, S for ms) and its length the
 * zero padding. Zero parts are left out, as in Blossom.
 */
public final class TimeFormatter {

    private TimeFormatter() {
    }

    public static String format(long millis, String pattern) {
        StringJoiner joiner = new StringJoiner(" ");
        for (String part : pattern.split(":")) {
            if (part.isBlank()) {
                continue;
            }
            char unit = part.charAt(part.length() - 1);
            long value;
            String suffix;
            switch (unit) {
                case 'd' -> { value = millis / 86_400_000; suffix = "d"; }
                case 'h' -> { value = millis / 3_600_000 % 24; suffix = "h"; }
                case 'm' -> { value = millis / 60_000 % 60; suffix = "m"; }
                case 's' -> { value = millis / 1000 % 60; suffix = "s"; }
                case 'S' -> { value = millis % 1000; suffix = "ms"; }
                default -> throw new IllegalArgumentException("Unsupported time symbol: " + unit);
            }
            if (value > 0) {
                joiner.add((part.length() > 1 ? String.format("%0" + part.length() + "d", value) : Long.toString(value)) + suffix);
            }
        }
        return joiner.toString();
    }
}
