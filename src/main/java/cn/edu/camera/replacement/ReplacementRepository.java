package cn.edu.camera.replacement;

import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/** SQL access for the replacement workflow. Transaction boundaries belong to the service. */
public class ReplacementRepository {
    public List<EquipmentItem> equipment(Connection connection) throws SQLException {
        var result = new ArrayList<EquipmentItem>();
        try (var query = connection.prepareStatement("""
                SELECT id, asset_code, name, model_code, status
                FROM equipment
                WHERE status <> 'RETIRED'
                ORDER BY CASE status WHEN 'MAINTENANCE' THEN 0 ELSE 1 END, asset_code
                """); var rows = query.executeQuery()) {
            while (rows.next()) {
                result.add(readEquipment(rows));
            }
        }
        return result;
    }

    public EquipmentItem lockEquipment(Connection connection, long equipmentId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id, asset_code, name, model_code, status
                FROM equipment WHERE id=? FOR UPDATE
                """)) {
            query.setLong(1, equipmentId);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalArgumentException("器材不存在，请刷新后重试。");
                }
                return readEquipment(rows);
            }
        }
    }

    public void markMaintenance(Connection connection, long equipmentId) throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE equipment SET status='MAINTENANCE'
                WHERE id=? AND status IN ('AVAILABLE','MAINTENANCE')
                """)) {
            update.setLong(1, equipmentId);
            if (update.executeUpdate() != 1) {
                throw new IllegalArgumentException("器材状态已变化，请刷新后重试。");
            }
        }
    }

    public void lockApprovedReservations(Connection connection, long equipmentId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id FROM reservation
                WHERE equipment_id=? AND status='APPROVED' AND end_at > CURRENT_TIMESTAMP
                ORDER BY id FOR UPDATE
                """)) {
            query.setLong(1, equipmentId);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    rows.getLong(1);
                }
            }
        }
    }

    public int flagApprovedReservations(Connection connection, long equipmentId) throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE reservation SET status='REPLACEMENT_REQUIRED'
                WHERE equipment_id=? AND status='APPROVED' AND end_at > CURRENT_TIMESTAMP
                """)) {
            update.setLong(1, equipmentId);
            return update.executeUpdate();
        }
    }

    public List<AffectedReservation> affected(Connection connection, long equipmentId)
            throws SQLException {
        var result = new ArrayList<AffectedReservation>();
        try (var query = connection.prepareStatement("""
                SELECT r.id, r.student_id, u.display_name, r.equipment_id,
                       e.asset_code, e.name, e.model_code,
                       r.start_at, r.end_at, r.purpose, r.status
                FROM reservation r
                JOIN app_user u ON u.id=r.student_id
                JOIN equipment e ON e.id=r.equipment_id
                WHERE r.equipment_id=? AND r.status='REPLACEMENT_REQUIRED'
                ORDER BY r.start_at, r.id
                """)) {
            query.setLong(1, equipmentId);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    result.add(readReservation(rows));
                }
            }
        }
        return result;
    }

    public AffectedReservation lockReservation(Connection connection, long reservationId)
            throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT r.id, r.student_id, u.display_name, r.equipment_id,
                       e.asset_code, e.name, e.model_code,
                       r.start_at, r.end_at, r.purpose, r.status
                FROM reservation r
                JOIN app_user u ON u.id=r.student_id
                JOIN equipment e ON e.id=r.equipment_id
                WHERE r.id=? FOR UPDATE
                """)) {
            query.setLong(1, reservationId);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalArgumentException("预约不存在，请刷新后重试。");
                }
                return readReservation(rows);
            }
        }
    }

    public AffectedReservation reservation(Connection connection, long reservationId)
            throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT r.id, r.student_id, u.display_name, r.equipment_id,
                       e.asset_code, e.name, e.model_code,
                       r.start_at, r.end_at, r.purpose, r.status
                FROM reservation r
                JOIN app_user u ON u.id=r.student_id
                JOIN equipment e ON e.id=r.equipment_id
                WHERE r.id=?
                """)) {
            query.setLong(1, reservationId);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalArgumentException("预约不存在，请刷新后重试。");
                }
                return readReservation(rows);
            }
        }
    }

    public List<EquipmentItem> candidates(Connection connection, AffectedReservation reservation)
            throws SQLException {
        var result = new ArrayList<EquipmentItem>();
        try (var query = connection.prepareStatement("""
                SELECT e.id, e.asset_code, e.name, e.model_code, e.status
                FROM equipment e
                WHERE e.id <> ? AND e.model_code=? AND e.status='AVAILABLE'
                  AND NOT EXISTS (
                    SELECT 1 FROM reservation conflict
                    WHERE conflict.equipment_id=e.id AND conflict.id <> ?
                      AND ((conflict.status IN ('APPROVED','CHECKED_OUT')
                            AND conflict.start_at < ? AND conflict.end_at > ?)
                           OR (conflict.status='CHECKED_OUT'
                               AND conflict.end_at <= CURRENT_TIMESTAMP))
                  )
                ORDER BY e.asset_code
                """)) {
            query.setLong(1, reservation.oldEquipmentId());
            query.setString(2, reservation.oldModelCode());
            query.setLong(3, reservation.id());
            query.setTimestamp(4, Timestamp.valueOf(reservation.end()));
            query.setTimestamp(5, Timestamp.valueOf(reservation.start()));
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    result.add(readEquipment(rows));
                }
            }
        }
        return result;
    }

    /**
     * TODO(team-integration): after feat/student-booking is merged, delegate to
     * BookingRepository.hasConflict on the same Connection instead of maintaining
     * the identical query in two modules.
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

    public long operatorId(Connection connection, String username) throws SQLException {
        try (var query = connection.prepareStatement(
                "SELECT id FROM app_user WHERE username=? AND role='ADMIN'")) {
            query.setString(1, username);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalArgumentException("管理员身份不存在，请导入演示数据或检查当前账号。");
                }
                return rows.getLong(1);
            }
        }
    }

    public void complete(Connection connection, AffectedReservation reservation,
                         long newEquipmentId, long operatorId, String reason) throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE reservation SET equipment_id=?, status='APPROVED'
                WHERE id=? AND equipment_id=? AND status='REPLACEMENT_REQUIRED'
                """)) {
            update.setLong(1, newEquipmentId);
            update.setLong(2, reservation.id());
            update.setLong(3, reservation.oldEquipmentId());
            if (update.executeUpdate() != 1) {
                throw new IllegalArgumentException("预约已被其他人处理，请刷新后重试。");
            }
        }
        try (var insert = connection.prepareStatement("""
                INSERT INTO replacement_history
                    (reservation_id, old_equipment_id, new_equipment_id, operator_id, reason)
                VALUES (?, ?, ?, ?, ?)
                """)) {
            insert.setLong(1, reservation.id());
            insert.setLong(2, reservation.oldEquipmentId());
            insert.setLong(3, newEquipmentId);
            insert.setLong(4, operatorId);
            insert.setString(5, reason);
            insert.executeUpdate();
        }
    }

    private static EquipmentItem readEquipment(java.sql.ResultSet rows) throws SQLException {
        return new EquipmentItem(rows.getLong("id"), rows.getString("asset_code"),
                rows.getString("name"), rows.getString("model_code"),
                EquipmentStatus.valueOf(rows.getString("status")));
    }

    private static AffectedReservation readReservation(java.sql.ResultSet rows) throws SQLException {
        return new AffectedReservation(rows.getLong(1), rows.getLong(2), rows.getString(3),
                rows.getLong(4), rows.getString(5), rows.getString(6), rows.getString(7),
                rows.getTimestamp(8).toLocalDateTime(), rows.getTimestamp(9).toLocalDateTime(),
                rows.getString(10), ReservationStatus.valueOf(rows.getString(11)));
    }
}
