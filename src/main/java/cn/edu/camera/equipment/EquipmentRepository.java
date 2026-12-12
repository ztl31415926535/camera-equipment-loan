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

    /** 新增器材，返回数据库生成的主键。 */
    public long insert(Equipment equipment) throws SQLException {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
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
                        if(equipment.notes().isBlank()) throw new IllegalArgumentException("请在备注中填写故障原因。");
                        long operator=cn.edu.camera.auth.AuthService.requireRole(c,actor(),"ADMIN");
                        faults.reportFaultLocked(c,equipment.id(),operator,equipment.notes());
                    }
                }
                try(var q=c.prepareStatement(UPDATE_SQL)) {
                    bindEditableFields(q,equipment);q.setLong(8,equipment.id());q.executeUpdate();
                }
                c.commit();
            } catch(SQLException|RuntimeException e) { c.rollback();throw e; }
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
