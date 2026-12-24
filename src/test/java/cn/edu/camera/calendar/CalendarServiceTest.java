package cn.edu.camera.calendar;

import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CalendarServiceTest {
    @Test void overdueOnlyIncludesCheckedOutSlotsEndingAtOrBeforeNow() {
        var now = LocalDateTime.of(2026, 5, 10, 12, 0);
        var ended = new BusySlot(now.minusHours(3), now.minusHours(1), ReservationStatus.CHECKED_OUT);
        var endsNow = new BusySlot(now.minusHours(1), now, ReservationStatus.CHECKED_OUT);
        var stillActive = new BusySlot(now.minusMinutes(30), now.plusMinutes(30), ReservationStatus.CHECKED_OUT);
        var expiredApproval = new BusySlot(now.minusHours(3), now.minusHours(1), ReservationStatus.APPROVED);
        var slots = List.of(ended, endsNow, stillActive, expiredApproval);

        assertEquals(List.of(ended, endsNow), CalendarService.overdueSlots(slots, now));
        var availability = new CalendarService.CalendarAvailability(slots, List.of(ended, endsNow));
        assertEquals(slots, availability.slots());
        assertEquals(List.of(ended, endsNow), availability.overdue());
    }

    @Test void availabilitySnapshotsMutableInputLists() {
        var now = LocalDateTime.of(2026, 5, 10, 12, 0);
        var slot = new BusySlot(now.minusHours(2), now.minusHours(1), ReservationStatus.CHECKED_OUT);
        var mutable = new ArrayList<>(List.of(slot));
        var availability = new CalendarService.CalendarAvailability(mutable, mutable);
        mutable.clear();
        assertEquals(List.of(slot), availability.slots());
        assertEquals(List.of(slot), availability.overdue());
    }
}
