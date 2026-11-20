package cn.edu.camera.replacement;

import cn.edu.camera.model.EquipmentStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReplacementServiceTest {
    @Test
    void reasonIsTrimmedAndValidated() {
        assertEquals("镜头故障", ReplacementService.requireReason("  镜头故障  "));
        assertThrows(IllegalArgumentException.class,
                () -> ReplacementService.requireReason(" "));
        assertThrows(IllegalArgumentException.class,
                () -> ReplacementService.requireReason("故".repeat(501)));
    }

    @Test
    void replacementMustUseTheSameModel() {
        var oldEquipment = item(1, "CAM-01", "MODEL-A", EquipmentStatus.MAINTENANCE);
        var sameModel = item(2, "CAM-02", "MODEL-A", EquipmentStatus.AVAILABLE);
        var otherModel = item(3, "CAM-03", "MODEL-B", EquipmentStatus.AVAILABLE);
        assertTrue(ReplacementService.sameModel(oldEquipment, sameModel));
        assertFalse(ReplacementService.sameModel(oldEquipment, otherModel));
        assertFalse(ReplacementService.sameModel(null, sameModel));
    }

    private static EquipmentItem item(long id, String code, String model,
                                      EquipmentStatus status) {
        return new EquipmentItem(id, code, "测试相机", model, status);
    }
}
