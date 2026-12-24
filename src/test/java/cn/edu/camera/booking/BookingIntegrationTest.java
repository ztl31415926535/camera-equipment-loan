package cn.edu.camera.booking;

import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.model.ReservationStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;

class BookingIntegrationTest {
    @Test
    @EnabledIfSystemProperty(named = "mysqlIntegration", matches = "true")
    void studentWorkflowAgainstIsolatedMysqlDatabase() throws Exception {
        var credentials = new Properties();
        try (var reader = Files.newBufferedReader(Path.of(System.getProperty("mysqlAdminConfig")))) {
            credentials.load(reader);
        }
        String database = "camera_booking_test_" + UUID.randomUUID().toString().replace("-", "");
        String server = "jdbc:mysql://127.0.0.1:" + System.getProperty("mysqlPort", "3306") + "/";
        String options = "?characterEncoding=UTF-8&connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true";
        String user = credentials.getProperty("user");
        String password = credentials.getProperty("password");
        try (var admin = DriverManager.getConnection(server + options, user, password)) {
            try {
                for (String script : new String[]{"001_schema.sql", "002_demo_data.sql", "004_login_and_faults.sql", "005_reservation_group.sql", "006_brand_and_catalog_copy.sql"}) {
                    String sql = Files.readString(Path.of("database", script))
                            .replaceAll("(?m)^--.*$", "").replace("camera_loan", database);
                    for (String command : sql.split(";")) {
                        if (!command.isBlank()) {
                            try (var statement = admin.createStatement()) { statement.execute(command); }
                        }
                    }
                }
                BookingService.ConnectionProvider connections =
                        () -> DriverManager.getConnection(server + database + options, user, password);
                var student = new BookingService("student_demo", connections);
                var repository = new BookingRepository();
                var data = student.load();
                assertEquals(3, data.equipment().size());
                long camera = data.equipment().getFirst().id();
                var start = LocalDateTime.now().plusDays(2).withHour(14).withMinute(0).withSecond(0).withNano(0);
                var interval = new TimeWindow(start, start.plusHours(2));
                long first = student.submit(camera, interval, "测试用途 ' 中文");
                assertEquals(ReservationStatus.PENDING, new BookingService("student_demo", connections).load().bookings().getFirst().status());
                assertFalse(student.hasConflict(camera, interval));
                assertThrows(IllegalArgumentException.class, () -> student.submit(camera, interval, "重复"));
                assertThrows(IllegalArgumentException.class, () -> student.submit(camera, interval, " "));
                assertThrows(IllegalArgumentException.class, () -> student.submit(camera, interval, "字".repeat(501)));
                try (var connection = connections.open(); var statement = connection.createStatement()) {
                    statement.executeUpdate("INSERT INTO app_user(username,display_name,role) VALUES ('student_two','第二学生','STUDENT')");
                }
                var other = new BookingService("student_two", connections);
                assertTrue(other.load().bookings().isEmpty());
                assertThrows(IllegalArgumentException.class, () -> other.cancel(first));
                assertThrows(IllegalArgumentException.class, () -> new BookingService("admin_demo", connections).load());
                student.cancel(first);
                assertEquals(ReservationStatus.CANCELLED, student.load().bookings().getFirst().status());
                assertThrows(IllegalArgumentException.class, () -> student.cancel(first));
                long approved = student.submit(camera, interval, "再次申请");
                try (var connection = connections.open(); var statement = connection.createStatement()) {
                    statement.executeUpdate("UPDATE reservation SET status='APPROVED' WHERE id=" + approved);
                    assertTrue(repository.hasConflict(connection, camera, interval, null));
                    assertFalse(repository.hasConflict(connection, camera, interval, approved));
                }
                assertTrue(student.hasConflict(camera, new TimeWindow(start.plusHours(1), start.plusHours(3))));
                assertFalse(student.hasConflict(camera, new TimeWindow(start.plusHours(2), start.plusHours(4))));
                assertFalse(student.hasConflict(data.equipment().get(1).id(), interval));
                assertThrows(IllegalArgumentException.class, () -> student.cancel(approved));
                try (var connection = connections.open(); var statement = connection.createStatement()) {
                    statement.executeUpdate("UPDATE reservation SET status='CHECKED_OUT', start_at=NOW()-INTERVAL 2 DAY, end_at=NOW()-INTERVAL 1 DAY WHERE id=" + approved);
                }
                assertTrue(student.hasConflict(camera, interval));
                var overdueRejected = assertThrows(IllegalArgumentException.class,
                        () -> student.submit(camera, new TimeWindow(start.plusDays(1), start.plusDays(1).plusHours(2)), "逾期器材仍可约"));
                assertTrue(overdueRejected.getMessage().contains("逾期未还"));
                try (var connection = connections.open(); var statement = connection.createStatement()) {
                    statement.executeUpdate("UPDATE equipment SET status='MAINTENANCE' WHERE id=" + camera);
                }
                assertThrows(IllegalArgumentException.class, () -> student.submit(camera, new TimeWindow(start.plusDays(1), start.plusDays(1).plusHours(2)), "维修器材"));
                assertEquals(2, student.load().equipment().size());
                long thirdCamera = data.equipment().get(2).id();
                long expiredApproval = student.submit(thirdCamera, interval, "过期审批可撤回");
                try (var connection = connections.open(); var statement = connection.createStatement()) {
                    statement.executeUpdate("UPDATE reservation SET status='APPROVED', start_at=NOW()-INTERVAL 2 DAY, end_at=NOW()-INTERVAL 1 DAY WHERE id=" + expiredApproval);
                }
                student.cancel(expiredApproval);
                assertEquals(ReservationStatus.CANCELLED, student.load().bookings().stream()
                        .filter(b -> b.id() == expiredApproval).findFirst().orElseThrow().status());
                long replacementRequired = student.submit(thirdCamera, interval, "待换机可撤回");
                try (var connection = connections.open(); var statement = connection.createStatement()) {
                    statement.executeUpdate("UPDATE reservation SET status='REPLACEMENT_REQUIRED' WHERE id=" + replacementRequired);
                }
                student.cancel(replacementRequired);
                assertEquals(ReservationStatus.CANCELLED, student.load().bookings().stream()
                        .filter(b -> b.id() == replacementRequired).findFirst().orElseThrow().status());
                long secondCamera = data.equipment().get(1).id();
                var gate = new CountDownLatch(1);
                try (var pool = Executors.newFixedThreadPool(2)) {
                    Callable<Boolean> submitTogether = () -> {
                        gate.await();
                        try {
                            student.submit(secondCamera, interval, "并发重复测试");
                            return true;
                        } catch (IllegalArgumentException duplicate) {
                            return false;
                        }
                    };
                    var one = pool.submit(submitTogether);
                    var two = pool.submit(submitTogether);
                    gate.countDown();
                    assertNotEquals(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS));
                }
                assertEquals(1, student.load().bookings().stream().filter(b -> b.status() == ReservationStatus.PENDING).count());
            } finally {
                try (var statement = admin.createStatement()) {
                    statement.execute("DROP DATABASE IF EXISTS " + database);
                }
            }
        }
    }
}
