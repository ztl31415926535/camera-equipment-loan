package cn.edu.camera.booking;

import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.model.ReservationStatus;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class BookingRepository {
    private static final String MAINTENANCE_IMPACT = """
            r.status IN ('PENDING','REPLACEMENT_REQUIRED')
            AND e.status='MAINTENANCE' AND r.end_at > CURRENT_TIMESTAMP
            """;

    public long studentId(Connection connection, String username) throws SQLException {
        try (var query = connection.prepareStatement(
                "SELECT id FROM app_user WHERE username=? AND role='STUDENT'")) {
            query.setString(1, username);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalArgumentException("当前账号不是有效的学生账号，请重新登录。");
                }
                return rows.getLong(1);
            }
        }
    }

    public List<EquipmentOption> availableEquipment(Connection connection) throws SQLException {
        var result = new ArrayList<EquipmentOption>();
        try (var query = connection.prepareStatement(
                "SELECT id, asset_code, name, model_code, category, notes, brand FROM equipment WHERE status='AVAILABLE' ORDER BY asset_code");
             var rows = query.executeQuery()) {
            while (rows.next()) {
                result.add(new EquipmentOption(rows.getLong(1), rows.getString(2),
                        rows.getString(3), rows.getString(4), rows.getString(5), rows.getString(6), rows.getString(7)));
            }
        }
        return result;
    }

    public BookingService.MaintenanceImpact maintenanceImpact(Connection connection, long studentId)
            throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT COUNT(CASE WHEN r.status='PENDING' THEN 1 END),
                       COUNT(CASE WHEN r.status='REPLACEMENT_REQUIRED' THEN 1 END)
                FROM reservation r JOIN equipment e ON e.id=r.equipment_id
                WHERE r.student_id=? AND %s
                """.formatted(MAINTENANCE_IMPACT))) {
            query.setLong(1, studentId);
            try (var rows = query.executeQuery()) {
                rows.next();
                return new BookingService.MaintenanceImpact(rows.getLong(1), rows.getLong(2));
            }
        }
    }

    public List<BookingRecord> myBookings(Connection connection, long studentId) throws SQLException {
        try {
            return queryMyBookings(connection, studentId, """
                    EXISTS (SELECT 1 FROM student_fault_report f WHERE f.reservation_id=r.id AND f.reporter_id=r.student_id)
                    """, """
                    EXISTS (SELECT 1 FROM student_fault_report f WHERE f.reservation_id=r.id AND f.reporter_id=r.student_id AND f.handled_at IS NULL)
                    """);
        } catch (SQLException error) {
            // Older databases can still show bookings before the student fault table is installed.
            if (error.getErrorCode() != 1146 || !"42S02".equals(error.getSQLState())) throw error;
            return queryMyBookings(connection, studentId, "FALSE", "FALSE");
        }
    }

    private List<BookingRecord> queryMyBookings(Connection connection, long studentId, String faultReported,
                                                 String faultPending) throws SQLException {
        var result = new ArrayList<BookingRecord>();
        try (var query = connection.prepareStatement("""
                SELECT r.id, e.asset_code, e.name, r.start_at, r.end_at, r.purpose,
                       r.status, r.review_note, r.return_note, (%s) AS maintenance_affected,
                       (%s) AS fault_reported, (%s) AS fault_pending
                FROM reservation r JOIN equipment e ON e.id=r.equipment_id
                WHERE r.student_id=? ORDER BY r.created_at DESC, r.id DESC
                """.formatted(MAINTENANCE_IMPACT, faultReported, faultPending))) {
            query.setLong(1, studentId);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    result.add(new BookingRecord(rows.getLong(1), rows.getString(2), rows.getString(3),
                            rows.getTimestamp(4).toLocalDateTime(), rows.getTimestamp(5).toLocalDateTime(),
                            rows.getString(6), ReservationStatus.valueOf(rows.getString(7)), rows.getString(8),
                            rows.getString(9), rows.getBoolean("maintenance_affected"), rows.getBoolean("fault_reported"),
                            rows.getBoolean("fault_pending")));
                }
            }
        }
        return result;
    }

    public void lockAvailableEquipment(Connection connection, long equipmentId) throws SQLException {
        try (var query = connection.prepareStatement("SELECT status FROM equipment WHERE id=? FOR UPDATE")) {
            query.setLong(1, equipmentId);
            try (var rows = query.executeQuery()) {
                if (!rows.next() || !rows.getString(1).equals("AVAILABLE")) {
                    throw new IllegalArgumentException("这件器材目前暂停借用，请刷新器材列表。");
                }
            }
        }
    }

    /**
     * Shared by booking preview, approval and replacement.
     * For approval/replacement, caller must start a transaction and lock equipment
     * before invoking this method on the SAME connection, then write and commit.
     */
    public boolean hasConflict(Connection connection, long equipmentId, TimeWindow requested,
                               Long excludedReservationId) throws SQLException {
        String sql = """
                SELECT id FROM reservation
                WHERE equipment_id=?
                AND ((status IN ('APPROVED','CHECKED_OUT') AND start_at < ? AND end_at > ?)
                     OR (status='CHECKED_OUT' AND end_at <= CURRENT_TIMESTAMP))
                """;
        if (excludedReservationId != null) {
            sql += " AND id <> ?";
        }
        sql += " LIMIT 1 FOR UPDATE";
        try (var query = connection.prepareStatement(sql)) {
            query.setLong(1, equipmentId);
            query.setTimestamp(2, Timestamp.valueOf(requested.end()));
            query.setTimestamp(3, Timestamp.valueOf(requested.start()));
            if (excludedReservationId != null) {
                query.setLong(4, excludedReservationId);
            }
            try (var rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    public boolean hasDuplicate(Connection connection, long studentId, long equipmentId,
                                TimeWindow requested) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id FROM reservation WHERE student_id=? AND equipment_id=?
                AND start_at=? AND end_at=?
                AND status IN ('PENDING','APPROVED','CHECKED_OUT','REPLACEMENT_REQUIRED')
                LIMIT 1 FOR UPDATE
                """)) {
            query.setLong(1, studentId);
            query.setLong(2, equipmentId);
            query.setTimestamp(3, Timestamp.valueOf(requested.start()));
            query.setTimestamp(4, Timestamp.valueOf(requested.end()));
            try (var rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    /** An overdue loan blocks new requests even when the requested time itself is free. */
    public boolean hasOverdueLoan(Connection connection, long equipmentId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id FROM reservation
                WHERE equipment_id=? AND status='CHECKED_OUT' AND end_at <= CURRENT_TIMESTAMP
                LIMIT 1 FOR UPDATE
                """)) {
            query.setLong(1, equipmentId);
            try (var rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    public long insert(Connection connection, long studentId, long equipmentId,
                       TimeWindow requested, String purpose) throws SQLException {
        try (var query = connection.prepareStatement("""
                INSERT INTO reservation (student_id, equipment_id, start_at, end_at, purpose, status)
                VALUES (?, ?, ?, ?, ?, 'PENDING')
                """, Statement.RETURN_GENERATED_KEYS)) {
            query.setLong(1, studentId);
            query.setLong(2, equipmentId);
            query.setTimestamp(3, Timestamp.valueOf(requested.start()));
            query.setTimestamp(4, Timestamp.valueOf(requested.end()));
            query.setString(5, purpose);
            query.executeUpdate();
            try (var keys = query.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("数据库未返回申请编号。");
                return keys.getLong(1);
            }
        }
    }

    public void cancel(Connection connection, long studentId, long reservationId) throws SQLException {
        try (var query = connection.prepareStatement("""
                UPDATE reservation SET status='CANCELLED'
                WHERE id=? AND student_id=?
                  AND (status IN ('PENDING','REPLACEMENT_REQUIRED')
                       OR (status='APPROVED' AND end_at <= CURRENT_TIMESTAMP))
                """)) {
            query.setLong(1, reservationId);
            query.setLong(2, studentId);
            if (query.executeUpdate() != 1) {
                throw new IllegalArgumentException("申请状态已变化或不属于当前学生，请刷新后查看。");
            }
        }
    }
}
