package cn.edu.camera.checkout;

import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ReservationCsvTest {
    private static CheckoutReservation row(String purpose, String reviewNote) {
        return new CheckoutReservation(
                7, 2, "张三", 3, "CAM-01", "索尼 A7", "A7M4",
                EquipmentStatus.AVAILABLE,
                LocalDateTime.of(2026, 5, 1, 14, 0), LocalDateTime.of(2026, 5, 1, 16, 0),
                purpose, ReservationStatus.APPROVED,
                LocalDateTime.of(2026, 4, 30, 9, 30), null, null, reviewNote, null,
                "student_demo", false, false);
    }

    @Test
    void escapesRfc4180Fields() {
        assertEquals("", ReservationCsv.escape(null));
        assertEquals("普通文本", ReservationCsv.escape("普通文本"));
        assertEquals("\"含,逗号\"", ReservationCsv.escape("含,逗号"));
        assertEquals("\"他说\"\"好\"\"\"", ReservationCsv.escape("他说\"好\""));
        assertEquals("\"第一行\n第二行\"", ReservationCsv.escape("第一行\n第二行"));
    }

    @Test
    void headerAndRowsUseSixteenColumnsWithCrlf() {
        String csv = ReservationCsv.toCsv(List.of(row("拍摄,采访", "同意")));
        String[] lines = csv.split("\r\n");
        assertEquals(2, lines.length);
        assertEquals(16, lines[0].split(",").length);
        assertEquals("预约编号,学生,器材编号,器材名称,型号,借出时间,归还时间,用途,预约状态,器材状态,是否逾期,审批时间,审批备注,领用时间,实际归还时间,归还验收", lines[0]);
        assertTrue(lines[1].startsWith("7,张三,CAM-01,索尼 A7,A7M4,2026-05-01 14:00,2026-05-01 16:00,"));
        assertTrue(lines[1].contains("\"拍摄,采访\""));
        assertTrue(lines[1].endsWith("否,2026-04-30 09:30,同意,,,"));
    }

    @Test
    void fileStartsWithUtf8Bom(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("out.csv");
        ReservationCsv.write(file, List.of(row("采访", null)));
        byte[] bytes = Files.readAllBytes(file);
        assertEquals((byte) 0xEF, bytes[0]);
        assertEquals((byte) 0xBB, bytes[1]);
        assertEquals((byte) 0xBF, bytes[2]);
        String text = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        assertTrue(text.startsWith("预约编号"));
    }

    @Test
    void csvContainsDerivedExpiredAndOverdueStatusWithFullPurpose() {
        var start = LocalDateTime.now().minusDays(2);
        var overdue = new CheckoutReservation(8, 2, "张三", 3, "CAM-01", "索尼 A7", "A7M4",
                EquipmentStatus.AVAILABLE, start, start.plusHours(2), "拍摄,采访",
                ReservationStatus.CHECKED_OUT, null, null, null, null, null, "zhang", false, false);
        var expired = new CheckoutReservation(9, 2, "张三", 3, "CAM-02", "索尼 A7", "A7M4",
                EquipmentStatus.AVAILABLE, start, start.plusHours(2), "第二用途",
                ReservationStatus.APPROVED, null, null, null, null, null, "zhang", false, false);
        String[] lines = ReservationCsv.toCsv(List.of(overdue, expired)).split("\r\n");
        assertTrue(lines[1].contains("\"拍摄,采访\""));
        assertTrue(lines[1].contains("已逾期未还,正常,是,"));
        assertTrue(lines[2].contains("第二用途,已过期 · 未领用,正常,否,"));
    }
}
