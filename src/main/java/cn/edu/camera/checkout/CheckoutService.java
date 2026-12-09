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
                    "只有待审批申请可以审批，请刷新后查看最新状态。");
            ReservationState current = locked.reservation();
            requireAvailable(locked.equipment(), "不能批准；请先处理故障或拒绝该申请。");
            requireNotEnded(current, "借用时段已经结束，不能再批准该申请。");
            if (repository.hasConflict(connection, current.equipmentId(),
                    new TimeWindow(current.start(), current.end()), reservationId)) {
                throw new IllegalArgumentException(
                        "该器材在借用时段已有已批准或已领用的预约，不能重复批准。");
            }
            repository.approve(connection, reservationId,
                    repository.adminId(connection, adminUsername), reviewNote);
            return null;
        });
    }

    public void reject(long reservationId, String note) throws SQLException {
        String reviewNote = reviewNote(note);
        inTransaction(connection -> {
            lock(connection, reservationId, ReservationStatus.PENDING,
                    "只有待审批申请可以审批，请刷新后查看最新状态。");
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
                throw new IllegalArgumentException("套装预约不存在，请刷新后重试。");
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
                throw new IllegalArgumentException("套装内容已变化，请刷新后重试。");
            }
            long adminId = repository.adminId(connection, adminUsername);
            for (ReservationState row : locked) {
                if (row.status() != ReservationStatus.PENDING) {
                    throw new IllegalArgumentException(
                            "套装中有申请已被处理（预约 #" + row.id() + "），请刷新后重试。");
                }
                EquipmentState equipment = repository.lockEquipment(connection, row.equipmentId());
                requireAvailable(equipment, "不能批准整套申请；请先处理故障或拒绝该套装。");
                requireNotEnded(row, "借用时段已经结束，不能再批准该套装。");
                if (repository.hasConflict(connection, row.equipmentId(),
                        new TimeWindow(row.start(), row.end()), row.id())) {
                    throw new IllegalArgumentException(
                            "器材 " + equipment.assetCode() + " 在借用时段已有已批准或已领用的预约，"
                                    + "整套申请未批准。");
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
                throw new IllegalArgumentException("套装预约不存在，请刷新后重试。");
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
                            "套装中有申请已被处理（预约 #" + row.id() + "），请刷新后重试。");
                }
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
                    "只有已批准且尚未领用的申请可以登记领用。");
            ReservationState current = locked.reservation();
            requireAvailable(locked.equipment(), "不能领用；请先处理故障或换机。");
            requireNotEnded(current, "借用时段已经结束，不能登记领用。");
            if (repository.hasConflict(connection, current.equipmentId(),
                    new TimeWindow(current.start(), current.end()), reservationId)) {
                throw new IllegalArgumentException(
                        "该器材仍有逾期未还或时段重叠的借用记录，不能领用；请先处理归还或换机。");
            }
            if (repository.hasOtherCheckedOut(connection, current.equipmentId(), reservationId)) {
                throw new IllegalArgumentException("该器材仍在他人手中，请先登记归还。");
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
                    "只有已领用的申请可以归还验收。");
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
            throw new IllegalArgumentException("申请状态已变化，请刷新后重试。");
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
            throw new IllegalArgumentException("请填写归还验收结果，例如电池、存储卡和配件是否齐全。");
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
