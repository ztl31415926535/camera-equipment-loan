package cn.edu.camera.checkout;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CheckoutIntegrationTest {
    @Test
    @EnabledIfSystemProperty(named = "mysqlIntegration", matches = "true")
    void approveCheckoutReturnAndConcurrentApproval() throws Exception {
        var credentials = new Properties();
        try (var reader = Files.newBufferedReader(Path.of(System.getProperty("mysqlAdminConfig")))) {
            credentials.load(reader);
        }
        String database = "camera_checkout_test_"
                + UUID.randomUUID().toString().replace("-", "");
        String port = System.getProperty("mysqlPort", "3306");
        String server = "jdbc:mysql://127.0.0.1:" + port + "/";
        String options = "?characterEncoding=UTF-8&connectionTimeZone=%2B08:00"
                + "&forceConnectionTimeZoneToSession=true";
        String user = credentials.getProperty("user");
        String password = credentials.getProperty("password");

        try (var admin = DriverManager.getConnection(server + options, user, password)) {
            try {
                for (String script : new String[]{"001_schema.sql", "002_demo_data.sql", "004_login_and_faults.sql", "005_reservation_group.sql", "006_brand_and_catalog_copy.sql"}) {
                    String sql = Files.readString(Path.of("database", script))
                            .replaceAll("(?m)^--.*$", "").replace("camera_loan", database);
                    for (String command : sql.split(";")) {
                        if (!command.isBlank()) {
                            try (var statement = admin.createStatement()) {
                                statement.execute(command);
                            }
                        }
                    }
                }

                CheckoutService.ConnectionProvider connections =
                        () -> DriverManager.getConnection(server + database + options, user, password);
                var service = new CheckoutService("admin_demo", connections,
                        new CheckoutRepository());
                long studentId;
                long adminId;
                long cameraOne;
                long cameraTwo;
                long tripod;
                try (var connection = connections.open()) {
                    studentId = id(connection,
                            "SELECT id FROM app_user WHERE username='student_demo'");
                    adminId = id(connection,
                            "SELECT id FROM app_user WHERE username='admin_demo'");
                    cameraOne = id(connection,
                            "SELECT id FROM equipment WHERE asset_code='CAM-01'");
                    cameraTwo = id(connection,
                            "SELECT id FROM equipment WHERE asset_code='CAM-02'");
                    tripod = id(connection,
                            "SELECT id FROM equipment WHERE asset_code='TRI-01'");
                }

                LocalDateTime start = LocalDateTime.now().plusDays(2)
                        .withHour(14).withMinute(0).withSecond(0).withNano(0);
                long pending = insert(connections, studentId, cameraOne, start,
                        start.plusHours(2), "PENDING");
                assertEquals(1, service.load().stream()
                        .filter(item -> item.id() == pending).count());

                service.approve(pending, "  同意  ");
                try (var connection = connections.open()) {
                    assertEquals("APPROVED", text(connection,
                            "SELECT status FROM reservation WHERE id=" + pending));
                    assertEquals("同意", text(connection,
                            "SELECT review_note FROM reservation WHERE id=" + pending));
                    assertEquals(adminId, id(connection,
                            "SELECT reviewed_by FROM reservation WHERE id=" + pending));
                    assertNotNull(timestamp(connection,
                            "SELECT reviewed_at FROM reservation WHERE id=" + pending));
                }

                long overlapping = insert(connections, studentId, cameraOne,
                        start.plusMinutes(30), start.plusHours(2).plusMinutes(30), "PENDING");
                assertThrows(IllegalArgumentException.class,
                        () -> service.approve(overlapping, null));
                assertStatus(connections, overlapping, "PENDING");

                long adjacent = insert(connections, studentId, cameraOne,
                        start.plusHours(2), start.plusHours(4), "PENDING");
                service.approve(adjacent, null);
                assertStatus(connections, adjacent, "APPROVED");

                service.checkOut(pending);
                try (var connection = connections.open()) {
                    assertEquals("CHECKED_OUT", text(connection,
                            "SELECT status FROM reservation WHERE id=" + pending));
                    assertNotNull(timestamp(connection,
                            "SELECT checked_out_at FROM reservation WHERE id=" + pending));
                }
                assertThrows(IllegalArgumentException.class, () -> service.checkOut(pending));

                service.returnEquipment(pending, "  电池、存储卡齐全  ");
                try (var connection = connections.open()) {
                    assertEquals("RETURNED", text(connection,
                            "SELECT status FROM reservation WHERE id=" + pending));
                    assertEquals("电池、存储卡齐全", text(connection,
                            "SELECT return_note FROM reservation WHERE id=" + pending));
                    assertNotNull(timestamp(connection,
                            "SELECT returned_at FROM reservation WHERE id=" + pending));
                }
                assertThrows(IllegalArgumentException.class,
                        () -> service.returnEquipment(pending, "再次归还"));

                long overdue = insert(connections, studentId, cameraOne,
                        LocalDateTime.now().minusDays(2), LocalDateTime.now().minusDays(1),
                        "CHECKED_OUT");
                long approvedAfterOverdue = insert(connections, studentId, cameraOne,
                        LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(2),
                        "APPROVED");
                assertThrows(IllegalArgumentException.class,
                        () -> service.checkOut(approvedAfterOverdue));
                assertStatus(connections, approvedAfterOverdue, "APPROVED");
                assertStatus(connections, overdue, "CHECKED_OUT");

                long maintenance = insert(connections, studentId, cameraTwo, start,
                        start.plusHours(2), "PENDING");
                try (var connection = connections.open();
                     var update = connection.createStatement()) {
                    update.executeUpdate(
                            "UPDATE equipment SET status='MAINTENANCE' WHERE id=" + cameraTwo);
                }
                assertThrows(IllegalArgumentException.class,
                        () -> service.approve(maintenance, null));
                assertStatus(connections, maintenance, "PENDING");
                try (var connection = connections.open();
                     var update = connection.createStatement()) {
                    update.executeUpdate(
                            "UPDATE equipment SET status='AVAILABLE' WHERE id=" + cameraTwo);
                }

                long rejected = insert(connections, studentId, tripod, start,
                        start.plusHours(2), "PENDING");
                service.reject(rejected, "用途与课程无关");
                assertStatus(connections, rejected, "REJECTED");
                try (var connection = connections.open()) {
                    assertEquals("用途与课程无关", text(connection,
                            "SELECT review_note FROM reservation WHERE id=" + rejected));
                }

                long expired = insert(connections, studentId, tripod,
                        LocalDateTime.now().minusDays(2), LocalDateTime.now().minusDays(1),
                        "PENDING");
                assertThrows(IllegalArgumentException.class,
                        () -> service.approve(expired, null));
                assertStatus(connections, expired, "PENDING");
                assertThrows(IllegalArgumentException.class,
                        () -> service.reject(expired, "超时未审批"));
                assertStatus(connections, expired, "PENDING");

                long expiredApproved = insert(connections, studentId, tripod,
                        LocalDateTime.now().minusDays(2), LocalDateTime.now().minusDays(1),
                        "APPROVED");
                assertThrows(IllegalArgumentException.class,
                        () -> service.checkOut(expiredApproved));
                assertStatus(connections, expiredApproved, "APPROVED");
                var loadedRows = service.load();
                var overdueRow = loadedRows.stream().filter(item -> item.id() == approvedAfterOverdue)
                        .findFirst().orElseThrow();
                assertEquals("student_demo", overdueRow.studentUsername());
                assertEquals("3号模块集成测试", overdueRow.purpose());
                assertEquals(true, overdueRow.slotConflict());
                assertEquals(true, overdueRow.otherCheckedOut());
                assertEquals("学生", overdueRow.studentName());
                assertEquals("学生（账号：student_demo）", overdueRow.studentDetail());

                LocalDateTime later = start.plusDays(7);
                long first = insert(connections, studentId, cameraTwo, later,
                        later.plusHours(2), "PENDING");
                long second = insert(connections, studentId, cameraTwo, later,
                        later.plusHours(2), "PENDING");
                var gate = new CountDownLatch(1);
                try (var pool = Executors.newFixedThreadPool(2)) {
                    Callable<Boolean> attemptFirst = () -> attempt(service, first, gate);
                    Callable<Boolean> attemptSecond = () -> attempt(service, second, gate);
                    var one = pool.submit(attemptFirst);
                    var two = pool.submit(attemptSecond);
                    gate.countDown();
                    assertNotEquals(one.get(20, TimeUnit.SECONDS),
                            two.get(20, TimeUnit.SECONDS));
                }
                try (var connection = connections.open()) {
                    assertEquals(1, id(connection,
                            "SELECT COUNT(*) FROM reservation WHERE id IN ("
                                    + first + "," + second + ") AND status='APPROVED'"));
                    assertEquals(1, id(connection,
                            "SELECT COUNT(*) FROM reservation WHERE id IN ("
                                    + first + "," + second + ") AND status='PENDING'"));
                }
            } finally {
                try (var statement = admin.createStatement()) {
                    statement.execute("DROP DATABASE IF EXISTS " + database);
                }
            }
        }
    }

    private static boolean attempt(CheckoutService service, long reservationId,
                                   CountDownLatch gate) throws Exception {
        gate.await();
        try {
            service.approve(reservationId, null);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static long insert(CheckoutService.ConnectionProvider connections, long studentId,
                               long equipmentId, LocalDateTime start, LocalDateTime end,
                               String status) throws Exception {
        try (var connection = connections.open();
             var insert = connection.prepareStatement("""
                     INSERT INTO reservation
                         (student_id, equipment_id, start_at, end_at, purpose, status)
                     VALUES (?, ?, ?, ?, ?, ?)
                     """, Statement.RETURN_GENERATED_KEYS)) {
            insert.setLong(1, studentId);
            insert.setLong(2, equipmentId);
            insert.setTimestamp(3, Timestamp.valueOf(start));
            insert.setTimestamp(4, Timestamp.valueOf(end));
            insert.setString(5, "3号模块集成测试");
            insert.setString(6, status);
            insert.executeUpdate();
            try (var keys = insert.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new IllegalStateException("数据库未返回预约编号。");
                }
                return keys.getLong(1);
            }
        }
    }

    private static void assertStatus(CheckoutService.ConnectionProvider connections,
                                     long reservationId, String expected) throws Exception {
        try (var connection = connections.open()) {
            assertEquals(expected, text(connection,
                    "SELECT status FROM reservation WHERE id=" + reservationId));
        }
    }

    private static long id(Connection connection, String sql) throws Exception {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery(sql)) {
            if (!rows.next()) {
                throw new IllegalStateException("查询没有返回行：" + sql);
            }
            return rows.getLong(1);
        }
    }

    private static String text(Connection connection, String sql) throws Exception {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery(sql)) {
            if (!rows.next()) {
                throw new IllegalStateException("查询没有返回行：" + sql);
            }
            return rows.getString(1);
        }
    }

    private static Timestamp timestamp(Connection connection, String sql) throws Exception {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery(sql)) {
            if (!rows.next()) {
                throw new IllegalStateException("查询没有返回行：" + sql);
            }
            return rows.getTimestamp(1);
        }
    }
}
