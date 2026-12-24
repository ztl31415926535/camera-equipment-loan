package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;

class EquipmentDetailViewTest {
    @Test
    void emptyStateDistinguishesNoDataFromUninitializedDefinitions() {
        String available = EquipmentDetailView.emptySpecMessage(true);
        String missingTable = EquipmentDetailView.emptySpecMessage(false);

        assertTrue(available.contains("暂无技术参数"));
        assertTrue(!available.contains("007_equipment_catalog.sql"));
        assertTrue(missingTable.contains("尚未初始化"));
        assertTrue(missingTable.contains("007_equipment_catalog.sql"));
    }

    @Test
    void missingSpecTableErrorMentionsMigration() {
        String message = EquipmentDetailView.describeSpecError(
                new SQLException("Table 'db.equipment_spec' doesn't exist", "42S02"));
        assertTrue(message.contains("参数表尚未初始化"));
        assertTrue(message.contains("007_equipment_catalog.sql"));
        assertEquals("连接失败", EquipmentDetailView.describeSpecError(new IllegalStateException("连接失败")));
    }
}
