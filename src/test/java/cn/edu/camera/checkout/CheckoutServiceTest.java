package cn.edu.camera.checkout;

import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CheckoutServiceTest {
    @Test
    void reviewNoteIsOptionalTrimmedAndLimited() {
        assertNull(CheckoutService.reviewNote(null));
        assertNull(CheckoutService.reviewNote("   "));
        assertEquals("同意", CheckoutService.reviewNote("  同意  "));
        assertThrows(IllegalArgumentException.class,
                () -> CheckoutService.reviewNote("字".repeat(501)));
    }

    @Test
    void returnAcceptanceIsRequiredTrimmedAndLimited() {
        assertEquals("电池、存储卡齐全", CheckoutService.returnNote(" 电池、存储卡齐全 "));
        assertThrows(IllegalArgumentException.class,
                () -> CheckoutService.returnNote(null));
        assertThrows(IllegalArgumentException.class,
                () -> CheckoutService.returnNote(" "));
        assertThrows(IllegalArgumentException.class,
                () -> CheckoutService.returnNote("收".repeat(1001)));
    }

    @Test
    void statusTextMatchesTheBorrowingFlow() {
        var now = LocalDateTime.now();
        var pending = reservation(ReservationStatus.PENDING, EquipmentStatus.AVAILABLE,
                now.plusHours(1));
        var checkedOut = reservation(ReservationStatus.CHECKED_OUT, EquipmentStatus.AVAILABLE,
                now.plusHours(1));
        var returned = reservation(ReservationStatus.RETURNED, EquipmentStatus.AVAILABLE,
                now.plusHours(1));
        assertEquals("待审批", pending.statusTextAt(now));
        assertEquals("已领用 · 待归还", checkedOut.statusTextAt(now));
        assertEquals("已逾期未还", checkedOut.statusTextAt(now.plusHours(4)));
        assertEquals("已归还", returned.statusTextAt(now));
        assertEquals("CAM-01 · 演示相机", pending.equipmentLabel());
        assertEquals("维修中", reservation(ReservationStatus.PENDING,
                EquipmentStatus.MAINTENANCE, now.plusHours(1)).equipmentStatusText());
    }

    @Test
    void expiredPendingAndApprovedAreDerivedButCheckedOutOverdueStillLoans() {
        var now = LocalDateTime.of(2026, 5, 1, 16, 0);
        var pending = reservation(ReservationStatus.PENDING, EquipmentStatus.AVAILABLE,
                now.minusHours(2));
        var approved = reservation(ReservationStatus.APPROVED, EquipmentStatus.AVAILABLE,
                now.minusHours(2));
        var loan = reservation(ReservationStatus.CHECKED_OUT, EquipmentStatus.AVAILABLE,
                now.minusHours(2));
        assertEquals(true, pending.expiredAt(now));
        assertEquals(false, pending.expiredAt(now.minusSeconds(1)));
        assertEquals("已过期 · 未审批", pending.statusTextAt(now));
        assertEquals("已过期 · 未领用", approved.statusTextAt(now));
        assertEquals(false, approved.awaitingPickupAt(now));
        assertEquals(true, pending.expiredAt(now.plusDays(1)));
        assertEquals(false, loan.expiredAt(now));
        assertEquals(true, loan.overdueAt(now));
        assertEquals("已领用 · 待归还", loan.statusTextAt(now.minusSeconds(1)));
    }

    private static CheckoutReservation reservation(ReservationStatus status,
                                                   EquipmentStatus equipmentStatus,
                                                   LocalDateTime start) {
        return new CheckoutReservation(1, 1, "演示学生", 2, "CAM-01", "演示相机",
                "DEMO-CAMERA", equipmentStatus, start, start.plusHours(2), "课程拍摄",
                status, null, null, null, null, null, "student_demo", false, false);
    }
}
