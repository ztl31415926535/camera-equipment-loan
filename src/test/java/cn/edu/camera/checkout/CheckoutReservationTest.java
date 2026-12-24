package cn.edu.camera.checkout;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class CheckoutReservationTest {
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 24, 14, 0);

    private static CheckoutReservation row(String studentName, String studentUsername,
                                           String assetCode, String equipmentName, String modelCode) {
        return new CheckoutReservation(391, 2, studentName, 3, assetCode, equipmentName, modelCode,
                EquipmentStatus.AVAILABLE, START, START.plusHours(2), "校园宣传片拍摄", 
                ReservationStatus.PENDING, null, null, null, null, null, studentUsername, false, false);
    }

    @Test
    void addsUsernameAndModelOnlyWhenTheyDifferFromTheDisplayedName() {
        var row = row("张三", "student_zhang", "CAM-01", "Sony A7 IV", "ILCE-7M4");
        assertEquals("张三（账号：student_zhang）", row.studentDetail());
        assertEquals("CAM-01 · Sony A7 IV（型号 ILCE-7M4）", row.equipmentDetail());
        assertEquals("校园宣传片拍摄", row.purpose());
    }

    @Test
    void doesNotRepeatIdenticalStudentNameUsernameOrModelName() {
        var sameStudent = row("student_demo", "student_demo", "CAM-01", "A7M4", "a7m4");
        assertEquals("student_demo", sameStudent.studentDetail());
        assertEquals("CAM-01 · A7M4", sameStudent.equipmentDetail());
        assertEquals("CAM-01 · A7M4", sameStudent.equipmentLabel());
        assertEquals("CAM-01 · Sony A7 IV",  row("张三", null, "CAM-01", "Sony A7 IV", "  ").equipmentDetail());
    }

    @Test
    void fallsBackReadablyWhenOptionalDisplayDataIsMissing() {
        var empty = row(null, null, "CAM-01", "相机", null);
        assertEquals("未命名学生", empty.studentDetail());
        assertEquals("CAM-01 · 相机", empty.equipmentDetail());
        assertEquals("未命名学生（账号：student_zhang）", row("  ", "student_zhang", "CAM-01", "相机", null).studentDetail());
        assertEquals("未登记编号 · 未命名器材", row("张三", "zhang", null, null, null).equipmentDetail());
    }
}
