package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class EquipmentControllerErrorTest {
    @Test
    void referencedEquipmentMessageNamesFaultAndReportRecords() {
        String message = EquipmentController.friendlyError(
                new SQLException("Cannot delete or update a parent row", "23000", 1451));
        assertTrue(message.contains("故障或报障记录"));
        assertTrue(message.contains("已退役"));
        assertFalse(message.contains("只被预约"));
    }
}
