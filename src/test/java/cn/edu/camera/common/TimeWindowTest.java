package cn.edu.camera.common;

import static org.junit.jupiter.api.Assertions.*;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class TimeWindowTest {
    private TimeWindow window(int startHour, int endHour) {
        var date = LocalDateTime.of(2026, 11, 20, 0, 0);
        return new TimeWindow(date.withHour(startHour), date.withHour(endHour));
    }

    @Test void partialOverlap() {
        assertTrue(window(14, 16).overlaps(window(15, 17)));
        assertTrue(window(15, 17).overlaps(window(14, 16)));
    }
    @Test void adjacencyAndSeparateWindows() {
        assertFalse(window(14, 16).overlaps(window(16, 18)));
        assertFalse(window(16, 18).overlaps(window(14, 16)));
        assertFalse(window(14, 16).overlaps(window(18, 20)));
    }
    @Test void identicalAndContainedWindows() {
        assertTrue(window(14, 16).overlaps(window(14, 16)));
        assertTrue(window(14, 18).overlaps(window(15, 16)));
        assertTrue(window(15, 16).overlaps(window(14, 18)));
    }
    @Test void crossesMidnight() {
        var start = LocalDateTime.of(2026, 11, 20, 23, 0);
        assertTrue(new TimeWindow(start, start.plusHours(3))
                .overlaps(new TimeWindow(start.plusHours(2), start.plusHours(4))));
    }
    @Test void rejectsInvalidWindows() {
        assertThrows(IllegalArgumentException.class, () -> window(16, 14));
        assertThrows(IllegalArgumentException.class, () -> window(14, 14));
        assertThrows(NullPointerException.class, () -> new TimeWindow(null, LocalDateTime.now()));
    }
}
