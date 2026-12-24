package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.camera.model.EquipmentStatus;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class EquipmentServiceTest {

    private static Equipment equipment(long id, EquipmentStatus status) {
        return new Equipment(id, "CAM-" + id, "相机 " + id, "CAMERA", "DEMO-CAMERA",
                status, null, LocalDateTime.of(2026, 11, 15, 9, 30));
    }

    @Test
    void summaryCountsEachEquipmentStatus() {
        EquipmentSummary summary = EquipmentSummary.of(List.of(
                equipment(1, EquipmentStatus.AVAILABLE),
                equipment(2, EquipmentStatus.AVAILABLE),
                equipment(3, EquipmentStatus.MAINTENANCE),
                equipment(4, EquipmentStatus.RETIRED)));

        assertEquals(4, summary.total());
        assertEquals(2, summary.available());
        assertEquals(1, summary.maintenance());
        assertEquals(1, summary.retired());
        assertEquals("共 4 件 · 正常 2 · 维修中 1 · 已退役 1", summary.description());
    }

    @Test
    void emptySummaryDescribesZeroItems() {
        EquipmentSummary summary = EquipmentSummary.of(List.of());

        assertEquals(0, summary.total());
        assertEquals("共 0 件 · 正常 0 · 维修中 0 · 已退役 0", summary.description());
    }

    @Test
    void categoryLabelsTranslateKnownCodesAndKeepUnknownOnes() {
        assertEquals("相机", EquipmentService.categoryLabel("CAMERA"));
        assertEquals("三脚架", EquipmentService.categoryLabel("tripod"));
        assertEquals("镜头", EquipmentService.categoryLabel("LENS"));
        assertEquals("未分类", EquipmentService.categoryLabel(null));
        assertEquals("新类别", EquipmentService.categoryLabel("新类别"));
    }

    @Test
    void statusLabelsAreChinese() {
        assertEquals("正常", EquipmentService.statusLabel(EquipmentStatus.AVAILABLE));
        assertEquals("维修中", EquipmentService.statusLabel(EquipmentStatus.MAINTENANCE));
        assertEquals("已退役", EquipmentService.statusLabel(EquipmentStatus.RETIRED));
        assertEquals("未知", EquipmentService.statusLabel(null));
    }

    @Test
    void createdAtIsFormattedToMinutes() {
        assertEquals("2026-11-15 09:30",
                EquipmentService.formatCreatedAt(LocalDateTime.of(2026, 11, 15, 9, 30, 45)));
    }

    @Test
    void missingNotesBecomeEmptyText() {
        assertTrue(equipment(1, EquipmentStatus.AVAILABLE).notes().isEmpty());
    }

    @Test
    void requiredTextIsTrimmedAndValidated() {
        assertEquals("CAM-03", EquipmentService.requireText("  CAM-03  ", "器材编号", 32));
        assertThrows(IllegalArgumentException.class,
                () -> EquipmentService.requireText("   ", "器材编号", 32));
        assertThrows(IllegalArgumentException.class,
                () -> EquipmentService.requireText("A".repeat(33), "器材编号", 32));
    }

    @Test
    void optionalTextAllowsBlankButChecksLength() {
        assertEquals("", EquipmentService.optionalText(null, "备注", 1000));
        assertEquals("", EquipmentService.optionalText("   ", "备注", 1000));
        assertEquals("课程演示", EquipmentService.optionalText("  课程演示  ", "备注", 1000));
        assertThrows(IllegalArgumentException.class,
                () -> EquipmentService.optionalText("A".repeat(1001), "备注", 1000));
    }

    @Test
    void createRejectsBlankFieldsBeforeTouchingDatabase() {
        EquipmentService service = new EquipmentService();
        assertThrows(IllegalArgumentException.class,
                () -> service.create(" ", "相机", "CAMERA", "DEMO", EquipmentStatus.AVAILABLE, ""));
        assertThrows(IllegalArgumentException.class,
                () -> service.create("CAM-09", "相机", "CAMERA", "DEMO", null, ""));
    }

    @Test
    void updateAndDeleteRequireSelectedId() {
        EquipmentService service = new EquipmentService();
        assertThrows(IllegalArgumentException.class,
                () -> service.update(0, "CAM-01", "相机", "CAMERA", "DEMO",
                        EquipmentStatus.AVAILABLE, ""));
        assertThrows(IllegalArgumentException.class, () -> service.delete(-1));
    }

    @Test
    void createRejectsMaintenanceBeforeTouchingDatabase() {
        EquipmentService service = new EquipmentService();
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.create("CAM-MAINT", "相机", "CAMERA", "DEMO",
                        EquipmentStatus.MAINTENANCE, ""));
        assertTrue(error.getMessage().contains("新增器材不能直接设为"));
    }

    @Test
    void faultReasonLengthIsCheckedBeforeTouchingDatabase() {
        EquipmentService service = new EquipmentService();
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.updateWithSpecsAndFault(1L, "CAM-01", "相机", "CAMERA", "DEMO",
                        EquipmentStatus.MAINTENANCE, "备注", null,
                        "故".repeat(EquipmentService.MAX_FAULT_REASON_LENGTH + 1)));
        assertTrue(error.getMessage().contains("故障原因"));
    }

    @Test
    void csvStatusParserRejectsDirectMaintenanceEntries() {
        IllegalArgumentException english = assertThrows(IllegalArgumentException.class,
                () -> EquipmentService.parseStatus("MAINTENANCE"));
        assertTrue(english.getMessage().contains("CSV 导入不能直接设为"));
        assertThrows(IllegalArgumentException.class, () -> EquipmentService.parseStatus("维修中"));
        assertEquals(EquipmentStatus.AVAILABLE, EquipmentService.parseStatus(""));
        assertEquals(EquipmentStatus.RETIRED, EquipmentService.parseStatus("已退役"));
    }

    @Test
    void knownCategoryCodesCoverTheDemoData() {
        assertTrue(EquipmentService.categoryCodes().containsAll(
                List.of("CAMERA", "LENS", "TRIPOD", "LIGHT", "AUDIO", "ACCESSORY")));
    }
}
