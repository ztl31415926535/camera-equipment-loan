package cn.edu.camera.replacement;

import cn.edu.camera.TestDatabase;
import cn.edu.camera.checkout.CheckoutRepository;
import cn.edu.camera.checkout.CheckoutService;
import cn.edu.camera.model.EquipmentStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

/** Runs only against a fresh random database created by {@link TestDatabase}. */
@EnabledIfSystemProperty(named = "mysqlIntegration", matches = "true")
class ReplacementCheckedOutIntegrationTest {
    @Test
    void checkedOutFaultCountsStayHonestAndTheRowsCanStillBeReturned() throws Exception {
        try (var database = new TestDatabase()) {
            Fixture fixture;
            try (var connection = database.open()) {
                fixture = seed(connection);
            }
            var admin = new ReplacementService("admin_demo", () -> database.open(),
                    new ReplacementRepository());

            var preview = admin.load(fixture.oldId());
            assertEquals(List.of(fixture.overdueId(), fixture.checkedOutId(), fixture.approvedId(),
                    fixture.pendingId(), fixture.waitingId()), ids(preview.affected()));
            assertEquals(List.of("CHECKED_OUT", "CHECKED_OUT", "APPROVED", "PENDING",
                    "REPLACEMENT_REQUIRED"), preview.affected().stream()
                    .map(row -> row.status().name()).toList());
            ReplacementImpact before = ReplacementImpact.of(preview.affected(), LocalDateTime.now());
            assertEquals(new ReplacementImpact(1, 1, 1, 2, 1), before);
            assertEquals("受影响 5 条 · 待换机 1 条 · 已批准 1 条 · 待审批 1 条 "
                    + "· 已领用需先归还 2 条（其中逾期 1 条）", before.summary());

            var receipt = admin.reportFault(fixture.oldId(), "  镜头故障  ");
            assertEquals(1, receipt.newlyWaiting());
            assertEquals(1, receipt.pendingAffected());
            assertEquals(2, receipt.checkedOutAffected());
            assertEquals(1, receipt.overdueAffected());
            assertEquals("已领用需先归还 2 条（其中逾期 1 条）", receipt.checkedOutLine());

            var after = admin.load(fixture.oldId());
            assertEquals(EquipmentStatus.MAINTENANCE, after.equipment().status());
            assertEquals(List.of(fixture.overdueId(), fixture.checkedOutId(), fixture.approvedId(),
                    fixture.pendingId(), fixture.waitingId()), ids(after.affected()));
            ReplacementImpact afterImpact = ReplacementImpact.of(after.affected(), LocalDateTime.now());
            assertEquals(new ReplacementImpact(2, 0, 1, 2, 1), afterImpact);
            assertEquals("受影响 5 条 · 待换机 2 条 · 待审批 1 条 "
                    + "· 已领用需先归还 2 条（其中逾期 1 条）", afterImpact.summary());
            assertFalse(afterImpact.summary().contains("已批准"));
            assertFalse(afterImpact.summary().contains("未批准"));

            try (var connection = database.open()) {
                assertMixedStatesAfterFault(connection, fixture);
                assertEquals(1, count(connection,
                        "SELECT COUNT(*) FROM fault_report WHERE equipment_id=" + fixture.oldId()));
                assertEquals("镜头故障", text(connection,
                        "SELECT reason FROM fault_report WHERE equipment_id=" + fixture.oldId()));
                assertEquals("admin_demo", text(connection,
                        "SELECT u.username FROM fault_report f JOIN app_user u ON u.id=f.operator_id "
                                + "WHERE f.equipment_id=" + fixture.oldId()));
            }

            var duplicate = assertThrows(IllegalArgumentException.class,
                    () -> admin.reportFault(fixture.oldId(), "再次登记"));
            assertTrue(duplicate.getMessage().contains("已在维修中"));
            try (var connection = database.open()) {
                assertEquals(1, count(connection,
                        "SELECT COUNT(*) FROM fault_report WHERE equipment_id=" + fixture.oldId()));
                assertMixedStatesAfterFault(connection, fixture);
            }

            // Returning the overdue checked-out row must not be blocked by MAINTENANCE.
            var checkout = new CheckoutService("admin_demo", () -> database.open(),
                    new CheckoutRepository());
            checkout.returnEquipment(fixture.overdueId(), "逾期故障器材归还验收");
            try (var connection = database.open()) {
                assertEquals("RETURNED", statusOf(connection, fixture.overdueId()));
                assertEquals("逾期故障器材归还验收", text(connection,
                        "SELECT return_note FROM reservation WHERE id=" + fixture.overdueId()));
                assertEquals("MAINTENANCE", text(connection,
                        "SELECT status FROM equipment WHERE id=" + fixture.oldId()));
            }
            checkout.returnEquipment(fixture.checkedOutId(), "故障器材归还验收");
            try (var connection = database.open()) {
                assertEquals("RETURNED", statusOf(connection, fixture.checkedOutId()));
                assertNotNull(text(connection,
                        "SELECT returned_at FROM reservation WHERE id=" + fixture.checkedOutId()));
                assertEquals("MAINTENANCE", text(connection,
                        "SELECT status FROM equipment WHERE id=" + fixture.oldId()));
            }

            var remaining = admin.load(fixture.oldId());
            assertEquals(List.of(fixture.approvedId(), fixture.pendingId(), fixture.waitingId()),
                    ids(remaining.affected()));
            ReplacementImpact remainingImpact = ReplacementImpact.of(
                    remaining.affected(), LocalDateTime.now());
            assertEquals(new ReplacementImpact(2, 0, 1, 0, 0), remainingImpact);
            assertEquals("受影响 3 条 · 待换机 2 条 · 待审批 1 条", remainingImpact.summary());
            assertTrue(remaining.affected().stream()
                    .noneMatch(row -> row.status() == cn.edu.camera.model.ReservationStatus.CHECKED_OUT));
        }
    }

    @Test
    void confirmingAStudentFaultStillCountsCheckedOutRowsAndClearsTheInbox() throws Exception {
        try (var database = new TestDatabase()) {
            Fixture fixture;
            try (var connection = database.open()) {
                fixture = seed(connection);
            }
            var admin = new ReplacementService("admin_demo", () -> database.open(),
                    new ReplacementRepository());
            var student = new ReplacementService("student_demo", () -> database.open(),
                    new ReplacementRepository());

            assertTrue(student.submitStudentFault(fixture.overdueId(), "取景屏开裂，逾期未还"));
            assertTrue(student.submitStudentFault(fixture.checkedOutId(), "取景屏开裂"));
            assertFalse(student.submitStudentFault(fixture.overdueId(), "重复报障"));
            assertEquals(1, admin.pendingFaultEquipmentCount());
            var reports = admin.pendingStudentFaultReports();
            assertEquals(2, reports.size());
            var chosen = reports.stream()
                    .filter(report -> report.reservationId() == fixture.overdueId())
                    .findFirst().orElseThrow();
            assertEquals("取景屏开裂，逾期未还", chosen.reason());

            var receipt = admin.confirmStudentFault(chosen.id(), fixture.oldId(),
                    "  取景屏开裂，逾期未还  ");
            assertEquals(1, receipt.newlyWaiting());
            assertEquals(1, receipt.pendingAffected());
            assertEquals(2, receipt.checkedOutAffected());
            assertEquals(1, receipt.overdueAffected());
            assertEquals("已领用需先归还 2 条（其中逾期 1 条）", receipt.checkedOutLine());
            assertEquals(0, admin.pendingFaultEquipmentCount());
            assertTrue(admin.pendingStudentFaultReports().isEmpty());

            try (var connection = database.open()) {
                assertMixedStatesAfterFault(connection, fixture);
                assertEquals(1, count(connection,
                        "SELECT COUNT(*) FROM fault_report WHERE equipment_id=" + fixture.oldId()));
                assertEquals(2, count(connection,
                        "SELECT COUNT(*) FROM student_fault_report WHERE handled_at IS NOT NULL "
                                + "AND fault_report_id IS NOT NULL AND equipment_id=" + fixture.oldId()));
                assertEquals(0, count(connection,
                        "SELECT COUNT(*) FROM student_fault_report WHERE handled_at IS NULL"));
                assertEquals("取景屏开裂，逾期未还", text(connection,
                        "SELECT reason FROM fault_report WHERE equipment_id=" + fixture.oldId()));
            }

            var duplicate = assertThrows(IllegalArgumentException.class,
                    () -> admin.confirmStudentFault(chosen.id(), fixture.oldId(), "重复确认"));
            assertTrue(duplicate.getMessage().contains("已处理"));
            try (var connection = database.open()) {
                assertEquals(1, count(connection,
                        "SELECT COUNT(*) FROM fault_report WHERE equipment_id=" + fixture.oldId()));
                assertMixedStatesAfterFault(connection, fixture);
            }
        }
    }

    private record Fixture(long oldId, long studentId, long approvedId, long pendingId,
                           long waitingId, long checkedOutId, long overdueId, long expiredId) {}

    private static Fixture seed(Connection connection) throws SQLException {
        long oldId = longValue(connection,
                "SELECT id FROM equipment WHERE asset_code='CAM-01'");
        long studentId = longValue(connection,
                "SELECT id FROM app_user WHERE username='student_demo'");
        long approvedId = reservation(connection, studentId, oldId, "APPROVED",
                "DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 1 DAY)",
                "DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 2 DAY)");
        long pendingId = reservation(connection, studentId, oldId, "PENDING",
                "DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 3 DAY)",
                "DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 4 DAY)");
        long waitingId = reservation(connection, studentId, oldId, "REPLACEMENT_REQUIRED",
                "DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 5 DAY)",
                "DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 6 DAY)");
        long checkedOutId = reservation(connection, studentId, oldId, "CHECKED_OUT",
                "DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 2 HOUR)",
                "DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 2 HOUR)");
        long overdueId = reservation(connection, studentId, oldId, "CHECKED_OUT",
                "DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 2 DAY)",
                "DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 1 DAY)");
        long expiredId = reservation(connection, studentId, oldId, "APPROVED",
                "DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 3 DAY)",
                "DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 2 DAY)");
        return new Fixture(oldId, studentId, approvedId, pendingId, waitingId,
                checkedOutId, overdueId, expiredId);
    }

    private static long reservation(Connection connection, long studentId, long equipmentId,
                                    String status, String startExpression, String endExpression)
            throws SQLException {
        String sql = "INSERT INTO reservation (student_id,equipment_id,start_at,end_at,purpose,status) "
                + "VALUES (?,?, " + startExpression + ", " + endExpression + ", ?, ?)";
        try (PreparedStatement insert = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            insert.setLong(1, studentId);
            insert.setLong(2, equipmentId);
            insert.setString(3, "换机故障体验测试");
            insert.setString(4, status);
            insert.executeUpdate();
            try (var keys = insert.getGeneratedKeys()) {
                assertTrue(keys.next());
                return keys.getLong(1);
            }
        }
    }

    private static void assertMixedStatesAfterFault(Connection connection, Fixture fixture)
            throws SQLException {
        assertEquals("REPLACEMENT_REQUIRED", statusOf(connection, fixture.approvedId()));
        assertEquals("PENDING", statusOf(connection, fixture.pendingId()));
        assertEquals("REPLACEMENT_REQUIRED", statusOf(connection, fixture.waitingId()));
        assertEquals("CHECKED_OUT", statusOf(connection, fixture.checkedOutId()));
        assertEquals("CHECKED_OUT", statusOf(connection, fixture.overdueId()));
        assertEquals("APPROVED", statusOf(connection, fixture.expiredId()));
        assertEquals("MAINTENANCE", text(connection,
                "SELECT status FROM equipment WHERE id=" + fixture.oldId()));
    }

    private static List<Long> ids(List<AffectedReservation> affected) {
        return affected.stream().map(AffectedReservation::id).toList();
    }

    private static String statusOf(Connection connection, long reservationId) throws SQLException {
        return text(connection, "SELECT status FROM reservation WHERE id=" + reservationId);
    }

    private static long count(Connection connection, String sql) throws SQLException {
        return longValue(connection, sql);
    }

    private static long longValue(Connection connection, String sql) throws SQLException {
        try (var query = connection.createStatement(); var rows = query.executeQuery(sql)) {
            assertTrue(rows.next());
            return rows.getLong(1);
        }
    }

    private static String text(Connection connection, String sql) throws SQLException {
        try (var query = connection.createStatement(); var rows = query.executeQuery(sql)) {
            assertTrue(rows.next());
            return rows.getString(1);
        }
    }
}
