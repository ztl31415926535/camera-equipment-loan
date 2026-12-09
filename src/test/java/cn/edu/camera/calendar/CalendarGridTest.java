package cn.edu.camera.calendar;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CalendarGridTest {
    private static final LocalDate DAY = LocalDate.of(2026, 5, 1);

    @Test
    void fourteenHoursSplitIntoHalfHourRows() {
        assertEquals(28, CalendarGrid.rows());
        assertEquals(LocalDateTime.of(2026, 5, 1, 8, 0), CalendarGrid.cellStart(DAY, 0));
        assertEquals(LocalDateTime.of(2026, 5, 1, 8, 30), CalendarGrid.cellEnd(DAY, 0));
        assertEquals(LocalDateTime.of(2026, 5, 1, 21, 30), CalendarGrid.cellStart(DAY, 27));
        assertEquals(LocalDateTime.of(2026, 5, 1, 22, 0), CalendarGrid.cellEnd(DAY, 27));
    }

    @Test
    void adjacentWindowDoesNotOverlapButSharedMinuteDoes() {
        LocalDateTime start = LocalDateTime.of(2026, 5, 1, 14, 0);
        LocalDateTime end = LocalDateTime.of(2026, 5, 1, 16, 0);
        assertFalse(CalendarGrid.overlaps(start, end, end, end.plusHours(2)));
        assertTrue(CalendarGrid.overlaps(start, end, start.plusHours(1), end.plusHours(1)));
        assertTrue(CalendarGrid.overlaps(start, end, start.minusHours(1), start.plusMinutes(1)));
        assertFalse(CalendarGrid.overlaps(start, end, end.plusMinutes(1), end.plusHours(1)));
    }

    @Test
    void windowSwapsReversedSelectionAndComparesDays() {
        LocalDateTime a = LocalDateTime.of(2026, 5, 1, 16, 0);
        LocalDateTime b = LocalDateTime.of(2026, 5, 1, 14, 0);
        assertEquals(new cn.edu.camera.common.TimeWindow(b, a), CalendarGrid.window(a, b));
        assertTrue(CalendarGrid.sameDay(a, b));
        assertFalse(CalendarGrid.sameDay(a, a.plusDays(1)));
    }
}
