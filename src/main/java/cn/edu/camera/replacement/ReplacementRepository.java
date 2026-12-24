package cn.edu.camera.replacement;

import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** SQL access for the replacement workflow. Transaction boundaries belong to the service. */
public class ReplacementRepository {
    public record UserAccess(long id, String role) {
    }

    public Optional<EquipmentItem> findReportableEquipment(Connection connection, long equipmentId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id, asset_code, name, model_code, status
                FROM equipment
                WHERE id=? AND status <> 'RETIRED'
                """)) {
            query.setLong(1, equipmentId);
            try (var rows = query.executeQuery()) {
                return rows.next() ? Optional.of(readEquipment(rows)) : Optional.empty();
            }
        }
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

    /** Caller already holds the equipment lock. Persist fault and affected states atomically. */
    public int reportFaultLocked(Connection c, long equipmentId, long operatorId, String reason) throws SQLException {
        markMaintenance(c,equipmentId);
        lockApprovedReservations(c,equipmentId);
        int newlyWaiting = flagApprovedReservations(c,equipmentId);
        long faultId;
        try(var q=c.prepareStatement("INSERT INTO fault_report(equipment_id,operator_id,reason) VALUES (?,?,?)",
                Statement.RETURN_GENERATED_KEYS)) {
            q.setLong(1,equipmentId);q.setLong(2,operatorId);q.setString(3,reason);q.executeUpdate();
            try (var keys = q.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("无法读取正式故障记录编号。");
                faultId = keys.getLong(1);
            }
        }
        StudentFaultRepository.linkPending(c, equipmentId, faultId, operatorId);
        return newlyWaiting;
    }

    public String history(Connection c) throws SQLException {
        var text=new StringBuilder();
        try(var q=c.prepareStatement("""
            SELECT f.created_at,e.asset_code,f.reason FROM fault_report f
            JOIN equipment e ON e.id=f.equipment_id ORDER BY f.id DESC LIMIT 10
            """);var r=q.executeQuery()) {
            while(r.next()) text.append(r.getString(1)).append(" · ").append(r.getString(2))
                .append(" · ").append(r.getString(3)).append("\n");
        }
        text.append("\n最近换机记录\n");
        try(var q=c.prepareStatement("""
            SELECT h.reservation_id,o.asset_code,n.asset_code,u.display_name,h.created_at
            FROM replacement_history h JOIN equipment o ON o.id=h.old_equipment_id
            JOIN equipment n ON n.id=h.new_equipment_id JOIN app_user u ON u.id=h.operator_id
            ORDER BY h.id DESC LIMIT 10
            """);var r=q.executeQuery()) {
            while(r.next()) text.append("预约 #").append(r.getLong(1)).append(" · ")
                .append(r.getString(2)).append(" → ").append(r.getString(3)).append(" · ")
                .append(r.getString(4)).append(" · ").append(r.getString(5)).append("\n");
        }
        return text.toString();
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
                WHERE r.equipment_id=?
                      AND ((r.status IN ('PENDING','APPROVED','REPLACEMENT_REQUIRED')
                            AND r.end_at > CURRENT_TIMESTAMP)
                           OR r.status='CHECKED_OUT')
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

    /** Delegate to member 2 shared conflict rule on the same transaction. */
    public boolean hasConflict(Connection connection, long equipmentId, TimeWindow requested,
                               Long excludedReservationId) throws SQLException {
        return new cn.edu.camera.booking.BookingRepository()
                .hasConflict(connection, equipmentId, requested, excludedReservationId);
    }

    public Optional<UserAccess> findUserAccess(Connection connection, String username)
            throws SQLException {
        try (var query = connection.prepareStatement(
                "SELECT id, role FROM app_user WHERE username=?")) {
            query.setString(1, username);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                return Optional.of(new UserAccess(rows.getLong("id"), rows.getString("role")));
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
