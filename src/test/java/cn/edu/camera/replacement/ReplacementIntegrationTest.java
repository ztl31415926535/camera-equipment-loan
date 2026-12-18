package cn.edu.camera.replacement;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

class ReplacementIntegrationTest {
    @Test
    @EnabledIfSystemProperty(named = "mysqlIntegration", matches = "true")
    void faultAndReplacementAreCommittedTogether() throws Exception {
        var credentials = new Properties();
        try (var reader = Files.newBufferedReader(Path.of(System.getProperty("mysqlAdminConfig")))) {
            credentials.load(reader);
        }
        String database = "camera_replacement_test_"
                + UUID.randomUUID().toString().replace("-", "");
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
                            try (var statement = admin.createStatement()) {
                                statement.execute(command);
                            }
                        }
                    }
                }
                ReplacementService.ConnectionProvider connections =
                        () -> DriverManager.getConnection(server + database + options, user, password);
                long oldId;
                long newId;
                long reservationId;
                long pendingId;
                long alreadyWaitingId;
                long expiredId;
                try (var connection = connections.open()) {
                    oldId = id(connection, "SELECT id FROM equipment WHERE asset_code='CAM-01'");
                    newId = id(connection, "SELECT id FROM equipment WHERE asset_code='CAM-02'");
                    long studentId = id(connection, "SELECT id FROM app_user WHERE username='student_demo'");
                    LocalDateTime start = LocalDateTime.now().plusDays(2).withHour(10)
                            .withMinute(0).withSecond(0).withNano(0);
                    reservationId = reservation(connection, studentId, oldId, start, "APPROVED");
                    pendingId = reservation(connection, studentId, oldId, start.plusDays(1), "PENDING");
                    alreadyWaitingId = reservation(connection, studentId, oldId, start.plusDays(2), "REPLACEMENT_REQUIRED");
                    expiredId = reservation(connection, studentId, oldId, start.minusDays(4), "APPROVED");
                }

                var service = new ReplacementService("admin_demo", connections,
                        new ReplacementRepository());
                var preview = service.load(oldId);
                assertEquals(java.util.List.of(reservationId, pendingId, alreadyWaitingId),
                        preview.affected().stream().map(AffectedReservation::id).toList());
                var receipt = service.reportFault(oldId, "镜头无法对焦");
                assertEquals(1, receipt.newlyWaiting());
                assertEquals(1, receipt.pendingAffected());
                var page = service.load(oldId);
                assertEquals(java.util.List.of("REPLACEMENT_REQUIRED", "PENDING", "REPLACEMENT_REQUIRED"),
                        page.affected().stream().map(row -> row.status().name()).toList());
                assertEquals(newId, service.candidates(reservationId).getFirst().id());
                new ReplacementService("student_demo", connections, new ReplacementRepository()).replace(reservationId, oldId, newId, "学生确认换机");

                try (var connection = connections.open()) {
                    assertEquals("MAINTENANCE", text(connection,
                            "SELECT status FROM equipment WHERE id=" + oldId));
                    assertEquals("APPROVED", text(connection,
                            "SELECT status FROM reservation WHERE id=" + reservationId));
                    assertEquals("APPROVED", text(connection,
                            "SELECT status FROM reservation WHERE id=" + expiredId));
                    assertEquals(newId, id(connection,
                            "SELECT equipment_id FROM reservation WHERE id=" + reservationId));
                    assertEquals(1, id(connection,
                            "SELECT COUNT(*) FROM replacement_history WHERE reservation_id="
                                    + reservationId));
                }
            } finally {
                try (var statement = admin.createStatement()) {
                    statement.execute("DROP DATABASE IF EXISTS " + database);
                }
            }
        }
    }

    private static long reservation(java.sql.Connection connection, long studentId, long equipmentId,
                                    LocalDateTime start, String status) throws Exception {
        try (var insert = connection.prepareStatement("""
                INSERT INTO reservation (student_id,equipment_id,start_at,end_at,purpose,status)
                VALUES (?,?,?,?,?,?)
                """, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            insert.setLong(1, studentId);
            insert.setLong(2, equipmentId);
            insert.setTimestamp(3, java.sql.Timestamp.valueOf(start));
            insert.setTimestamp(4, java.sql.Timestamp.valueOf(start.plusHours(2)));
            insert.setString(5, "换机集成测试");
            insert.setString(6, status);
            insert.executeUpdate();
            try (var keys = insert.getGeneratedKeys()) {
                assertTrue(keys.next());
                return keys.getLong(1);
            }
        }
    }

    private static long id(java.sql.Connection connection, String sql) throws Exception {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
            assertTrue(rows.next());
            return rows.getLong(1);
        }
    }

    private static String text(java.sql.Connection connection, String sql) throws Exception {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
            assertTrue(rows.next());
            return rows.getString(1);
        }
    }
}
