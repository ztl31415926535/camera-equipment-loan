package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 器材模块的业务入口：列表查询、显示文案与器材增删改的业务校验。
 * 数据库访问统一交给 {@link EquipmentRepository}，界面只与本类交互。
 */
public final class EquipmentService {

    static final int MAX_ASSET_CODE_LENGTH = 32;
    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_CATEGORY_LENGTH = 32;
    static final int MAX_MODEL_CODE_LENGTH = 64;
    static final int MAX_NOTES_LENGTH = 1000;

    private static final DateTimeFormatter CREATED_AT_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final EquipmentRepository repository;

    public EquipmentService() {
        this(new EquipmentRepository());
    }

    public EquipmentService(String username) { this(new EquipmentRepository(username, cn.edu.camera.common.Database::openConnection)); }

    public EquipmentService(EquipmentRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    public List<Equipment> loadEquipment(String keyword, EquipmentStatus status) throws SQLException {
        return repository.find(keyword, status);
    }

    /** 新增器材，返回数据库生成的主键；字段校验失败抛 IllegalArgumentException。 */
    public long create(String assetCode, String name, String category, String modelCode,
                       EquipmentStatus status, String notes, String... brands) throws SQLException {
        String code = requireText(assetCode, "器材编号", MAX_ASSET_CODE_LENGTH);
        String equipmentName = requireText(name, "名称", MAX_NAME_LENGTH);
        String equipmentCategory = requireText(category, "类别", MAX_CATEGORY_LENGTH);
        String model = requireText(modelCode, "型号", MAX_MODEL_CODE_LENGTH);
        String note = optionalText(notes, "备注", MAX_NOTES_LENGTH);
        EquipmentStatus equipmentStatus = requireStatus(status);

        return repository.insert(new Equipment(
                0L, code, equipmentName, equipmentCategory, model, equipmentStatus, note, null, optionalText(brands.length == 0 ? "" : brands[0], "品牌", 64)));
    }

    /** 修改器材；id 必须来自列表中的真实记录。 */
    public void update(long id, String assetCode, String name, String category, String modelCode,
                       EquipmentStatus status, String notes, String... brands) throws SQLException {
        if (id <= 0) {
            throw new IllegalArgumentException("请先选择要修改的器材。");
        }
        String code = requireText(assetCode, "器材编号", MAX_ASSET_CODE_LENGTH);
        String equipmentName = requireText(name, "名称", MAX_NAME_LENGTH);
        String equipmentCategory = requireText(category, "类别", MAX_CATEGORY_LENGTH);
        String model = requireText(modelCode, "型号", MAX_MODEL_CODE_LENGTH);
        String note = optionalText(notes, "备注", MAX_NOTES_LENGTH);
        EquipmentStatus equipmentStatus = requireStatus(status);

        repository.update(new Equipment(
                id, code, equipmentName, equipmentCategory, model, equipmentStatus, note, null, brands.length == 0 ? null : optionalText(brands[0], "品牌", 64)));
    }

    /** 删除器材；已被预约或换机记录引用时由数据库拒绝，界面会给出提示。 */
    public void delete(long id) throws SQLException {
        if (id <= 0) {
            throw new IllegalArgumentException("请先选择要删除的器材。");
        }
        repository.delete(id);
    }

    /** 必填文本：去掉首尾空白后不能为空，也不能超过数据库列长度。 */
    static String requireText(String value, String label, int maxLength) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(label + "不能为空。");
        }
        return checkLength(trimmed, label, maxLength);
    }

    /** 可选文本：允许留空，但去掉首尾空白后不能超过数据库列长度。 */
    static String optionalText(String value, String label, int maxLength) {
        String trimmed = value == null ? "" : value.trim();
        return checkLength(trimmed, label, maxLength);
    }

    private static String checkLength(String value, String label, int maxLength) {
        if (value.length() > maxLength) {
            throw new IllegalArgumentException(label + "不能超过 " + maxLength + " 个字符。");
        }
        return value;
    }

    private static EquipmentStatus requireStatus(EquipmentStatus status) {
        if (status == null) {
            throw new IllegalArgumentException("请选择器材状态。");
        }
        return status;
    }

    /** 将数据库中的类别代码显示为中文；未知类别保留原值，便于发现新数据。 */
    public static String categoryLabel(String category) {
        if (category == null || category.isBlank()) {
            return "未分类";
        }
        String trimmed = category.trim();
        return switch (trimmed.toUpperCase(Locale.ROOT)) {
            case "CAMERA" -> "相机";
            case "LENS" -> "镜头";
            case "TRIPOD" -> "三脚架";
            case "LIGHT" -> "灯光";
            case "AUDIO" -> "录音设备";
            case "ACCESSORY" -> "配件";
            default -> trimmed;
        };
    }

    /** 已知类别代码，供新增/编辑对话框下拉选择。 */
    public static List<String> categoryCodes() {
        return List.of("CAMERA", "LENS", "TRIPOD", "LIGHT", "AUDIO", "ACCESSORY");
    }

    public static String statusLabel(EquipmentStatus status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case AVAILABLE -> "正常";
            case MAINTENANCE -> "维修中";
            case RETIRED -> "已退役";
        };
    }

    public static String formatCreatedAt(LocalDateTime createdAt) {
        return createdAt == null ? "" : CREATED_AT_FORMAT.format(createdAt);
    }
}
