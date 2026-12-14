package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.camera.model.EquipmentStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class EquipmentStatisticsTest {
    private final List<Equipment> items = List.of(
            equipment("CAM-101", "Sony A7M4", "CAMERA", EquipmentStatus.AVAILABLE),
            equipment("CAM-102", "Canon R6", "CAMERA", EquipmentStatus.MAINTENANCE),
            equipment("LENS-201", "Sony 24-70", "LENS", EquipmentStatus.AVAILABLE));

    @Test
    void categorySlicesUseChineseLabelsAndCountDescending() {
        var slices = EquipmentStatistics.categorySlices(items);

        assertEquals(2, slices.size());
        assertEquals("相机", slices.get(0).label());
        assertEquals(2, slices.get(0).count());
        assertEquals("镜头", slices.get(1).label());
        assertEquals(1, slices.get(1).count());
    }

    @Test
    void statusSlicesIncludeOnlyNonEmptyStatuses() {
        var slices = EquipmentStatistics.statusSlices(items);

        assertEquals(2, slices.size());
        assertEquals(EquipmentStatus.AVAILABLE, slices.get(0).status());
        assertEquals(2, slices.get(0).count());
        assertEquals(EquipmentStatus.MAINTENANCE, slices.get(1).status());
        assertEquals(1, slices.get(1).count());
    }

    @Test
    void emptyResultProducesEmptySlices() {
        assertTrue(EquipmentStatistics.categorySlices(List.of()).isEmpty());
        assertTrue(EquipmentStatistics.statusSlices(List.of()).isEmpty());
    }

    private static Equipment equipment(String code, String name, String category, EquipmentStatus status) {
        return new Equipment(0L, code, name, category, "MODEL", status, "", null, "");
    }
}
