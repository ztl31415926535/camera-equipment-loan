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

    /**
     * Approving consumes the requested time slot, so it locks the equipment row
     * first, then the reservation row, then checks the latest conflict.
     */
    public void approve(long reservationId, String note) throws SQLException {
        review(reservationId, true, note);
    }

    public void reject(long reservationId, String note) throws SQLException {
        review(reservationId, false, note);
    }

    private void review(long reservationId, boolean approve, String note) throws SQLException {
        requirePositive(reservationId, "预约编号无效。");
        String reviewNote = reviewNote(note);
        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                // Read the equipment id before locking. The reservation is re-read
                // after the lock so a concurrent replacement cannot slip through.
                ReservationState initial = repository.reservation(connection, reservationId);
                if (initial.status() != ReservationStatus.PENDING) {
                    throw new IllegalArgumentException("只有待审批申请可以审批，请刷新后查看最新状态。");
                }
                EquipmentState equipment = repository.lockEquipment(connection, initial.equipmentId());
                ReservationState current = repository.lockReservation(connection, reservationId);
                if (current.equipmentId() != initial.equipmentId()) {
                    throw new IllegalArgumentException("预约的器材已被其他人调整，请刷新后重试。");
                }
                if (current.status() != ReservationStatus.PENDING) {
                    throw new IllegalArgumentException("申请已被其他人审批，请刷新后重试。");
                }

                long adminId = repository.adminId(connection, adminUsername);
                if (approve) {
                    if (equipment.status() != EquipmentStatus.AVAILABLE) {
                        throw new IllegalArgumentException("器材当前为" + equipmentStatusText(equipment.status())
                                + "，不能批准；请先处理故障或拒绝该申请。");
                    }
                    if (!current.end().isAfter(LocalDateTime.now())) {
                        throw new IllegalArgumentException("借用时段已经结束，不能再批准该申请。");
                    }
                    TimeWindow requested = new TimeWindow(current.start(), current.end());
                    if (repository.hasConflict(connection, current.equipmentId(), requested,
                            reservationId)) {
                        throw new IllegalArgumentException(
                                "该器材在借用时段已有已批准或已领用的预约，不能重复批准。");
                    }
                    repository.approve(connection, reservationId, adminId, reviewNote);
                } else {
                    repository.reject(connection, reservationId, adminId, reviewNote);
                }
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }

    /** APPROVED -> CHECKED_OUT, recording the actual pickup time. */
    public void checkOut(long reservationId) throws SQLException {
        requirePositive(reservationId, "预约编号无效。");
        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                ReservationState initial = repository.reservation(connection, reservationId);
                if (initial.status() != ReservationStatus.APPROVED) {
                    throw new IllegalArgumentException("只有已批准且尚未领用的申请可以登记领用。");
                }
                EquipmentState equipment = repository.lockEquipment(connection, initial.equipmentId());
                ReservationState current = repository.lockReservation(connection, reservationId);
                if (current.equipmentId() != initial.equipmentId()
                        || current.status() != ReservationStatus.APPROVED) {
                    throw new IllegalArgumentException("申请状态已变化，不能领用，请刷新后重试。");
                }
                if (equipment.status() != EquipmentStatus.AVAILABLE) {
                    throw new IllegalArgumentException("器材当前为" + equipmentStatusText(equipment.status())
                            + "，不能领用；请先处理故障或换机。");
                }
                if (!current.end().isAfter(LocalDateTime.now())) {
                    throw new IllegalArgumentException("借用时段已经结束，不能登记领用。");
                }
                TimeWindow requested = new TimeWindow(current.start(), current.end());
                if (repository.hasConflict(connection, current.equipmentId(), requested,
                        reservationId)) {
                    throw new IllegalArgumentException(
                            "该器材仍有逾期未还或时段重叠的借用记录，不能领用；请先处理归还或换机。");
                }
                repository.adminId(connection, adminUsername);
                try(var q=connection.prepareStatement("SELECT id FROM reservation WHERE equipment_id=? AND status='CHECKED_OUT' AND id<>? LIMIT 1 FOR UPDATE")) {
                    q.setLong(1,current.equipmentId());q.setLong(2,reservationId);
                    try(var r=q.executeQuery()) { if(r.next()) throw new IllegalArgumentException("该器材仍在他人手中，请先登记归还。"); }
                }
                repository.checkOut(connection, reservationId);
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }

    /** CHECKED_OUT -> RETURNED, recording the return time and acceptance result. */
    public void returnEquipment(long reservationId, String acceptanceNote) throws SQLException {
        requirePositive(reservationId, "预约编号无效。");
        String note = returnNote(acceptanceNote);
        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                ReservationState initial = repository.reservation(connection, reservationId);
                if (initial.status() != ReservationStatus.CHECKED_OUT) {
                    throw new IllegalArgumentException("只有已领用的申请可以归还验收。");
                }
                repository.lockEquipment(connection, initial.equipmentId());
                ReservationState current = repository.lockReservation(connection, reservationId);
                if (current.equipmentId() != initial.equipmentId()
                        || current.status() != ReservationStatus.CHECKED_OUT) {
                    throw new IllegalArgumentException("申请状态已变化，不能归还，请刷新后重试。");
                }
                repository.adminId(connection, adminUsername);
                repository.returnEquipment(connection, reservationId, note);
                connection.commit();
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

    private static String equipmentStatusText(EquipmentStatus status) {
        return switch (status) {
            case AVAILABLE -> "正常";
            case MAINTENANCE -> "维修中";
            case RETIRED -> "已退役";
        };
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
