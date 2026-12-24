package cn.edu.camera.checkout;

import cn.edu.camera.checkout.CheckoutRepository.EquipmentState;
import cn.edu.camera.checkout.CheckoutRepository.ReservationState;
import cn.edu.camera.common.Database;
import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Approval, checkout and return rules. Every write runs in one transaction. */
public class CheckoutService {
    @FunctionalInterface
    public interface ConnectionProvider {
        Connection open() throws SQLException;
    }

    @FunctionalInterface
    private interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    private record Locked(ReservationState reservation, EquipmentState equipment) {}

    private final String adminUsername;
    private final ConnectionProvider connections;
    private final CheckoutRepository repository;

    public CheckoutService(String adminUsername) {
        this(adminUsername, Database::openConnection, new CheckoutRepository());
    }

    public CheckoutService(String adminUsername, ConnectionProvider connections,
                    CheckoutRepository repository) {
        this.adminUsername = Objects.requireNonNull(adminUsername);
        this.connections = Objects.requireNonNull(connections);
        this.repository = Objects.requireNonNull(repository);
    }

    public List<CheckoutReservation> load() throws SQLException {
        try (var connection = connections.open()) {
            repository.adminId(connection, adminUsername);
            return repository.list(connection);
        }
    }

    public void approve(long reservationId, String note) throws SQLException {
        String reviewNote = reviewNote(note);
        inTransaction(connection -> {
            Locked locked = lock(connection, reservationId, ReservationStatus.PENDING,
                    "只有待审批的申请可以审批。");
            ReservationState current = locked.reservation();
            requireNotEnded(current, "借用时段已结束。");
            requireAvailable(locked.equipment(), "不能批准。");
            if (repository.hasConflict(connection, current.equipmentId(),
                    new TimeWindow(current.start(), current.end()), reservationId)) {
                throw new IllegalArgumentException(
                        "该时段已被占用。");
            }
            repository.approve(connection, reservationId,
                    repository.adminId(connection, adminUsername), reviewNote);
            return null;
        });
    }

    public void reject(long reservationId, String note) throws SQLException {
        String reviewNote = reviewNote(note);
        inTransaction(connection -> {
            Locked locked = lock(connection, reservationId, ReservationStatus.PENDING,
                    "只有待审批的申请可以审批。");
            requireNotEnded(locked.reservation(), "借用时段已结束。");
            repository.reject(connection, reservationId,
                    repository.adminId(connection, adminUsername), reviewNote);
            return null;
        });
    }

    /**
     * 套装整体审批：套装内全部申请必须同时通过校验，任一冲突则整组回滚，
     * 不留下部分批准结果。调用前需执行 database/005_reservation_group.sql。
     */
    public void approveGroup(long groupId, String note) throws SQLException {
        String reviewNote = reviewNote(note);
        requirePositive(groupId, "套装编号无效。");
        inTransaction(connection -> {
            List<ReservationState> initial = repository.groupReservations(connection, groupId);
            if (initial.isEmpty()) {
                throw new IllegalArgumentException("套装预约不存在。");
            }
            // 固定锁顺序：先按器材编号升序锁 equipment，再按预约编号升序锁 reservation。
            initial.stream().map(ReservationState::equipmentId).distinct().sorted()
                    .forEach(id -> {
                        try {
                            repository.lockEquipment(connection, id);
                        } catch (SQLException ex) {
                            throw new IllegalStateException(ex);
                        }
                    });
            List<ReservationState> locked = repository.lockGroupReservations(connection, groupId);
            if (locked.size() != initial.size()
                    || !locked.stream().map(ReservationState::id).toList()
                            .equals(initial.stream().map(ReservationState::id).toList())) {
                throw new IllegalArgumentException("套装内容已变化。");
            }
            long adminId = repository.adminId(connection, adminUsername);
            for (ReservationState row : locked) {
                if (row.status() != ReservationStatus.PENDING) {
                    throw new IllegalArgumentException(
                            "预约 #" + row.id() + " 已被处理。");
                }
                EquipmentState equipment = repository.lockEquipment(connection, row.equipmentId());
                requireNotEnded(row, "借用时段已结束。");
                requireAvailable(equipment, "有器材不可用，不能批准。");
                if (repository.hasConflict(connection, row.equipmentId(),
                        new TimeWindow(row.start(), row.end()), row.id())) {
                    throw new IllegalArgumentException(
                            "器材 " + equipment.assetCode() + " 在该时段已有预约。");
                }
            }
            for (ReservationState row : locked) {
                repository.approve(connection, row.id(), adminId, reviewNote);
            }
            return null;
        });
    }

    /** 套装整体拒绝：只处理全部仍为待审批的套装。 */
    public void rejectGroup(long groupId, String note) throws SQLException {
        String reviewNote = reviewNote(note);
        requirePositive(groupId, "套装编号无效。");
        inTransaction(connection -> {
            List<ReservationState> initial = repository.groupReservations(connection, groupId);
            if (initial.isEmpty()) {
                throw new IllegalArgumentException("套装预约不存在。");
            }
            initial.stream().map(ReservationState::equipmentId).distinct().sorted()
                    .forEach(id -> {
                        try {
                            repository.lockEquipment(connection, id);
                        } catch (SQLException ex) {
                            throw new IllegalStateException(ex);
                        }
                    });
            List<ReservationState> locked = repository.lockGroupReservations(connection, groupId);
            long adminId = repository.adminId(connection, adminUsername);
            for (ReservationState row : locked) {
                if (row.status() != ReservationStatus.PENDING) {
                    throw new IllegalArgumentException(
                            "预约 #" + row.id() + " 已被处理。");
                }
                requireNotEnded(row, "预约 #" + row.id() + " 的借用时段已结束。");
            }
            for (ReservationState row : locked) {
                repository.reject(connection, row.id(), adminId, reviewNote);
            }
            return null;
        });
    }

    /** APPROVED -> CHECKED_OUT, recording the actual pickup time. */
    public void checkOut(long reservationId) throws SQLException {
        inTransaction(connection -> {
            Locked locked = lock(connection, reservationId, ReservationStatus.APPROVED,
                    "只有已批准的申请可以领用。");
            ReservationState current = locked.reservation();
            requireNotEnded(current, "借用时段已结束。");
            requireAvailable(locked.equipment(), "器材不可用，不能领用。");
            if (repository.hasConflict(connection, current.equipmentId(),
                    new TimeWindow(current.start(), current.end()), reservationId)) {
                throw new IllegalArgumentException(
                        "该器材还有未归还或时段冲突的记录。");
            }
            if (repository.hasOtherCheckedOut(connection, current.equipmentId(), reservationId)) {
                throw new IllegalArgumentException("该器材尚未归还。");
            }
            repository.adminId(connection, adminUsername);
            repository.checkOut(connection, reservationId);
            return null;
        });
    }

    /** CHECKED_OUT -> RETURNED, recording the return time and acceptance result. */
    public void returnEquipment(long reservationId, String acceptanceNote) throws SQLException {
        String note = returnNote(acceptanceNote);
        inTransaction(connection -> {
            lock(connection, reservationId, ReservationStatus.CHECKED_OUT,
                    "只有已领用的申请可以归还。");
            repository.adminId(connection, adminUsername);
            repository.returnEquipment(connection, reservationId, note);
            return null;
        });
    }

    /**
     * Locks equipment first, then the reservation, then re-validates the state so
     * concurrent approvals and replacements cannot slip through. Fixed lock order
     * (equipment before reservation) keeps every write deadlock free.
     */
    private Locked lock(Connection connection, long reservationId, ReservationStatus expected,
                        String message) throws SQLException {
        requirePositive(reservationId, "预约编号无效。");
        ReservationState initial = repository.reservation(connection, reservationId);
        if (initial.status() != expected) {
            throw new IllegalArgumentException(message);
        }
        EquipmentState equipment = repository.lockEquipment(connection, initial.equipmentId());
        ReservationState current = repository.lockReservation(connection, reservationId);
        if (current.equipmentId() != initial.equipmentId() || current.status() != expected) {
            throw new IllegalArgumentException("状态已变化，请刷新。");
        }
        return new Locked(current, equipment);
    }

    private <T> T inTransaction(Work<T> work) throws SQLException {
        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }

    /** Approval note is optional, trimmed and limited to the review_note column. */
    static String reviewNote(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        if (text.isEmpty()) {
            return null;
        }
        if (text.codePointCount(0, text.length()) > 500) {
            throw new IllegalArgumentException("审批备注最多填写 500 个字。");
        }
        return text;
    }

    /** Return acceptance is required and limited to the return_note column. */
    static String returnNote(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("请填写归还验收结果。");
        }
        String text = value.strip();
        if (text.codePointCount(0, text.length()) > 1000) {
            throw new IllegalArgumentException("归还验收结果最多填写 1000 个字。");
        }
        return text;
    }

    private static void requireAvailable(EquipmentState equipment, String suffix) {
        if (equipment.status() != EquipmentStatus.AVAILABLE) {
            throw new IllegalArgumentException(
                    "器材当前为" + equipment.status().label() + "，" + suffix);
        }
    }

    private static void requireNotEnded(ReservationState reservation, String message) {
        if (!reservation.end().isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException(message);
        }
    }

    private static void requirePositive(long value, String message) {
        if (value <= 0) {
            throw new IllegalArgumentException(message);
        }
    }

    private static void rollback(Connection connection, Exception original) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            original.addSuppressed(rollbackFailure);
        }
    }
}
