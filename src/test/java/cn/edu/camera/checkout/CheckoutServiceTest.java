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
        var pending = reservation(ReservationStatus.PENDING, EquipmentStatus.AVAILABLE);
        var checkedOut = reservation(ReservationStatus.CHECKED_OUT, EquipmentStatus.AVAILABLE);
        var returned = reservation(ReservationStatus.RETURNED, EquipmentStatus.AVAILABLE);
        assertEquals("待审批", pending.statusText());
        assertEquals("已领用 · 待归还", checkedOut.statusText());
        assertEquals("已归还", returned.statusText());
        assertEquals("CAM-01 · 演示相机", pending.equipmentLabel());
        assertEquals("维修中", reservation(ReservationStatus.PENDING,
                EquipmentStatus.MAINTENANCE).equipmentStatusText());
    }

    private static CheckoutReservation reservation(ReservationStatus status,
                                                   EquipmentStatus equipmentStatus) {
        var start = LocalDateTime.of(2026, 5, 1, 14, 0);
        return new CheckoutReservation(1, 1, "演示学生", 2, "CAM-01", "演示相机",
                "DEMO-CAMERA", equipmentStatus, start, start.plusHours(2), "课程拍摄",
                status, null, null, null, null, null);
    }
}
