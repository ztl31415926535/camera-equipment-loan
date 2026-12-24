package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.edu.camera.model.EquipmentStatus;
import java.util.List;
import cn.edu.camera.TestDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * 需要本机 MySQL 的独立测试库。默认跳过，完整参数见 README：
 * .\mvnw.cmd test "-DmysqlIntegration=true"
 */
@EnabledIfSystemProperty(named = "mysqlIntegration", matches = "true")
class EquipmentDatabaseTest {
    private TestDatabase db;
    private EquipmentService service;
    @BeforeEach void setup() throws Exception { db=new TestDatabase();service=new EquipmentService(new EquipmentRepository("admin_demo",db::open)); }
    @AfterEach void close() throws Exception { if(db!=null)db.close(); }

    @Test

    void readsEquipmentFromConfiguredDatabase() throws Exception {
        List<Equipment> items = service.loadEquipment(null, null);

        assertNotNull(items);
        assertFalse(items.isEmpty(), "equipment 表应包含 002_demo_data.sql 写入的演示器材");
        assertTrue(items.stream().allMatch(item ->
                item.assetCode() != null && !item.assetCode().isBlank() && item.status() != null));
    }

    @Test

    void filtersByKeywordAndStatus() throws Exception {
        List<Equipment> cameras = service.loadEquipment("CAM", EquipmentStatus.AVAILABLE);

        assertFalse(cameras.isEmpty(), "演示数据里应有编号以 CAM 开头的可用相机");
        assertTrue(cameras.stream().allMatch(item -> item.status() == EquipmentStatus.AVAILABLE));
    }

    @Test

    void createsUpdatesAndDeletesEquipment() throws Exception {

        String code = "TMP-" + System.nanoTime();
        long id = service.create(code, "临时测试机", "CAMERA", "TEST-MODEL",
                EquipmentStatus.AVAILABLE, "由联调测试创建，结束后会删除");

        try {
            List<Equipment> created = service.loadEquipment(code, null);
            assertEquals(1, created.size());
            assertEquals(id, created.get(0).id());
            assertEquals("正常", EquipmentService.statusLabel(created.get(0).status()));

            service.update(id, code, "临时测试机-已修改", "CAMERA", "TEST-MODEL-2",
                    EquipmentStatus.AVAILABLE, "修改后的备注");

            Equipment updated = service.loadEquipment(code, null).get(0);
            assertEquals("临时测试机-已修改", updated.name());
            assertEquals("TEST-MODEL-2", updated.modelCode());
            assertEquals(EquipmentStatus.AVAILABLE, updated.status());
            assertEquals("修改后的备注", updated.notes());
        } finally {
            service.delete(id);
        }

        assertTrue(service.loadEquipment(code, null).isEmpty());
    }

    @Test
    void maintenanceRequiresFaultReasonAndCanBeEditedAndRecovered() throws Exception {
        String code = "FAULT-" + System.nanoTime();
        long id = service.create(code, "故障流程测试机", "CAMERA", "FAULT-MODEL",
                EquipmentStatus.AVAILABLE, "原始备注");
        try {
            IllegalArgumentException missing = assertThrows(IllegalArgumentException.class,
                    () -> service.updateWithSpecsAndFault(id, code, "故障流程测试机", "CAMERA", "FAULT-MODEL",
                            EquipmentStatus.MAINTENANCE, "普通备注", null, "   "));
            assertTrue(missing.getMessage().contains("故障原因"));
            Equipment unchanged = service.loadEquipment(code, null).get(0);
            assertEquals(EquipmentStatus.AVAILABLE, unchanged.status());
            assertEquals("原始备注", unchanged.notes());

            service.updateWithSpecsAndFault(id, code, "故障流程测试机", "CAMERA", "FAULT-MODEL",
                    EquipmentStatus.MAINTENANCE, "送修备注", null, "镜头无法对焦");
            Equipment inMaintenance = service.loadEquipment(code, null).get(0);
            assertEquals(EquipmentStatus.MAINTENANCE, inMaintenance.status());
            assertEquals("送修备注", inMaintenance.notes());
            assertEquals("镜头无法对焦", db.value(
                    "SELECT reason FROM fault_report WHERE equipment_id=" + id));

            service.updateWithSpecsAndFault(id, code, "故障流程测试机", "CAMERA", "FAULT-MODEL",
                    EquipmentStatus.MAINTENANCE, "继续观察", null, "");
            assertEquals("继续观察", service.loadEquipment(code, null).get(0).notes());

            service.updateWithSpecsAndFault(id, code, "故障流程测试机", "CAMERA", "FAULT-MODEL",
                    EquipmentStatus.AVAILABLE, "修复完成", null, "");
            assertEquals(EquipmentStatus.AVAILABLE, service.loadEquipment(code, null).get(0).status());

            service.update(id, code, "故障流程测试机", "CAMERA", "FAULT-MODEL",
                    EquipmentStatus.RETIRED, "测试结束退役");
            IllegalArgumentException fromRetired = assertThrows(IllegalArgumentException.class,
                    () -> service.updateWithSpecsAndFault(id, code, "故障流程测试机", "CAMERA", "FAULT-MODEL",
                            EquipmentStatus.MAINTENANCE, "", null, "再次故障"));
            assertTrue(fromRetired.getMessage().contains("已退役"));
        } finally {
            db.execute("DELETE FROM fault_report WHERE equipment_id=" + id);
            service.delete(id);
        }
    }
}
