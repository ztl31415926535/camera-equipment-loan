package cn.edu.camera.stats;

import cn.edu.camera.auth.AuthService;
import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.Database;
import cn.edu.camera.equipment.EquipmentService;
import cn.edu.camera.equipment.Equipment;
import cn.edu.camera.model.EquipmentStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 管理统计页的只读查询。口径固定如下：
 * <ul>
 *   <li>库存快照（不随范围变化）：类别占比、状态占比、器材总数、维修中数量。</li>
 *   <li>所选范围流量：借用次数与实际领用时间在范围内的借用排行；故障次数与范围内的故障上报。</li>
 * </ul>
 */
public final class StatisticsService {
    public static final int TOP = 10;
    public static final int RECENT_DAYS = 30;
    // Count actual loans per model, then choose one available physical asset for booking.
    private static final String TOP_EQUIPMENT = """
            WITH totals AS (
                SELECT e.name,e.model_code,e.category,e.brand,COUNT(*) AS borrow_count
                FROM reservation r JOIN equipment e ON e.id=r.equipment_id
                WHERE r.checked_out_at IS NOT NULL""";
    private static final String GROUP_ORDER = """
                 GROUP BY e.name,e.model_code,e.category,e.brand
            )
            SELECT t.name,t.model_code,t.category,t.borrow_count,
                   MIN(CASE WHEN a.status='AVAILABLE' THEN a.id END) AS id,
                   COALESCE(MIN(CASE WHEN a.status='AVAILABLE' THEN a.id END), MIN(a.id)) AS detail_id
            FROM totals t JOIN equipment a ON a.name=t.name AND a.model_code=t.model_code
                AND a.category=t.category AND a.brand=t.brand
            GROUP BY t.name,t.model_code,t.category,t.brand,t.borrow_count
            ORDER BY t.borrow_count DESC,t.name,t.model_code,t.category,t.brand LIMIT ?""";

    public record CategorySlice(String label, long count) {}
    public record StatusSlice(EquipmentStatus status, long count) { public String label() { return status.label(); } }
    public record EquipmentRank(long equipmentId, String model, String name, String category, long count,
                                long detailEquipmentId) {
        public EquipmentRank(long equipmentId, String model, String name, String category, long count) {
            this(equipmentId, model, name, category, count, equipmentId);
        }
    }
    public record Snapshot(List<CategorySlice> categories, List<StatusSlice> statuses,
                           List<EquipmentRank> topEquipment, long equipmentTotal, long borrowTotal,
                           long faultTotal, long maintenanceTotal) {
        public boolean empty() { return equipmentTotal == 0 && borrowTotal == 0 && faultTotal == 0; }
    }

    public Snapshot load(boolean last30Days) {
        try (Connection connection = Database.openConnection()) {
            LocalDateTime since = last30Days ? LocalDateTime.now().minusDays(RECENT_DAYS) : null;
            List<CategorySlice> categories = categories(connection);
            List<StatusSlice> statuses = statuses(connection);
            long equipmentTotal = count(connection, "SELECT COUNT(*) FROM equipment");
            long borrowTotal = borrowTotal(connection, since);
            long faultTotal = faultTotal(connection, since);
            long maintenanceTotal = count(connection,
                    "SELECT COUNT(*) FROM equipment WHERE status='MAINTENANCE'");
            List<EquipmentRank> topEquipment = topEquipment(connection, since);
            return new Snapshot(categories, statuses, topEquipment, equipmentTotal, borrowTotal,
                    faultTotal, maintenanceTotal);
        } catch (SQLException ex) {
            throw new IllegalStateException("统计数据加载失败：" + ex.getMessage(), ex);
        }
    }

    private List<CategorySlice> categories(Connection connection) throws SQLException {
        List<CategorySlice> rows = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT category, COUNT(*) FROM equipment GROUP BY category ORDER BY COUNT(*) DESC, category");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                String category = result.getString(1);
                rows.add(new CategorySlice(EquipmentService.categoryLabel(category), result.getLong(2)));
            }
        }
        return rows;
    }

    private List<StatusSlice> statuses(Connection connection) throws SQLException {
        List<StatusSlice> rows = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT status, COUNT(*) FROM equipment GROUP BY status ORDER BY COUNT(*) DESC");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                rows.add(new StatusSlice(EquipmentStatus.valueOf(result.getString(1)), result.getLong(2)));
            }
        }
        return rows;
    }

    private long faultTotal(Connection connection, LocalDateTime since) throws SQLException {
        String sql = "SELECT COUNT(*) FROM fault_report"
                + (since == null ? "" : " WHERE created_at >= ?");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (since != null) statement.setObject(1, since);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    private long borrowTotal(Connection connection, LocalDateTime since) throws SQLException {
        String sql = "SELECT COUNT(*) FROM reservation WHERE checked_out_at IS NOT NULL"
                + (since == null ? "" : " AND checked_out_at >= ?");
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (since != null) statement.setObject(1, since);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    public List<EquipmentRank> topEquipment(Connection connection, LocalDateTime since)
            throws SQLException {
        String sql = TOP_EQUIPMENT + (since == null ? "" : " AND r.checked_out_at >= ?") + " " + GROUP_ORDER;
        List<EquipmentRank> rows = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int index = 1;
            if (since != null) statement.setObject(index++, since);
            statement.setInt(index, TOP);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    rows.add(new EquipmentRank(result.getLong("id"), result.getString("model_code"),
                            result.getString("name"), result.getString("category"),
                            result.getLong("borrow_count"), result.getLong("detail_id")));
                }
            }
        }
        return rows;
    }

    Optional<Equipment> rankedAsset(EquipmentRank rank, UserSession viewer) throws SQLException {
        try (Connection connection = Database.openConnection()) {
            AuthService.requireRole(connection, viewer.username(), viewer.role());
            try (var query = connection.prepareStatement("""
                    SELECT id, asset_code, name, category, model_code, status, notes, created_at, brand
                    FROM equipment WHERE id=? AND name=? AND model_code=? AND category=?
                    """)) {
                query.setLong(1, rank.detailEquipmentId());
                query.setString(2, rank.name());
                query.setString(3, rank.model());
                query.setString(4, rank.category());
                try (var row = query.executeQuery()) {
                    if (!row.next()) return Optional.empty();
                    var status = EquipmentStatus.valueOf(row.getString("status"));
                    var created = row.getTimestamp("created_at");
                    return Optional.of(new Equipment(row.getLong("id"), row.getString("asset_code"),
                            row.getString("name"), row.getString("category"), row.getString("model_code"), status,
                            viewer.isAdmin() || status == EquipmentStatus.AVAILABLE ? row.getString("notes") : "",
                            viewer.isAdmin() && created != null ? created.toLocalDateTime() : null,
                            row.getString("brand")));
                }
            }
        }
    }

    private static long count(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            result.next();
            return result.getLong(1);
        }
    }
}
