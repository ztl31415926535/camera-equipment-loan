package cn.edu.camera.stats;

import cn.edu.camera.TestDatabase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named="mysqlIntegration",matches="true")
class StatisticsIntegrationTest {
    @Test
    void filtersLoansAndFaultsWithoutChangingCurrentEquipmentCounts() throws Exception {
        Path config=Files.createTempFile(Path.of("target"),"statistics-db-",".properties");
        String previous=System.getProperty("camera.db.config");
        try(var db=new TestDatabase()) {
            db.writeConfiguration(config);
            System.setProperty("camera.db.config",config.toAbsolutePath().toString());
            db.execute("DELETE FROM replacement_history");
            db.execute("DELETE FROM reservation");
            db.execute("DELETE FROM fault_report");
            db.execute("UPDATE equipment SET name='测试相机',model_code='TEST-SAME',category='CAMERA',brand='测试品牌',"
                    + "status=CASE WHEN asset_code='CAM-01' THEN 'MAINTENANCE' ELSE status END "
                    + "WHERE asset_code IN ('CAM-01','CAM-02')");
            long cameraOne=Long.parseLong(db.value("SELECT id FROM equipment WHERE asset_code='CAM-01'"));
            long cameraTwo=Long.parseLong(db.value("SELECT id FROM equipment WHERE asset_code='CAM-02'"));
            long student=Long.parseLong(db.value("SELECT id FROM app_user WHERE username='student_demo'"));
            LocalDateTime now=LocalDateTime.now().withNano(0);
            insertLoan(db,student,cameraOne,now.minusDays(40));
            insertLoan(db,student,cameraOne,now.minusDays(5));
            insertLoan(db,student,cameraOne,now.minusDays(2));
            insertLoan(db,student,cameraTwo,now.minusDays(45));
            insertLoan(db,student,cameraTwo,now.minusDays(1));
            insertFault(db,cameraOne,now.minusDays(40));
            insertFault(db,cameraOne,now.minusDays(10));
            insertFault(db,cameraOne,now.minusDays(2));

            StatisticsService service=new StatisticsService();
            var all=service.load(false);
            var recent=service.load(true);

            assertEquals(5,all.borrowTotal());
            assertEquals(3,recent.borrowTotal());
            assertEquals(3,all.faultTotal());
            assertEquals(2,recent.faultTotal());
            assertEquals(3,all.equipmentTotal());
            assertEquals(3,recent.equipmentTotal());
            assertEquals(1,all.maintenanceTotal());
            assertEquals(1,recent.maintenanceTotal());
            assertEquals(1,all.topEquipment().size());
            assertEquals(1,recent.topEquipment().size());
            assertEquals(5,all.topEquipment().getFirst().count());
            assertEquals(3,recent.topEquipment().getFirst().count());
            assertEquals(cameraTwo,recent.topEquipment().getFirst().equipmentId());
            assertTrue(all.categories().stream().anyMatch(slice -> slice.label().equals("相机") && slice.count() == 2));
            assertTrue(all.categories().stream().noneMatch(slice -> slice.label().equals("CAMERA")));
            // The two inventory donut charts are current snapshots and never follow the date range.
            assertEquals(all.categories(), recent.categories());
            assertEquals(all.statuses(), recent.statuses());
            assertEquals(2, recent.categories().stream().filter(slice -> slice.label().equals("相机")).findFirst().orElseThrow().count());

            // Both ranking rows carry the queried category, translated once for display and details.
            var allTop = all.topEquipment().getFirst();
            var recentTop = recent.topEquipment().getFirst();
            assertEquals("CAMERA", allTop.category());
            assertEquals("CAMERA", recentTop.category());
            assertEquals("相机", StatisticsCopy.categoryLabel(allTop.category()));
            String allDetail = StatisticsCopy.rankingDetail(allTop.category(), allTop.name(), allTop.model(),
                    allTop.count(), allTop.equipmentId() != 0);
            String recentDetail = StatisticsCopy.rankingDetail(recentTop.category(), recentTop.name(), recentTop.model(),
                    recentTop.count(), recentTop.equipmentId() != 0);
            assertTrue(allDetail.contains("测试相机（TEST-SAME）"));
            assertTrue(allDetail.contains("相机"), allDetail);
            assertTrue(allDetail.contains("借用 5 次"), allDetail);
            assertTrue(recentDetail.contains("借用 3 次"), recentDetail);
            assertTrue(recentDetail.contains("相机"), recentDetail);
            assertTrue(!allDetail.contains("CAMERA") && !recentDetail.contains("CAMERA"));
            assertEquals("全部时间 · 按实际借用次数", StatisticsCopy.rankingScope(StatisticsRange.ALL_TIME));
            assertEquals("近30天 · 按实际借用次数", StatisticsCopy.rankingScope(StatisticsRange.RECENT_30_DAYS));

            // Switching 30 days -> all must not retain the filtered counts or scope.
            var allAgain = service.load(false);
            var recentAgain = service.load(true);
            assertEquals(all, allAgain);
            assertEquals(recent, recentAgain);
            assertEquals(5, allAgain.borrowTotal());
            assertEquals(3, allAgain.faultTotal());
            assertEquals(1, allAgain.topEquipment().size());
            assertEquals(5, allAgain.topEquipment().getFirst().count());
            assertEquals(3, recentAgain.topEquipment().getFirst().count());
            assertEquals("全部时间 · 按实际借用次数", StatisticsCopy.rankingScope(StatisticsRange.ofRecent(false)));
            assertEquals("近30天 · 按实际借用次数", StatisticsCopy.rankingScope(StatisticsRange.ofRecent(true)));
        } finally {
            if(previous==null) System.clearProperty("camera.db.config");
            else System.setProperty("camera.db.config",previous);
            Files.deleteIfExists(config);
        }
    }

    private static void insertLoan(TestDatabase db,long student,long equipment,
            LocalDateTime checkedOut) throws Exception {
        String sql="INSERT INTO reservation(student_id,equipment_id,start_at,end_at,purpose,status,checked_out_at,returned_at) "
                + "VALUES (?,?,?,?,?,'RETURNED',?,?)";
        try(Connection connection=db.open();PreparedStatement statement=connection.prepareStatement(sql)) {
            LocalDateTime start=checkedOut.minusHours(2);
            statement.setLong(1,student);
            statement.setLong(2,equipment);
            statement.setTimestamp(3,Timestamp.valueOf(start));
            statement.setTimestamp(4,Timestamp.valueOf(checkedOut));
            statement.setString(5,"统计测试");
            statement.setTimestamp(6,Timestamp.valueOf(checkedOut));
            statement.setTimestamp(7,Timestamp.valueOf(checkedOut.plusHours(2)));
            statement.executeUpdate();
        }
    }

    private static void insertFault(TestDatabase db,long equipment,LocalDateTime when) throws Exception {
        long operator=Long.parseLong(db.value("SELECT id FROM app_user WHERE username='admin_demo'"));
        try(Connection connection=db.open();PreparedStatement statement=connection.prepareStatement(
                "INSERT INTO fault_report(equipment_id,operator_id,reason,created_at) VALUES (?,?,?,?)")) {
            statement.setLong(1,equipment);
            statement.setLong(2,operator);
            statement.setString(3,"统计测试故障");
            statement.setTimestamp(4,Timestamp.valueOf(when));
            statement.executeUpdate();
        }
    }
}
