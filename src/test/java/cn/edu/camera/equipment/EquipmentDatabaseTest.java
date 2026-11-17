package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.camera.model.EquipmentStatus;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * 需要本机 MySQL 的联调测试。默认跳过，配置好 config/db.properties 后运行：
 * .\mvnw.cmd test "-DdbIntegration=true"
 */
class EquipmentDatabaseTest {

    @Test
    @EnabledIfSystemProperty(named = "dbIntegration", matches = "true")
    void readsEquipmentFromConfiguredDatabase() throws Exception {
        List<Equipment> items = new EquipmentService().loadEquipment(null, null);

        assertNotNull(items);
        assertFalse(items.isEmpty(), "equipment 表应包含 002_demo_data.sql 写入的演示器材");
        assertTrue(items.stream().allMatch(item ->
                item.assetCode() != null && !item.assetCode().isBlank() && item.status() != null));
    }

    @Test
    @EnabledIfSystemProperty(named = "dbIntegration", matches = "true")
    void filtersByKeywordAndStatus() throws Exception {
        List<Equipment> cameras = new EquipmentService()
                .loadEquipment("CAM", EquipmentStatus.AVAILABLE);

        assertFalse(cameras.isEmpty(), "演示数据里应有编号以 CAM 开头的可用相机");
        assertTrue(cameras.stream().allMatch(item -> item.status() == EquipmentStatus.AVAILABLE));
    }

    @Test
    @EnabledIfSystemProperty(named = "dbIntegration", matches = "true")
    void createsUpdatesAndDeletesEquipment() throws Exception {
        EquipmentService service = new EquipmentService();
        String code = "TMP-" + System.nanoTime();
        long id = service.create(code, "临时测试机", "CAMERA", "TEST-MODEL",
                EquipmentStatus.AVAILABLE, "由联调测试创建，结束后会删除");

        try {
            List<Equipment> created = service.loadEquipment(code, null);
            assertEquals(1, created.size());
            assertEquals(id, created.get(0).id());
            assertEquals("正常", EquipmentService.statusLabel(created.get(0).status()));

            service.update(id, code, "临时测试机-已修改", "CAMERA", "TEST-MODEL-2",
                    EquipmentStatus.MAINTENANCE, "修改后的备注");

            Equipment updated = service.loadEquipment(code, null).get(0);
            assertEquals("临时测试机-已修改", updated.name());
            assertEquals("TEST-MODEL-2", updated.modelCode());
            assertEquals(EquipmentStatus.MAINTENANCE, updated.status());
            assertEquals("修改后的备注", updated.notes());
        } finally {
            service.delete(id);
        }

        assertTrue(service.loadEquipment(code, null).isEmpty());
    }
}
