package cn.edu.camera.booking;

import cn.edu.camera.common.Database;
import cn.edu.camera.common.TimeWindow;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public class BookingService {
    @FunctionalInterface
    public interface ConnectionProvider {
        Connection open() throws SQLException;
    }

    public record PageData(List<EquipmentOption> equipment, List<BookingRecord> bookings) {}

    private final String username;
    private final ConnectionProvider connections;
    private final BookingRepository repository = new BookingRepository();

    public BookingService(String username) {
        this(username, Database::openConnection);
    }

    public BookingService(String username, ConnectionProvider connections) {
        this.username = username;
        this.connections = connections;
    }

    public PageData load() throws SQLException {
        try (var connection = connections.open()) {
            long studentId = repository.studentId(connection, username);
            return new PageData(repository.availableEquipment(connection),
                    repository.myBookings(connection, studentId));
        }
    }

    public List<EquipmentOption> loadCatalog() throws SQLException {
        try (var connection = connections.open()) {
            repository.studentId(connection, username);
            return repository.availableEquipment(connection);
        }
    }

    public record MaintenanceImpact(long pending, long waiting) {
        public long total() { return pending + waiting; }
    }

    public MaintenanceImpact maintenanceImpact() throws SQLException {
        try (var connection = connections.open()) {
            return repository.maintenanceImpact(connection, repository.studentId(connection, username));
        }
    }

    public List<BookingRecord> loadMyBookings() throws SQLException {
        try (var connection = connections.open()) {
            return repository.myBookings(connection, repository.studentId(connection, username));
        }
    }

    public boolean hasConflict(long equipmentId, TimeWindow requested) throws SQLException {
        try (var connection = connections.open()) {
            repository.studentId(connection, username);
            return repository.hasConflict(connection, equipmentId, requested, null);
        }
    }

    public long submit(long equipmentId, TimeWindow requested, String purpose) throws SQLException {
        if (requested == null) throw new IllegalArgumentException("请填写借还时间。");
        if (!requested.end().isAfter(java.time.LocalDateTime.now())) throw new IllegalArgumentException("借用时段已经结束，请选择新的时间。");
        if (purpose == null || purpose.isBlank()) throw new IllegalArgumentException("请填写借用用途。");
        String text = purpose.strip();
        if (text.codePointCount(0, text.length()) > 500) {
            throw new IllegalArgumentException("用途最多填写 500 个字。");
        }
        try (var connection = connections.open()) {
            connection.setAutoCommit(false);
            try {
                long studentId = repository.studentId(connection, username);
                repository.lockAvailableEquipment(connection, equipmentId);
                if (repository.hasOverdueLoan(connection, equipmentId)) {
                    throw new IllegalArgumentException("该器材有逾期未还记录，暂不可预约，请等待归还后再试。");
                }
                if (repository.hasDuplicate(connection, studentId, equipmentId, requested)) {
                    throw new IllegalArgumentException("相同器材和时段已有申请，请在我的预约中查看。");
                }
                // Pending requests may overlap. Final availability is checked at approval.
                long id = repository.insert(connection, studentId, equipmentId, requested, text);
                connection.commit();
                return id;
            } catch (SQLException | RuntimeException ex) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    ex.addSuppressed(rollbackFailure);
                }
                throw ex;
            }
        }
    }

    public void cancel(long reservationId) throws SQLException {
        try (var connection = connections.open()) {
            long studentId = repository.studentId(connection, username);
            repository.cancel(connection, studentId, reservationId);
        }
    }
}
