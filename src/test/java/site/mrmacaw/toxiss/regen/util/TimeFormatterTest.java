package site.mrmacaw.toxiss.regen.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class TimeFormatterTest {

    @Test
    void formatsLikeBlossom() {
        long ms = 3_600_000 + 5 * 60_000 + 7_000;
        assertEquals("1h 5m 7s", TimeFormatter.format(ms, "h:m:s"));
        assertEquals("01h 05m 07s", TimeFormatter.format(ms, "hh:mm:ss"));
        assertEquals("5m", TimeFormatter.format(5 * 60_000, "h:m:s"));
        assertEquals("", TimeFormatter.format(-1, "h:m:s"));
        assertEquals("250ms", TimeFormatter.format(250, "s:S"));
        assertThrows(IllegalArgumentException.class, () -> TimeFormatter.format(1000, "x"));
    }
}
