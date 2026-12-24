package cn.edu.camera.checkout;

import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * SQL access for approval, checkout and return. Transaction boundaries belong to
 * {@link CheckoutService}; every method here uses the caller's connection.
 */
public class CheckoutRepository {
    public record ReservationState(long id, long studentId, long equipmentId,
                                   LocalDateTime start, LocalDateTime end,
                                   ReservationStatus status) {
    }

    public record EquipmentState(long id, String assetCode, EquipmentStatus status) {
    }

    private static final String RESERVATION_COLUMNS = """
            SELECT id, student_id, equipment_id, start_at, end_at, status
            FROM reservation WHERE id=?""";

    public long adminId(Connection connection, String username) throws SQLException {
        try (var query = connection.prepareStatement(
                "SELECT id FROM app_user WHERE username=? AND role='ADMIN'")) {
            query.setString(1, username);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalArgumentException("当前账号不是管理员。");
                }
                return rows.getLong(1);
            }
        }
    }

    public List<CheckoutReservation> list(Connection connection) throws SQLException {
        var result = new ArrayList<CheckoutReservation>();
        try (var query = connection.prepareStatement("""
                SELECT r.id, r.student_id, u.display_name, u.username, r.equipment_id,
                       e.asset_code, e.name, e.model_code, e.status AS equipment_status,
                       r.start_at, r.end_at, r.purpose, r.status AS reservation_status,
                       r.reviewed_at, r.checked_out_at, r.returned_at,
                       r.review_note, r.return_note,
                       EXISTS (
                           SELECT 1 FROM reservation o
                           WHERE o.equipment_id=r.equipment_id AND o.id<>r.id
                             AND ((o.status IN ('APPROVED','CHECKED_OUT')
                                   AND o.start_at<r.end_at AND o.end_at>r.start_at)
                                  OR (o.status='CHECKED_OUT'
                                      AND o.end_at<=CURRENT_TIMESTAMP))
                       ) AS slot_conflict,
                       EXISTS (
                           SELECT 1 FROM reservation o
                           WHERE o.equipment_id=r.equipment_id AND o.id<>r.id
                             AND o.status='CHECKED_OUT'
                       ) AS other_checked_out
                FROM reservation r
                JOIN app_user u ON u.id=r.student_id
                JOIN equipment e ON e.id=r.equipment_id
                ORDER BY CASE r.status
                           WHEN 'PENDING' THEN 0
                           WHEN 'APPROVED' THEN 1
                           WHEN 'CHECKED_OUT' THEN 2
                           WHEN 'REPLACEMENT_REQUIRED' THEN 3
                           WHEN 'RETURNED' THEN 4
                           WHEN 'REJECTED' THEN 5
                           ELSE 6
                         END,
                         r.start_at, r.id
                """); var rows = query.executeQuery()) {
            while (rows.next()) {
                result.add(readReservation(rows));
            }
        }
        return result;
    }

    /** Unlocked read, used only to learn which equipment row to lock first. */
    public ReservationState reservation(Connection connection, long reservationId)
            throws SQLException {
        return readReservationState(connection, reservationId, false);
    }

    /** Locks the reservation row; callers lock the equipment row first. */
    public ReservationState lockReservation(Connection connection, long reservationId)
            throws SQLException {
        return readReservationState(connection, reservationId, true);
    }

    private ReservationState readReservationState(Connection connection, long reservationId,
                                                  boolean lock) throws SQLException {
        try (var query = connection.prepareStatement(
                RESERVATION_COLUMNS + (lock ? " FOR UPDATE" : ""))) {
            query.setLong(1, reservationId);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalArgumentException("预约不存在。");
                }
                return readState(rows);
            }
        }
    }

    public EquipmentState lockEquipment(Connection connection, long equipmentId)
            throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id, asset_code, status FROM equipment WHERE id=? FOR UPDATE
                """)) {
            query.setLong(1, equipmentId);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new IllegalArgumentException("器材不存在。");
                }
                return new EquipmentState(rows.getLong("id"), rows.getString("asset_code"),
                        EquipmentStatus.valueOf(rows.getString("status")));
            }
        }
    }

    /**
     * Same rule as the shared booking query: half-open interval, occupied by
     * APPROVED/CHECKED_OUT, plus overdue CHECKED_OUT rows that still block the
     * equipment until an administrator handles the return.
     * Caller must hold the equipment row lock on this connection.
     */
    public boolean hasConflict(Connection connection, long equipmentId, TimeWindow requested,
                               Long excludedReservationId) throws SQLException {
        return new cn.edu.camera.booking.BookingRepository()
                .hasConflict(connection, equipmentId, requested, excludedReservationId);
    }

    /** True when another reservation still holds this equipment after checkout. */
    public boolean hasOtherCheckedOut(Connection connection, long equipmentId,
                                      long excludedReservationId) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id FROM reservation
                WHERE equipment_id=? AND status='CHECKED_OUT' AND id<>?
                LIMIT 1 FOR UPDATE
                """)) {
            query.setLong(1, equipmentId);
            query.setLong(2, excludedReservationId);
            try (var rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    /** 套装内全部预约（未加锁），用于先确定要锁定的器材顺序。 */
    public List<ReservationState> groupReservations(Connection connection, long groupId)
            throws SQLException {
        return readGroup(connection, groupId, false);
    }

    /** 锁定套装内全部预约行；锁顺序固定为预约编号升序。 */
    public List<ReservationState> lockGroupReservations(Connection connection, long groupId)
            throws SQLException {
        return readGroup(connection, groupId, true);
    }

    private List<ReservationState> readGroup(Connection connection, long groupId, boolean lock)
            throws SQLException {
        var states = new ArrayList<ReservationState>();
        try (var query = connection.prepareStatement("""
                SELECT id, student_id, equipment_id, start_at, end_at, status
                FROM reservation WHERE group_id=? ORDER BY id
                """ + (lock ? " FOR UPDATE" : ""))) {
            query.setLong(1, groupId);
            try (var rows = query.executeQuery()) {
                while (rows.next()) states.add(readState(rows));
            }
        }
        return states;
    }

    public void approve(Connection connection, long reservationId, long adminId, String note)
            throws SQLException {
        review(connection, reservationId, adminId, note, ReservationStatus.APPROVED);
    }

    public void reject(Connection connection, long reservationId, long adminId, String note)
            throws SQLException {
        review(connection, reservationId, adminId, note, ReservationStatus.REJECTED);
    }

    private void review(Connection connection, long reservationId, long adminId, String note,
                        ReservationStatus newStatus) throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE reservation
                SET status=?, reviewed_by=?, reviewed_at=CURRENT_TIMESTAMP, review_note=?
                WHERE id=? AND status='PENDING'
                """)) {
            update.setString(1, newStatus.name());
            update.setLong(2, adminId);
            if (note == null) {
                update.setNull(3, Types.VARCHAR);
            } else {
                update.setString(3, note);
            }
            update.setLong(4, reservationId);
            requireOne(update.executeUpdate(), "该申请已被处理。");
        }
    }

    public void checkOut(Connection connection, long reservationId) throws SQLException {
        updateStatus(connection, reservationId, ReservationStatus.APPROVED,
                "status='CHECKED_OUT', checked_out_at=CURRENT_TIMESTAMP",
                "不能重复领用。");
    }

    public void returnEquipment(Connection connection, long reservationId, String acceptanceNote)
            throws SQLException {
        try (var update = connection.prepareStatement("""
                UPDATE reservation
                SET status='RETURNED', returned_at=CURRENT_TIMESTAMP, return_note=?
                WHERE id=? AND status='CHECKED_OUT'
                """)) {
            update.setString(1, acceptanceNote);
            update.setLong(2, reservationId);
            requireOne(update.executeUpdate(), "不能重复归还。");
        }
    }

    private void updateStatus(Connection connection, long reservationId,
                              ReservationStatus expected, String assignments, String message)
            throws SQLException {
        try (var update = connection.prepareStatement(
                "UPDATE reservation SET " + assignments + " WHERE id=? AND status=?")) {
            update.setLong(1, reservationId);
            update.setString(2, expected.name());
            requireOne(update.executeUpdate(), message);
        }
    }

    private static void requireOne(int affectedRows, String message) {
        if (affectedRows != 1) {
            throw new IllegalArgumentException(message);
        }
    }

    private static ReservationState readState(ResultSet rows) throws SQLException {
        return new ReservationState(rows.getLong("id"), rows.getLong("student_id"),
                rows.getLong("equipment_id"), rows.getTimestamp("start_at").toLocalDateTime(),
                rows.getTimestamp("end_at").toLocalDateTime(),
                ReservationStatus.valueOf(rows.getString("status")));
    }

    private static CheckoutReservation readReservation(ResultSet rows) throws SQLException {
        return new CheckoutReservation(rows.getLong("id"), rows.getLong("student_id"),
                rows.getString("display_name"), rows.getLong("equipment_id"),
                rows.getString("asset_code"), rows.getString("name"), rows.getString("model_code"),
                EquipmentStatus.valueOf(rows.getString("equipment_status")),
                rows.getTimestamp("start_at").toLocalDateTime(),
                rows.getTimestamp("end_at").toLocalDateTime(),
                rows.getString("purpose"),
                ReservationStatus.valueOf(rows.getString("reservation_status")),
                localTime(rows.getTimestamp("reviewed_at")),
                localTime(rows.getTimestamp("checked_out_at")),
                localTime(rows.getTimestamp("returned_at")),
                rows.getString("review_note"), rows.getString("return_note"),
                rows.getString("username"), rows.getBoolean("slot_conflict"),
                rows.getBoolean("other_checked_out"));
    }

    private static LocalDateTime localTime(Timestamp value) {
        return value == null ? null : value.toLocalDateTime();
    }
}
