package cn.edu.camera.replacement;

import cn.edu.camera.common.Database;
import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/** Business rules and transaction boundaries for fault reporting and replacement. */
public class ReplacementService {
    @FunctionalInterface
    public interface ConnectionProvider {
        Connection open() throws SQLException;
    }

    public record PageData(List<EquipmentItem> equipment,
                           List<AffectedReservation> affected) {
    }

    private final String operatorUsername;
    private final ConnectionProvider connections;
    private final ReplacementRepository repository;

    public ReplacementService(String operatorUsername) {
        this(operatorUsername, Database::openConnection, new ReplacementRepository());
    }

    ReplacementService(String operatorUsername, ConnectionProvider connections,
                       ReplacementRepository repository) {
        this.operatorUsername = Objects.requireNonNull(operatorUsername);
        this.connections = Objects.requireNonNull(connections);
        this.repository = Objects.requireNonNull(repository);
    }

    public PageData load(Long equipmentId) throws SQLException {
        try (var connection = connections.open()) {
            return new PageData(repository.equipment(connection), equipmentId == null
                    ? List.of() : repository.affected(connection, equipmentId));
        }
    }

    public PageData reportFault(long equipmentId, String reason) throws SQLException {
        requirePositive(equipmentId, "器材编号无效。");
        requireReason(reason);
        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                EquipmentItem equipment = repository.lockEquipment(connection, equipmentId);
                if (equipment.status() == EquipmentStatus.RETIRED) {
                    throw new IllegalArgumentException("已退役器材不能登记换机。");
                }
                repository.markMaintenance(connection, equipmentId);
                repository.lockApprovedReservations(connection, equipmentId);
                repository.flagApprovedReservations(connection, equipmentId);
                // TODO(team-integration): if the team adds a dedicated fault table,
                // persist the fault reason here in the same transaction.
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
        return load(equipmentId);
    }

    public List<EquipmentItem> candidates(long reservationId) throws SQLException {
        requirePositive(reservationId, "预约编号无效。");
        try (var connection = connections.open()) {
            AffectedReservation reservation = repository.reservation(connection, reservationId);
            if (reservation.status() != ReservationStatus.REPLACEMENT_REQUIRED) {
                throw new IllegalArgumentException("该预约当前不需要换机，请刷新后查看。");
            }
            return repository.candidates(connection, reservation);
        }
    }

    public void replace(long reservationId, long expectedOldEquipmentId,
                        long newEquipmentId, String reason) throws SQLException {
        requirePositive(reservationId, "预约编号无效。");
        requirePositive(expectedOldEquipmentId, "原器材编号无效。");
        requirePositive(newEquipmentId, "替代器材编号无效。");
        String text = requireReason(reason);
        if (expectedOldEquipmentId == newEquipmentId) {
            throw new IllegalArgumentException("替代器材不能与原器材相同。");
        }

        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                long firstId = Math.min(expectedOldEquipmentId, newEquipmentId);
                long secondId = Math.max(expectedOldEquipmentId, newEquipmentId);
                EquipmentItem first = repository.lockEquipment(connection, firstId);
                EquipmentItem second = repository.lockEquipment(connection, secondId);
                EquipmentItem oldEquipment = first.id() == expectedOldEquipmentId ? first : second;
                EquipmentItem candidate = first.id() == newEquipmentId ? first : second;

                if (oldEquipment.status() != EquipmentStatus.MAINTENANCE) {
                    throw new IllegalArgumentException("原器材不在维修状态，请刷新后重试。");
                }
                if (candidate.status() != EquipmentStatus.AVAILABLE) {
                    throw new IllegalArgumentException("替代器材已不可用，请重新选择。");
                }
                if (!sameModel(oldEquipment, candidate)) {
                    throw new IllegalArgumentException("第一版换机只允许选择同型号器材。");
                }

                AffectedReservation reservation = repository.lockReservation(connection, reservationId);
                if (reservation.oldEquipmentId() != expectedOldEquipmentId
                        || reservation.status() != ReservationStatus.REPLACEMENT_REQUIRED) {
                    throw new IllegalArgumentException("预约已被其他人处理，请刷新后重试。");
                }
                TimeWindow requested = new TimeWindow(reservation.start(), reservation.end());
                if (repository.hasConflict(connection, newEquipmentId, requested, reservationId)) {
                    throw new IllegalArgumentException("替代器材在该时段已有占用或逾期未还记录。");
                }
                long operatorId = repository.operatorId(connection, operatorUsername);
                repository.complete(connection, reservation, newEquipmentId, operatorId, text);
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }

    static String requireReason(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("请填写故障原因或换机说明。");
        }
        String text = value.strip();
        if (text.codePointCount(0, text.length()) > 500) {
            throw new IllegalArgumentException("故障原因最多填写 500 个字。");
        }
        return text;
    }

    static boolean sameModel(EquipmentItem first, EquipmentItem second) {
        return first != null && second != null
                && first.modelCode().equals(second.modelCode());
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
