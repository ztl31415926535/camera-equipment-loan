package cn.edu.camera.equipment;

import cn.edu.camera.common.Database;
import cn.edu.camera.model.EquipmentStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * equipment 表的 SQL 读写。界面状态与业务校验放在 Service/Controller。
 * 所有条件都用 PreparedStatement 绑定，关键词中的 LIKE 通配符会被转义。
 */
public final class EquipmentRepository {
    @FunctionalInterface public interface Connections { Connection open() throws SQLException; }
    private final String username;
    private final Connections connections;
    public EquipmentRepository() { this(null,Database::openConnection); }
    public EquipmentRepository(String username, Connections connections) { this.username=username;this.connections=connections; }
    private String actor() { return username==null?cn.edu.camera.auth.UserSession.current().username():username; }
    private Connection open() throws SQLException {
        Connection c=connections.open();
        try { cn.edu.camera.auth.AuthService.requireRole(c,actor(),"ADMIN");return c; }
        catch(SQLException|RuntimeException e) { c.close();throw e; }
    }


    private static final String SELECT_COLUMNS = """
            SELECT id, asset_code, name, category, model_code, status, notes, created_at, brand
            FROM equipment
            """;

    private static final String KEYWORD_CONDITION =
            "(asset_code LIKE ? OR name LIKE ? OR category LIKE ?"
                    + " OR model_code LIKE ? OR COALESCE(notes, '') LIKE ?)";

    private static final String ORDER_BY = " ORDER BY asset_code ASC, id ASC";

    private static final String INSERT_SQL = """
            INSERT INTO equipment (asset_code, name, category, model_code, status, notes, brand)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String UPDATE_SQL = """
            UPDATE equipment
            SET asset_code = ?, name = ?, category = ?, model_code = ?, status = ?, notes = ?, brand = COALESCE(?, brand)
            WHERE id = ?
            """;

    private static final String DELETE_SQL = "DELETE FROM equipment WHERE id = ?";

    /** 按可选关键词与状态读取器材；两个参数为 null 或空白时表示不限制。 */
    public List<Equipment> find(String keyword, EquipmentStatus status) throws SQLException {
        String normalizedKeyword = keyword == null ? "" : keyword.trim();
        List<String> conditions = new ArrayList<>();
        List<String> parameters = new ArrayList<>();

        if (!normalizedKeyword.isEmpty()) {
            conditions.add(KEYWORD_CONDITION);
            String pattern = likePattern(normalizedKeyword);
            for (int i = 0; i < 5; i++) {
                parameters.add(pattern);
            }
        }
        if (status != null) {
            conditions.add("status = ?");
            parameters.add(status.name());
        }

        StringBuilder sql = new StringBuilder(SELECT_COLUMNS);
        if (!conditions.isEmpty()) {
            sql.append(" WHERE ").append(String.join(" AND ", conditions));
        }
        sql.append(ORDER_BY);

        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            for (int i = 0; i < parameters.size(); i++) {
                statement.setString(i + 1, parameters.get(i));
            }
            try (ResultSet result = statement.executeQuery()) {
                List<Equipment> items = new ArrayList<>();
                while (result.next()) {
                    items.add(mapRow(result));
                }
                return items;
            }
        }
    }

    /** 读取全部器材，等价于 find(null, null)。 */
    public List<Equipment> findAll() throws SQLException {
        return find(null, null);
    }

    /** 新增器材（不写参数），返回数据库生成的主键。 */
    public long insert(Equipment equipment) throws SQLException {
        return insertWithSpecs(equipment, null);
    }

    /** 新增器材并写入参数；specs 为 null 时只写器材本身。 */
    public long insertWithSpecs(Equipment equipment, Map<String, String> specs) throws SQLException {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                long id = insert(connection, equipment);
                if (specs != null) {
                    EquipmentSpecRepository.replace(connection, id, specs);
                }
                connection.commit();
                return id;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private static long insert(Connection connection, Equipment equipment) throws SQLException {
        if (equipment.status() == EquipmentStatus.MAINTENANCE) {
            throw new IllegalArgumentException("新增器材不能直接设为“维修中”。请先以“正常”状态新增，再编辑该器材并填写故障原因送修。");
        }
        try (PreparedStatement statement = connection.prepareStatement(
                INSERT_SQL, Statement.RETURN_GENERATED_KEYS)) {
            bindEditableFields(statement, equipment);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("新增器材成功，但数据库没有返回主键。");
                }
                return keys.getLong(1);
            }
        }
    }

    /** 按主键修改器材；记录不存在时抛出 SQLException，避免界面误报成功。 */
    public void update(Equipment equipment) throws SQLException {
        updateWithSpecs(equipment, null);
    }

    /**
     * 兼容旧调用：旧版本以备注作为故障原因；转为维修中时沿用，界面走显式传入原因的重载。
     * specs 为 null 时保留现有参数，非 null 时整体替换。
     */
    public void updateWithSpecs(Equipment equipment, Map<String, String> specs) throws SQLException {
        updateWithSpecs(equipment, specs, equipment.notes());
    }

    /**
     * 修改器材；转为维修中时必须在同一事务里登记故障记录并处理受影响的预约。
     * faultReason 只在状态从非维修中变为维修中时使用。
     */
    public void updateWithSpecs(Equipment equipment, Map<String, String> specs, String faultReason) throws SQLException {
        try(Connection c=open()) {
            c.setAutoCommit(false);
            try {
                var faults=new cn.edu.camera.replacement.ReplacementRepository();
                var previous=faults.lockEquipment(c,equipment.id());
                if (equipment.status()!=previous.status()) {
                    if(equipment.status()==EquipmentStatus.RETIRED || (previous.status()==EquipmentStatus.MAINTENANCE && equipment.status()==EquipmentStatus.AVAILABLE)) {
                        try(var q=c.prepareStatement("SELECT id FROM reservation WHERE equipment_id=? AND status IN ('APPROVED','CHECKED_OUT','REPLACEMENT_REQUIRED') LIMIT 1 FOR UPDATE")) {
                            q.setLong(1,equipment.id());try(var r=q.executeQuery()) {
                                if(r.next()) throw new IllegalArgumentException("请先处理该器材未完成的借用或换机，再恢复正常或退役。");
                            }
                        }
                    }
                    if(equipment.status()==EquipmentStatus.MAINTENANCE) {
                        if(previous.status()==EquipmentStatus.RETIRED) {
                            throw new IllegalArgumentException("已退役的器材不能直接转为“维修中”，请先恢复为“正常”并确认无未完成借用。");
                        }
                        String reason=faultReason==null?"":faultReason.trim();
                        if(reason.isEmpty()) throw new IllegalArgumentException("转为“维修中”必须填写具体的故障原因。");
                        if(reason.length()>1000) throw new IllegalArgumentException("故障原因不能超过 1000 个字符。");
                        long operator=cn.edu.camera.auth.AuthService.requireRole(c,actor(),"ADMIN");
                        faults.reportFaultLocked(c,equipment.id(),operator,reason);
                    }
                }
                try(var q=c.prepareStatement(UPDATE_SQL)) {
                    bindEditableFields(q,equipment);q.setLong(8,equipment.id());q.executeUpdate();
                }
                if (specs != null) {
                    EquipmentSpecRepository.replace(c, equipment.id(), specs);
                }
                c.commit();
            } catch(SQLException|RuntimeException e) { c.rollback();throw e; }
        }
    }

    /**
     * CSV 导入：整批放在一个事务里，任何一行失败都会整体回滚，避免“导入一半”的中间状态。
     * 调用前由 Service 去重并校验，因此这里遇到重复编号会直接抛出 1062。
     */
    public int importAll(List<Equipment> items, Map<String, Map<String, String>> specsByAssetCode)
            throws SQLException {
        if (items.isEmpty()) {
            return 0;
        }
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                for (Equipment equipment : items) {
                    long id = insert(connection, equipment);
                    EquipmentSpecRepository.replace(connection, id,
                            specsByAssetCode.getOrDefault(equipment.assetCode(), Map.of()));
                }
                connection.commit();
                return items.size();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    /** 按主键删除器材；有预约或换机记录时由数据库外键拒绝。 */
    public void delete(long id) throws SQLException {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(DELETE_SQL)) {
            statement.setLong(1, id);
            if (statement.executeUpdate() == 0) {
                throw new SQLException("器材不存在或已被其他操作删除，请刷新后重试。");
            }
        }
    }

    private static void bindEditableFields(PreparedStatement statement, Equipment equipment)
            throws SQLException {
        statement.setString(1, equipment.assetCode());
        statement.setString(2, equipment.name());
        statement.setString(3, equipment.category());
        statement.setString(4, equipment.modelCode());
        statement.setString(5, equipment.status().name());
        statement.setString(6, equipment.notes());
        statement.setString(7, equipment.brand());
    }

    private static Equipment mapRow(ResultSet result) throws SQLException {
        return new Equipment(
                result.getLong("id"),
                result.getString("asset_code"),
                result.getString("name"),
                result.getString("category"),
                result.getString("model_code"),
                EquipmentStatus.valueOf(result.getString("status").trim().toUpperCase(Locale.ROOT)),
                result.getString("notes"),
                result.getTimestamp("created_at").toLocalDateTime(), result.getString("brand"));
    }

    /** 将用户输入转成 LIKE 模式，转义 %、_ 和反斜杠，避免把输入当通配符。 */
    static String likePattern(String keyword) {
        String escaped = keyword
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
