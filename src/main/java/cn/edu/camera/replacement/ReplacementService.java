package cn.edu.camera.replacement;

import cn.edu.camera.common.Database;
import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Business rules and transaction boundaries for fault reporting and replacement. */
public class ReplacementService {
    @FunctionalInterface
    public interface ConnectionProvider {
        Connection open() throws SQLException;
    }

    public record PageData(EquipmentItem equipment,
                           List<AffectedReservation> affected) {
    }

    public record FaultReceipt(int newlyWaiting, long pendingAffected,
                               long checkedOutAffected, long overdueAffected) {
        public FaultReceipt(int newlyWaiting, long pendingAffected) {
            this(newlyWaiting, pendingAffected, 0, 0);
        }

        public String checkedOutLine() {
            if (checkedOutAffected == 0) return "";
            return "已领用需先归还 " + checkedOutAffected + " 条（其中逾期 " + overdueAffected + " 条）";
        }
    }

    public record ReplacementOptions(AffectedReservation reservation, List<EquipmentItem> candidates) {}

    private final String operatorUsername;
    private final ConnectionProvider connections;
    private final ReplacementRepository repository;

    public ReplacementService(String operatorUsername) {
        this(operatorUsername, Database::openConnection, new ReplacementRepository());
    }

    public ReplacementService(String operatorUsername, ConnectionProvider connections,
                       ReplacementRepository repository) {
        this.operatorUsername = Objects.requireNonNull(operatorUsername);
        this.connections = Objects.requireNonNull(connections);
        this.repository = Objects.requireNonNull(repository);
    }

    public PageData load(long equipmentId) throws SQLException {
        requirePositive(equipmentId, "器材编号无效。");
        try (var connection = connections.open()) {
            requireAdmin(connection);
            var equipment = repository.findReportableEquipment(connection, equipmentId)
                    .orElseThrow(() -> new IllegalArgumentException("器材已退役或不存在，请重新选择。"));
            return new PageData(equipment, repository.affected(connection, equipmentId));
        }
    }

    public FaultReceipt reportFault(long equipmentId, String reason) throws SQLException {
        return reportFault(equipmentId, reason, null);
    }

    public FaultReceipt confirmStudentFault(long reportId, long equipmentId, String reason) throws SQLException {
        requirePositive(reportId, "报障编号无效。");
        return reportFault(equipmentId, reason, reportId);
    }

    private FaultReceipt reportFault(long equipmentId, String reason, Long reportId) throws SQLException {
        requirePositive(equipmentId, "器材编号无效。");
        String faultReason = requireReason(reason);
        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                long adminId = requireAdmin(connection);
                EquipmentItem equipment = repository.lockEquipment(connection, equipmentId);
                if (equipment.status() == EquipmentStatus.RETIRED) {
                    throw new IllegalArgumentException("已退役器材不能登记换机。");
                }
                if (reportId != null) StudentFaultRepository.requirePending(connection, reportId, equipmentId);
                if (reportId == null && equipment.status() == EquipmentStatus.MAINTENANCE) {
                    throw new IllegalArgumentException("该器材已在维修中，无需重复登记故障。请刷新核对受影响的预约。");
                }
                int newlyWaiting = repository.reportFaultLocked(connection, equipmentId, adminId, faultReason);
                ReplacementImpact impact = ReplacementImpact.of(
                        repository.affected(connection, equipmentId), LocalDateTime.now());
                connection.commit();
                return new FaultReceipt(newlyWaiting, impact.pending(),
                        impact.checkedOut(), impact.overdue());
            } catch (SQLException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }

    public boolean submitStudentFault(long reservationId, String reason) throws SQLException {
        requirePositive(reservationId, "预约编号无效。");
        String faultReason = requireReason(reason);
        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                long studentId = cn.edu.camera.auth.AuthService.requireRole(connection, operatorUsername, "STUDENT");
                var initial = repository.reservation(connection, reservationId);
                requireCheckedOutBy(initial, studentId);
                repository.lockEquipment(connection, initial.oldEquipmentId());
                var reservation = repository.lockReservation(connection, reservationId);
                requireCheckedOutBy(reservation, studentId);
                if (reservation.oldEquipmentId() != initial.oldEquipmentId()) {
                    throw new IllegalArgumentException("预约器材已变化，请刷新后重试。");
                }
                boolean created = StudentFaultRepository.submit(connection, reservation, faultReason);
                connection.commit();
                return created;
            } catch (SQLException | RuntimeException error) {
                rollback(connection, error);
                if (error instanceof SQLException sql && StudentFaultRepository.queueMissing(sql)) {
                    throw new IllegalArgumentException("数据库尚未启用学生报障，请先执行 009 升级脚本。", sql);
                }
                throw error;
            }
        }
    }

    private static void requireCheckedOutBy(AffectedReservation reservation, long studentId) {
        if (reservation.studentId() != studentId || reservation.status() != ReservationStatus.CHECKED_OUT) {
            throw new IllegalArgumentException("只能为本人已领用的器材报障。");
        }
    }

    public long pendingFaultEquipmentCount() throws SQLException {
        try (var connection = connections.open()) {
            requireAdmin(connection);
            try {
                return StudentFaultRepository.pendingEquipmentCount(connection);
            } catch (SQLException error) {
                if (StudentFaultRepository.queueMissing(error)) return 0;
                throw error;
            }
        }
    }

    public List<StudentFaultReport> pendingStudentFaultReports() throws SQLException {
        try (var connection = connections.open()) {
            requireAdmin(connection);
            return StudentFaultRepository.pending(connection);
        }
    }

    public void archiveRetiredStudentFault(long reportId, long equipmentId) throws SQLException {
        requirePositive(reportId, "报障编号无效。");
        requirePositive(equipmentId, "器材编号无效。");
        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                long operatorId = requireAdmin(connection);
                if (repository.lockEquipment(connection, equipmentId).status() != EquipmentStatus.RETIRED) {
                    throw new IllegalArgumentException("器材仍在使用范围内，请刷新后核对。");
                }
                StudentFaultRepository.requirePending(connection, reportId, equipmentId);
                StudentFaultRepository.archive(connection, reportId, operatorId);
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                rollback(connection, error);
                throw error;
            }
        }
    }

    public List<EquipmentItem> candidates(long reservationId) throws SQLException {
        return loadReplacementOptions(reservationId).candidates();
    }

    public ReplacementOptions loadReplacementOptions(long reservationId) throws SQLException {
        requirePositive(reservationId, "预约编号无效。");
        try (var connection = connections.open()) {
            AffectedReservation reservation = repository.reservation(connection, reservationId);
            requireViewer(connection, reservation);
            if (!reservation.end().isAfter(java.time.LocalDateTime.now())) throw new IllegalArgumentException("预约时段已结束，请取消该待换机申请后重新预约。");
            if (reservation.status() != ReservationStatus.REPLACEMENT_REQUIRED) {
                throw new IllegalArgumentException("该预约当前不需要换机，请刷新后查看。");
            }
            return new ReplacementOptions(reservation, repository.candidates(connection, reservation));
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
                long studentId = cn.edu.camera.auth.AuthService.requireRole(connection, operatorUsername, "STUDENT");
                if (reservation.studentId() != studentId) throw new IllegalArgumentException("只能确认自己的预约换机。");
                if (!reservation.end().isAfter(java.time.LocalDateTime.now())) throw new IllegalArgumentException("预约时段已结束，不能换机。");
                TimeWindow requested = new TimeWindow(reservation.start(), reservation.end());
                if (repository.hasConflict(connection, newEquipmentId, requested, reservationId)) {
                    throw new IllegalArgumentException("替代器材在该时段已有占用或逾期未还记录。");
                }
                long operatorId = studentId;
                repository.complete(connection, reservation, newEquipmentId, operatorId, text);
                connection.commit();
            } catch (SQLException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }

    private void requireViewer(Connection c, AffectedReservation r) throws SQLException {
        ReplacementRepository.UserAccess user = repository
                .findUserAccess(c, operatorUsername)
                .orElse(null);
        if (user == null || (!"ADMIN".equals(user.role()) && user.id() != r.studentId())) {
            throw new IllegalArgumentException("无权查看该预约。");
        }
    }

    private long requireAdmin(Connection connection) throws SQLException {
        ReplacementRepository.UserAccess user = repository
                .findUserAccess(connection, operatorUsername)
                .orElseThrow(() -> new IllegalArgumentException(
                        "管理员身份无效，请重新登录。"));
        if (!"ADMIN".equals(user.role())) {
            throw new IllegalArgumentException("管理员身份无效，请重新登录。");
        }
        return user.id();
    }

    public String history() throws SQLException {
        try(var c=connections.open()) { requireAdmin(c);return repository.history(c); }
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
