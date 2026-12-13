package cn.edu.camera.equipment;

import cn.edu.camera.common.Database;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 007 参数表的读写。读取不要求管理员角色，学生详情窗口也能查；
 * 写入只通过 {@link EquipmentRepository} 已经校验过 ADMIN 的连接调用。
 */
public final class EquipmentSpecRepository {

    @FunctionalInterface
    public interface Connections {
        Connection open() throws SQLException;
    }

    private final Connections connections;

    public EquipmentSpecRepository() {
        this(Database::openConnection);
    }

    public EquipmentSpecRepository(Connections connections) {
        this.connections = connections;
    }

    /** 全部类别的参数定义，按类别、排序号排列。 */
    public List<SpecDefinition> definitions() throws SQLException {
        String sql = """
                SELECT category, spec_key, label, unit, sort_order
                FROM equipment_spec_definition
                ORDER BY category, sort_order, spec_key
                """;
        try (Connection connection = connections.open();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            List<SpecDefinition> items = new ArrayList<>();
            while (result.next()) {
                items.add(new SpecDefinition(
                        result.getString("category"),
                        result.getString("spec_key"),
                        result.getString("label"),
                        result.getString("unit"),
                        result.getInt("sort_order")));
            }
            return items;
        }
    }

    /** 某台器材的参数值；没有抄录参数时返回空列表，而不是报错。 */
    public List<EquipmentSpec> findFor(long equipmentId) throws SQLException {
        String sql = """
                SELECT d.spec_key, d.label, d.unit, s.spec_value, d.sort_order
                FROM equipment e
                JOIN equipment_spec s ON s.equipment_id = e.id
                JOIN equipment_spec_definition d
                  ON d.category = e.category AND d.spec_key = s.spec_key
                WHERE e.id = ?
                ORDER BY d.sort_order, d.spec_key
                """;
        try (Connection connection = connections.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, equipmentId);
            try (ResultSet result = statement.executeQuery()) {
                List<EquipmentSpec> items = new ArrayList<>();
                while (result.next()) {
                    items.add(new EquipmentSpec(
                            result.getString("spec_key"),
                            result.getString("label"),
                            result.getString("unit"),
                            result.getString("spec_value"),
                            result.getInt("sort_order")));
                }
                return items;
            }
        }
    }

    /** 一次读出全部参数值，供 CSV 导出使用，避免每行再查一次数据库。 */
    public Map<Long, Map<String, String>> findAllValues() throws SQLException {
        String sql = "SELECT equipment_id, spec_key, spec_value FROM equipment_spec";
        try (Connection connection = connections.open();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            Map<Long, Map<String, String>> values = new LinkedHashMap<>();
            while (result.next()) {
                values.computeIfAbsent(result.getLong("equipment_id"), key -> new LinkedHashMap<>())
                        .put(result.getString("spec_key"), result.getString("spec_value"));
            }
            return values;
        }
    }

    /**
     * 用给定值整体替换一台器材的参数。调用方必须已开启事务并校验管理员权限。
     * 空值不写入，避免把“没登记”存成空字符串。
     */
    public static void replace(Connection connection, long equipmentId, Map<String, String> values)
            throws SQLException {
        try (PreparedStatement delete = connection.prepareStatement(
                "DELETE FROM equipment_spec WHERE equipment_id = ?")) {
            delete.setLong(1, equipmentId);
            delete.executeUpdate();
        }
        if (values == null || values.isEmpty()) {
            return;
        }
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO equipment_spec (equipment_id, spec_key, spec_value) VALUES (?, ?, ?)")) {
            for (Map.Entry<String, String> entry : values.entrySet()) {
                if (entry.getValue() == null || entry.getValue().isBlank()) {
                    continue;
                }
                insert.setLong(1, equipmentId);
                insert.setString(2, entry.getKey());
                insert.setString(3, entry.getValue().trim());
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }
}
