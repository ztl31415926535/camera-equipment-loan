package cn.edu.camera.booking;

import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StudentFiltersTest {
    @Test void categoryModelAndKeywordMustAllMatch() {
        var camera = new EquipmentOption(1,"CAM-01","相机","M1","CAMERA","");
        var lens = new EquipmentOption(2,"LENS-01","镜头","M1","LENS","");
        var source = List.of(camera,lens);
        assertEquals(List.of(camera),StudentFilters.catalog(source,"CAMERA","M1"," cam-01 "));
        assertTrue(StudentFilters.catalog(source,"CAMERA","M2","").isEmpty());
        assertEquals(2,StudentFilters.catalog(source,null,null,"").size());
    }
    @Test void overdueUnreturnedRemainsCurrentAndTerminalRecordsAreHistory() {
        var past=LocalDateTime.now().minusDays(10);
        var active=new BookingRecord(1,"CAM-1","相机",past,past.plusHours(1),"活动",ReservationStatus.CHECKED_OUT,null,null);
        var done=new BookingRecord(2,"CAM-1","相机",past,past.plusHours(1),"活动",ReservationStatus.RETURNED,null,null);
        var cancelled=new BookingRecord(3,"CAM-1","相机",past,past.plusHours(1),"活动",ReservationStatus.CANCELLED,null,null);
        var source=List.of(active,done,cancelled);
        assertEquals(List.of(active),StudentFilters.bookings(source,StudentFilters.Scope.CURRENT,null,""));
        assertEquals(List.of(done,cancelled),StudentFilters.bookings(source,StudentFilters.Scope.HISTORY,null,""));
        assertEquals(List.of(cancelled),StudentFilters.bookings(source,StudentFilters.Scope.ALL,ReservationStatus.CANCELLED,"3"));
    }

    @Test void expiredRequestsMoveToHistoryButOverdueLoansStayCurrent() {
        var now = LocalDateTime.of(2026, 5, 10, 12, 0);
        var pending = new BookingRecord(1, "CAM-1", "相机", now.minusHours(2), now, "活动", ReservationStatus.PENDING, null, null);
        var approved = new BookingRecord(2, "CAM-2", "镜头", now.minusHours(2), now.minusMinutes(10), "活动", ReservationStatus.APPROVED, null, null);
        var overdue = new BookingRecord(3, "CAM-3", "三脚架", now.minusHours(5), now.minusMinutes(10), "活动", ReservationStatus.CHECKED_OUT, null, null);
        var replacement = new BookingRecord(4, "CAM-4", "相机", now.minusHours(5), now.minusMinutes(10), "活动", ReservationStatus.REPLACEMENT_REQUIRED, null, null);
        var returningLater = new BookingRecord(5, "CAM-5", "相机", now.minusHours(1), now.plusHours(1), "活动", ReservationStatus.REPLACEMENT_REQUIRED, null, null);
        var returned = new BookingRecord(6, "CAM-6", "相机", now.minusDays(1), now.minusHours(20), "活动", ReservationStatus.RETURNED, null, null);

        assertTrue(pending.expiredAt(now));
        assertFalse(pending.currentAt(now));
        assertTrue(pending.cancellableAt(now));
        assertEquals("已过期 · 未审批", pending.statusText(now));
        assertTrue(approved.expiredAt(now));
        assertTrue(approved.cancellableAt(now));
        assertEquals("已过期 · 未领用", approved.statusText(now));
        assertTrue(overdue.currentAt(now));
        assertTrue(overdue.overdueAt(now));
        assertFalse(overdue.cancellableAt(now));
        assertEquals("已领用 · 已逾期未还", overdue.statusText(now));
        assertTrue(replacement.currentAt(now));
        assertTrue(replacement.cancellableAt(now));
        assertFalse(replacement.replaceableAt(now));
        assertTrue(returningLater.replaceableAt(now));
        assertEquals(ReservationStatus.RETURNED.label(), returned.statusText(now));

        var source = List.of(pending, approved, overdue, replacement, returningLater, returned);
        assertEquals(List.of(overdue, replacement, returningLater),
                StudentFilters.bookings(source, StudentFilters.Scope.CURRENT, null, "", now));
        assertEquals(List.of(pending, approved, returned),
                StudentFilters.bookings(source, StudentFilters.Scope.HISTORY, null, "", now));
    }

    @Test void faultBadgeAndActionFollowTheReportState() {
        var now = LocalDateTime.of(2026, 5, 10, 12, 0);
        var unreported = new BookingRecord(1, "CAM-1", "相机", now.minusHours(2), now.plusHours(2), "活动", ReservationStatus.CHECKED_OUT, null, null, false, false, false);
        var pendingReport = new BookingRecord(2, "CAM-1", "相机", now.minusHours(2), now.plusHours(2), "活动", ReservationStatus.CHECKED_OUT, null, null, false, true, true);
        var handledReport = new BookingRecord(3, "CAM-1", "相机", now.minusHours(2), now.plusHours(2), "活动", ReservationStatus.CHECKED_OUT, null, null, false, true, false);
        var approved = new BookingRecord(4, "CAM-1", "相机", now.minusHours(2), now.plusHours(2), "活动", ReservationStatus.APPROVED, null, null, false, false, false);

        assertTrue(unreported.canReportFault());
        assertEquals("", unreported.faultStatusText());
        assertFalse(pendingReport.canReportFault());
        assertEquals("已报障 · 待管理员确认", pendingReport.faultStatusText());
        assertFalse(handledReport.canReportFault());
        assertEquals("已报障 · 已处理", handledReport.faultStatusText());
        assertFalse(approved.canReportFault());
        var pendingByDefault = new BookingRecord(5, "CAM-1", "相机", now, now.plusHours(1), "活动", ReservationStatus.CHECKED_OUT, null, null, false, true);
        assertEquals("已报障 · 待管理员确认", pendingByDefault.faultStatusText());
    }
}
