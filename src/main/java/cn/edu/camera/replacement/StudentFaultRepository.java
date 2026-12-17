package cn.edu.camera.replacement;

import cn.edu.camera.model.EquipmentStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

final class StudentFaultRepository {
    private StudentFaultRepository() {}

    static boolean queueMissing(SQLException error) {
        return error.getErrorCode() == 1146 && "42S02".equals(error.getSQLState());
    }

    /** The caller holds the reservation lock, so two submissions cannot both pass this check. */
    static boolean submit(Connection connection, AffectedReservation reservation, String reason) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id FROM student_fault_report
                WHERE reservation_id=? AND handled_at IS NULL FOR UPDATE
                """)) {
            query.setLong(1, reservation.id());
            try (var result = query.executeQuery()) {
                if (result.next()) return false;
            }
        }
        try (var insert = connection.prepareStatement("""
                INSERT INTO student_fault_report (reservation_id,equipment_id,reporter_id,reason)
                VALUES (?,?,?,?)
                """)) {
            insert.setLong(1, reservation.id());
            insert.setLong(2, reservation.oldEquipmentId());
            insert.setLong(3, reservation.studentId());
            insert.setString(4, reason);
            insert.executeUpdate();
            return true;
        }
    }

    static long pendingEquipmentCount(Connection connection) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT COUNT(DISTINCT equipment_id) FROM student_fault_report WHERE handled_at IS NULL
                """); var result = query.executeQuery()) {
            result.next();
            return result.getLong(1);
        }
    }

    static List<StudentFaultReport> pending(Connection connection) throws SQLException {
        var reports = new ArrayList<StudentFaultReport>();
        try (var query = connection.prepareStatement("""
                SELECT f.id, f.reservation_id, f.reason, f.created_at, u.display_name,
                       e.id AS equipment_id, e.asset_code, e.name, e.model_code, e.status
                FROM student_fault_report f
                JOIN equipment e ON e.id=f.equipment_id
                JOIN app_user u ON u.id=f.reporter_id
                WHERE f.handled_at IS NULL
                ORDER BY f.created_at, f.id
                """); var result = query.executeQuery()) {
            while (result.next()) {
                var equipment = new EquipmentItem(result.getLong("equipment_id"), result.getString("asset_code"),
                        result.getString("name"), result.getString("model_code"),
                        EquipmentStatus.valueOf(result.getString("status")));
                reports.add(new StudentFaultReport(result.getLong("id"), result.getLong("reservation_id"),
                        equipment, result.getString("display_name"), result.getString("reason"),
                        result.getTimestamp("created_at").toLocalDateTime()));
            }
        }
        return reports;
    }

    static void requirePending(Connection connection, long reportId, long equipmentId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id FROM student_fault_report
                WHERE id=? AND equipment_id=? AND handled_at IS NULL FOR UPDATE
                """)) {
            query.setLong(1, reportId);
            query.setLong(2, equipmentId);
            try (var result = query.executeQuery()) {
                if (!result.next()) throw new IllegalArgumentException("这条报障已处理，请刷新待确认列表。");
            }
        }
    }

    static void linkPending(Connection connection, long equipmentId, long faultId, long operatorId) throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE student_fault_report
                SET fault_report_id=?, handled_by=?, handled_at=CURRENT_TIMESTAMP
                WHERE equipment_id=? AND handled_at IS NULL
                """)) {
            update.setLong(1, faultId);
            update.setLong(2, operatorId);
            update.setLong(3, equipmentId);
            update.executeUpdate();
        } catch (SQLException error) {
            // Keep the original administrator workflow available on databases awaiting the upgrade.
            if (!queueMissing(error)) throw error;
        }
    }

    static void archive(Connection connection, long reportId, long operatorId) throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE student_fault_report SET handled_by=?, handled_at=CURRENT_TIMESTAMP
                WHERE id=? AND handled_at IS NULL
                """)) {
            update.setLong(1, operatorId);
            update.setLong(2, reportId);
            if (update.executeUpdate() != 1) throw new IllegalArgumentException("这条报障已处理，请刷新。");
        }
    }
}
