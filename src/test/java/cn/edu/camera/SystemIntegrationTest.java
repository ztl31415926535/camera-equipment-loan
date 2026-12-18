package cn.edu.camera;

import cn.edu.camera.auth.*;
import cn.edu.camera.booking.*;
import cn.edu.camera.checkout.*;
import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.equipment.*;
import cn.edu.camera.replacement.*;
import cn.edu.camera.model.*;
import java.time.LocalDateTime;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="mysqlIntegration", matches="true")
class SystemIntegrationTest {
    private TimeWindow slot(int day) {var s=LocalDateTime.now().plusDays(day);return new TimeWindow(s,s.plusHours(2));}
    private CheckoutService checkout(TestDatabase db) {return new CheckoutService("admin_demo",db::open,new CheckoutRepository());}
    private ReplacementService replacement(TestDatabase db,String name) {return new ReplacementService(name,db::open,new ReplacementRepository());}
    private EquipmentService equipment(TestDatabase db,String name) {return new EquipmentService(new EquipmentRepository(name,db::open));}

    @Test void studentReportsAreDeduplicatedAndConfirmedInTheExistingFaultTransaction() throws Exception {
        try (var db = new TestDatabase()) {
            db.execute("INSERT INTO app_user(username,display_name,role) VALUES('other','另一位学生','STUDENT')");
            var booking = new BookingService("student_demo", db::open);
            var otherBooking = new BookingService("other", db::open);
            var checkout = checkout(db);
            long camera = Long.parseLong(db.value("SELECT id FROM equipment WHERE asset_code='CAM-01'"));
            long spare = Long.parseLong(db.value("SELECT id FROM equipment WHERE asset_code='CAM-02'"));
            long checkedOut = booking.submit(camera, slot(2), "已领用后报障");
            checkout.approve(checkedOut, null);
            checkout.checkOut(checkedOut);
            assertFalse(booking.loadMyBookings().getFirst().faultReported());
            long approved = otherBooking.submit(camera, slot(3), "等待领用");
            checkout.approve(approved, null);
            long pending = otherBooking.submit(camera, slot(4), "待审批");

            var student = replacement(db, "student_demo");
            var other = replacement(db, "other");
            var administrator = replacement(db, "admin_demo");
            assertThrows(IllegalArgumentException.class, () -> other.submitStudentFault(checkedOut, "他人的器材"));
            assertThrows(IllegalArgumentException.class, () -> other.submitStudentFault(approved, "尚未领用"));
            assertThrows(IllegalArgumentException.class, other::pendingStudentFaultReports);
            try (var workers = Executors.newFixedThreadPool(2)) {
                var first = workers.submit(() -> student.submitStudentFault(checkedOut, "电池仓无法固定"));
                var second = workers.submit(() -> student.submitStudentFault(checkedOut, "电池仓无法固定"));
                assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            }
            assertEquals("0", db.value("SELECT COUNT(*) FROM fault_report"));
            assertEquals("AVAILABLE", db.value("SELECT status FROM equipment WHERE id=" + camera));
            assertEquals(1, administrator.pendingFaultEquipmentCount());
            assertTrue(booking.loadMyBookings().getFirst().faultReported());
            assertTrue(otherBooking.loadMyBookings().stream().noneMatch(row -> row.faultReported()));
            var report = administrator.pendingStudentFaultReports().getFirst();
            assertEquals(checkedOut, report.reservationId());
            assertThrows(IllegalArgumentException.class, () -> administrator.confirmStudentFault(report.id(), spare, report.reason()));
            var receipt = administrator.confirmStudentFault(report.id(), camera, report.reason());
            assertEquals(1, receipt.newlyWaiting());
            assertEquals(1, receipt.pendingAffected());
            assertEquals(0, administrator.pendingFaultEquipmentCount());
            assertEquals("1", db.value("SELECT COUNT(*) FROM student_fault_report WHERE handled_at IS NOT NULL AND handled_by IS NOT NULL AND fault_report_id IS NOT NULL"));
            assertEquals("MAINTENANCE", db.value("SELECT status FROM equipment WHERE id=" + camera));
            assertEquals("CHECKED_OUT", db.value("SELECT status FROM reservation WHERE id=" + checkedOut));
            assertEquals("REPLACEMENT_REQUIRED", db.value("SELECT status FROM reservation WHERE id=" + approved));
            assertEquals("PENDING", db.value("SELECT status FROM reservation WHERE id=" + pending));
            assertThrows(IllegalArgumentException.class, () -> administrator.confirmStudentFault(report.id(), camera, report.reason()));
            assertEquals("1", db.value("SELECT COUNT(*) FROM fault_report"));
            checkout.returnEquipment(checkedOut, "故障器材回收");
            assertEquals("RETURNED", db.value("SELECT status FROM reservation WHERE id=" + checkedOut));
            assertTrue(booking.loadMyBookings().getFirst().faultReported());

            db.execute("DROP TABLE student_fault_report");
            assertFalse(booking.loadMyBookings().getFirst().faultReported());
        }
    }

    @Test void retiredAssetReportsCanBeArchivedWithoutCreatingAFormalFault() throws Exception {
        try (var db = new TestDatabase()) {
            var booking = new BookingService("student_demo", db::open);
            var checkout = checkout(db);
            long camera = Long.parseLong(db.value("SELECT id FROM equipment WHERE asset_code='CAM-01'"));
            long loan = booking.submit(camera, slot(2), "后来退役");
            checkout.approve(loan, null);
            checkout.checkOut(loan);
            assertTrue(replacement(db, "student_demo").submitStudentFault(loan, "器材磨损"));
            checkout.returnEquipment(loan, "回收后退役");
            equipment(db, "admin_demo").update(camera, "CAM-01", "示例相机一", "CAMERA", "CAMERA",
                    EquipmentStatus.RETIRED, "退役");
            var administrator = replacement(db, "admin_demo");
            var report = administrator.pendingStudentFaultReports().getFirst();
            administrator.archiveRetiredStudentFault(report.id(), camera);
            assertEquals(0, administrator.pendingFaultEquipmentCount());
            assertEquals("0", db.value("SELECT COUNT(*) FROM fault_report"));
            assertEquals("1", db.value("SELECT COUNT(*) FROM student_fault_report WHERE handled_at IS NOT NULL AND fault_report_id IS NULL"));
        }
    }

    @Test void maintenanceAlertsAndModelRanking() throws Exception {
        try (var db = new TestDatabase()) {
            var student = new BookingService("student_demo", db::open);
            db.execute("INSERT INTO app_user(username,display_name,role) VALUES('other','其他学生','STUDENT')");
            var other = new BookingService("other", db::open);
            var items = student.loadCatalog();
            long a = items.get(0).id(), b = items.get(1).id();
            db.execute("UPDATE equipment SET name='同款相机' WHERE id IN (" + a + "," + b + ")");
            var admin = checkout(db);
            for (long camera : new long[]{a, b, a}) {
                long loan = student.submit(camera, slot(2), "外拍");
                admin.approve(loan, null);
                admin.checkOut(loan);
                admin.returnEquipment(loan, "完好");
            }
            long pending = student.submit(a, slot(4), "采访");
            long approved = student.submit(a, slot(5), "故障前已批准的预约");
            admin.approve(approved, null);
            assertEquals(0, student.maintenanceImpact().total());
            replacement(db,"admin_demo").reportFault(a, "镜头故障");
            assertEquals(new BookingService.MaintenanceImpact(1, 1), student.maintenanceImpact());
            assertEquals(java.util.Set.of(pending, approved), student.loadMyBookings().stream()
                    .filter(BookingRecord::maintenanceAffected).map(BookingRecord::id)
                    .collect(java.util.stream.Collectors.toSet()));
            assertEquals(0, other.maintenanceImpact().total());
            assertEquals("PENDING", db.value("SELECT status FROM reservation WHERE id="+pending));
            student.cancel(pending);
            assertEquals(new BookingService.MaintenanceImpact(0, 1), student.maintenanceImpact());
            var swap = replacement(db, "student_demo");
            var options = swap.loadReplacementOptions(approved);
            assertEquals(a, options.reservation().oldEquipmentId());
            assertEquals(b, options.candidates().getFirst().id());
            swap.replace(approved, a, b, "确认替代器材");
            assertEquals(0, student.maintenanceImpact().total());
            try (var connection = db.open()) {
                var stats = new cn.edu.camera.stats.StatisticsService();
                var ranks = stats.topEquipment(connection, null);
                assertEquals(1, ranks.size());
                assertEquals(3, ranks.getFirst().count());
                assertEquals(b, ranks.getFirst().equipmentId());
                assertEquals(b, ranks.getFirst().detailEquipmentId());
                replacement(db, "admin_demo").reportFault(b, "备用相机维修");
                var unavailable = stats.topEquipment(connection, null).getFirst();
                assertEquals(0, unavailable.equipmentId());
                assertEquals(Math.min(a, b), unavailable.detailEquipmentId());
            }
        }
    }

    @Test void loginEquipmentBookingCheckoutAndReturn() throws Exception {
        try(var db=new TestDatabase()) {
            var auth=new AuthService(db::open);
            char[] secret="Student@123".toCharArray();
            assertFalse(auth.login("student_demo",secret).isAdmin());
            assertEquals('\0',secret[0]);
            assertTrue(auth.login("admin_demo","Admin@123".toCharArray()).isAdmin());
            assertThrows(IllegalArgumentException.class,()->auth.login("student_demo","wrong".toCharArray()));
            assertThrows(IllegalArgumentException.class,()->auth.login("' OR 1=1 --","wrong".toCharArray()));
            var equipment=equipment(db,"admin_demo");
            long camera=equipment.create("FLOW-01","流程测试相机","CAMERA","FLOW",EquipmentStatus.AVAILABLE,"");
            equipment.update(camera,"FLOW-01","流程测试相机二","CAMERA","FLOW",EquipmentStatus.AVAILABLE,"校验备注");
            assertEquals("流程测试相机二",equipment.loadEquipment("FLOW",null).getFirst().name());
            var booking=new BookingService("student_demo",db::open);
            long id=booking.submit(camera,slot(1),"学院活动拍摄");
            var admin=checkout(db);admin.approve(id,"同意借用");admin.checkOut(id);
            // Adjacent future reservation may be approved but cannot be physically handed out yet.
            var first=slot(3);long second=booking.submit(camera,first,"第二次拍摄");admin.approve(second,null);
            assertThrows(IllegalArgumentException.class,()->admin.checkOut(second));
            admin.returnEquipment(id,"电池和存储卡齐全");admin.checkOut(second);admin.returnEquipment(second,"完好");
            var returned=booking.load().bookings().stream().filter(r->r.id()==id).findFirst().orElseThrow();
            assertEquals(ReservationStatus.RETURNED,returned.status());assertEquals("同意借用",returned.reviewNote());
            assertEquals("电池和存储卡齐全",returned.returnNote());
            assertThrows(java.sql.SQLException.class,()->equipment.delete(camera));
            long disposable=equipment.create("DELETE-01","可删除器材","CAMERA","EMPTY",EquipmentStatus.AVAILABLE,"");
            equipment.delete(disposable);assertTrue(equipment.loadEquipment("DELETE-01",null).isEmpty());
        }
    }

    @Test void equipmentFaultStudentConfirmationAndRecovery() throws Exception {
        try(var db=new TestDatabase()) {
            var booking=new BookingService("student_demo",db::open);var admin=checkout(db);
            long old=Long.parseLong(db.value("SELECT id FROM equipment WHERE asset_code='CAM-01'"));
            long target=Long.parseLong(db.value("SELECT id FROM equipment WHERE asset_code='CAM-02'"));
            long id=booking.submit(old,slot(1),"故障换机演示");admin.approve(id,null);
            var equipment=equipment(db,"admin_demo");
            equipment.update(old,"CAM-01","示例相机一","CAMERA","CAMERA",EquipmentStatus.MAINTENANCE,"镜头无法对焦");
            assertEquals("REPLACEMENT_REQUIRED",db.value("SELECT status FROM reservation WHERE id="+id));
            assertEquals("镜头无法对焦",db.value("SELECT reason FROM fault_report ORDER BY id DESC LIMIT 1"));
            assertThrows(IllegalArgumentException.class,()->equipment.update(old,"CAM-01","相机","CAMERA","CAMERA",EquipmentStatus.AVAILABLE,"修复"));
            var student=replacement(db,"student_demo");assertEquals(target,student.candidates(id).getFirst().id());
            assertThrows(IllegalArgumentException.class,()->replacement(db,"admin_demo").replace(id,old,target,"管理员不能代学生确认"));
            db.execute("INSERT INTO app_user(username,display_name,role) VALUES('other','其他学生','STUDENT')");
            assertThrows(IllegalArgumentException.class,()->replacement(db,"other").candidates(id));
            assertThrows(IllegalArgumentException.class,()->replacement(db,"other").replace(id,old,target,"越权"));
            assertThrows(IllegalArgumentException.class,()->replacement(db,"student_demo").reportFault(target,"越权登记"));
            assertThrows(IllegalArgumentException.class,()->equipment(db,"student_demo").loadEquipment(null,null));
            student.replace(id,old,target,"学生同意更换同型号相机");
            assertEquals("APPROVED",db.value("SELECT status FROM reservation WHERE id="+id));
            assertEquals(Long.toString(target),db.value("SELECT equipment_id FROM reservation WHERE id="+id));
            assertEquals("1",db.value("SELECT COUNT(*) FROM replacement_history WHERE reservation_id="+id));
            assertThrows(IllegalArgumentException.class,()->student.replace(id,old,target,"重复点击"));
            equipment.update(old,"CAM-01","示例相机一","CAMERA","CAMERA",EquipmentStatus.AVAILABLE,"已修复");
            admin.checkOut(id);admin.returnEquipment(id,"替代器材验收完好");
            assertTrue(replacement(db,"admin_demo").history().contains("CAM-01 → CAM-02"));
        }
    }

    @Test void concurrentReplacementCannotTakeSameSlotAndCancellationUnblocksRecovery() throws Exception {
        try(var db=new TestDatabase()) {
            var e=equipment(db,"admin_demo");var b=new BookingService("student_demo",db::open);var a=checkout(db);
            long one=e.create("A","相机A","CAMERA","RACE",EquipmentStatus.AVAILABLE,"");
            long two=e.create("B","相机B","CAMERA","RACE",EquipmentStatus.AVAILABLE,"");
            long spare=e.create("C","相机C","CAMERA","RACE",EquipmentStatus.AVAILABLE,"");
            var time=slot(2);long r1=b.submit(one,time,"一"),r2=b.submit(two,time,"二");
            a.approve(r1,null);a.approve(r2,null);
            var f=replacement(db,"admin_demo");f.reportFault(one,"故障一");f.reportFault(two,"故障二");
            var student=replacement(db,"student_demo");var gate=new CountDownLatch(1);
            try(var pool=Executors.newFixedThreadPool(2)) {
                Callable<Boolean> first=()->{gate.await();try{student.replace(r1,one,spare,"确认");return true;}catch(IllegalArgumentException ex){return false;}};
                Callable<Boolean> second=()->{gate.await();try{student.replace(r2,two,spare,"确认");return true;}catch(IllegalArgumentException ex){return false;}};
                var x=pool.submit(first);var y=pool.submit(second);gate.countDown();
                assertNotEquals(x.get(20,TimeUnit.SECONDS),y.get(20,TimeUnit.SECONDS));
            }
            long waiting=Long.parseLong(db.value("SELECT id FROM reservation WHERE status='REPLACEMENT_REQUIRED'"));
            assertTrue(student.candidates(waiting).isEmpty());b.cancel(waiting);
            assertEquals("CANCELLED",db.value("SELECT status FROM reservation WHERE id="+waiting));
            assertEquals("1",db.value("SELECT COUNT(*) FROM replacement_history"));
        }
    }
}
