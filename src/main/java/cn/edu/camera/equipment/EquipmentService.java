package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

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
    static final int MAX_FAULT_REASON_LENGTH = 1000;
    static final int MAX_SPEC_VALUE_LENGTH = 128;

    private static final DateTimeFormatter CREATED_AT_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final EquipmentRepository repository;
    private final EquipmentSpecRepository specRepository;

    public EquipmentService() {
        this(new EquipmentRepository(), new EquipmentSpecRepository());
    }

    public EquipmentService(String username) {
        this(new EquipmentRepository(username, cn.edu.camera.common.Database::openConnection),
                new EquipmentSpecRepository());
    }

    public EquipmentService(EquipmentRepository repository) {
        this(repository, new EquipmentSpecRepository());
    }

    public EquipmentService(EquipmentRepository repository, EquipmentSpecRepository specRepository) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.specRepository = Objects.requireNonNull(specRepository, "specRepository");
    }

    public List<Equipment> loadEquipment(String keyword, EquipmentStatus status) throws SQLException {
        return repository.find(keyword, status);
    }

    /** 参数定义；CSV 模板和编辑弹窗都用它决定参数列。 */
    public List<SpecDefinition> specDefinitions() throws SQLException {
        return specRepository.definitions();
    }

    /** 某台器材的参数值，供详情窗口使用；没有值时返回空列表。 */
    public List<EquipmentSpec> loadSpecs(long equipmentId) throws SQLException {
        return specRepository.findFor(equipmentId);
    }

    /** 一次读出全部参数，供 CSV 导出。 */
    public Map<Long, Map<String, String>> loadAllSpecs() throws SQLException {
        return specRepository.findAllValues();
    }

    /** 新增器材，返回数据库生成的主键；字段校验失败抛 IllegalArgumentException。 */
    public long create(String assetCode, String name, String category, String modelCode,
                       EquipmentStatus status, String notes, String... brands) throws SQLException {
        return createWithSpecs(assetCode, name, category, modelCode, status, notes, null, brands);
    }

    /** 新增器材并保存参数；specs 为 null 时只写器材本身。 */
    public long createWithSpecs(String assetCode, String name, String category, String modelCode,
                                EquipmentStatus status, String notes, Map<String, String> specs,
                                String... brands) throws SQLException {
        String code = requireText(assetCode, "器材编号", MAX_ASSET_CODE_LENGTH);
        String equipmentName = requireText(name, "名称", MAX_NAME_LENGTH);
        String equipmentCategory = requireText(category, "类别", MAX_CATEGORY_LENGTH);
        String model = requireText(modelCode, "型号", MAX_MODEL_CODE_LENGTH);
        String note = optionalText(notes, "备注", MAX_NOTES_LENGTH);
        EquipmentStatus equipmentStatus = requireStatus(status);
        if (equipmentStatus == EquipmentStatus.MAINTENANCE) {
            throw new IllegalArgumentException("新增器材不能直接设为“维修中”。请先以“正常”状态新增，再编辑该器材并填写故障原因送修。");
        }
        String brand = optionalText(brands.length == 0 ? "" : brands[0], "品牌", 64);
        Map<String, String> values = normalizeSpecs(equipmentCategory, specs);

        return repository.insertWithSpecs(new Equipment(
                0L, code, equipmentName, equipmentCategory, model, equipmentStatus, note, null, brand), values);
    }

    /** 修改器材；id 必须来自列表中的真实记录。 */
    public void update(long id, String assetCode, String name, String category, String modelCode,
                       EquipmentStatus status, String notes, String... brands) throws SQLException {
        updateWithSpecs(id, assetCode, name, category, modelCode, status, notes, null, brands);
    }

    /**
     * 修改器材；specs 为 null 时保留原参数，非 null 时整体替换。
     * 兼容旧调用：旧版本把备注当作故障原因，转为维修中时沿用这一约定；
     * 编辑器已改用独立的故障原因输入并调用 {@link #updateWithSpecsAndFault}。
     */
    public void updateWithSpecs(long id, String assetCode, String name, String category, String modelCode,
                                EquipmentStatus status, String notes, Map<String, String> specs,
                                String... brands) throws SQLException {
        updateWithSpecsAndFault(id, assetCode, name, category, modelCode, status, notes, specs, notes, brands);
    }

    /**
     * 修改器材并显式传入故障原因。只有从非维修中状态转为维修中时才需要原因，
     * 由仓储在同一事务里登记 fault_report 并处理受影响的预约。
     */
    public void updateWithSpecsAndFault(long id, String assetCode, String name, String category, String modelCode,
                                        EquipmentStatus status, String notes, Map<String, String> specs,
                                        String faultReason, String... brands) throws SQLException {
        if (id <= 0) {
            throw new IllegalArgumentException("请先选择要修改的器材。");
        }
        String code = requireText(assetCode, "器材编号", MAX_ASSET_CODE_LENGTH);
        String equipmentName = requireText(name, "名称", MAX_NAME_LENGTH);
        String equipmentCategory = requireText(category, "类别", MAX_CATEGORY_LENGTH);
        String model = requireText(modelCode, "型号", MAX_MODEL_CODE_LENGTH);
        String note = optionalText(notes, "备注", MAX_NOTES_LENGTH);
        EquipmentStatus equipmentStatus = requireStatus(status);
        String brand = brands.length == 0 ? null : optionalText(brands[0], "品牌", 64);
        Map<String, String> values = specs == null ? null : normalizeSpecs(equipmentCategory, specs);
        String reason = optionalText(faultReason, "故障原因", MAX_FAULT_REASON_LENGTH);

        repository.updateWithSpecs(new Equipment(
                id, code, equipmentName, equipmentCategory, model, equipmentStatus, note, null, brand), values, reason);
    }

    /** 删除器材；已被预约、换机、故障或报障记录引用时由数据库拒绝，界面提示实际可处理方式。 */
    public void delete(long id) throws SQLException {
        if (id <= 0) {
            throw new IllegalArgumentException("请先选择要删除的器材。");
        }
        repository.delete(id);
    }

    /** 导出当前列表（含参数列），文件为 UTF-8 BOM。 */
    public void exportCsv(Path file, List<Equipment> items) throws SQLException, IOException {
        List<SpecDefinition> definitions = specDefinitions();
        EquipmentCsv.write(file, items, loadAllSpecs(), EquipmentCsv.header(definitions));
    }

    /** 导出空白模板：只有表头，避免示例行被误导入。 */
    public void writeCsvTemplate(Path file) throws SQLException, IOException {
        EquipmentCsv.writeTemplate(file, EquipmentCsv.header(specDefinitions()));
    }

    /**
     * 导入 CSV。第一版只新增：已存在的编号跳过并在结果中说明行号；其余行在一个事务里写入。
     * 表头必须是模板中的中文/英文列名；参数列按类别自动匹配，未知列忽略。
     */
    public ImportResult importCsv(Path file) throws SQLException, IOException {
        EquipmentCsv.CsvFile csv = EquipmentCsv.read(file);
        List<SpecDefinition> definitions = specDefinitions();
        Set<String> existing = new HashSet<>();
        for (Equipment equipment : repository.findAll()) {
            existing.add(equipment.assetCode());
        }

        List<Equipment> accepted = new ArrayList<>();
        Map<String, Map<String, String>> specsByCode = new LinkedHashMap<>();
        List<String> skipped = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (EquipmentCsv.Row row : csv.rows()) {
            try {
                String code = requireText(row.get("asset_code"), "器材编号", MAX_ASSET_CODE_LENGTH);
                if (existing.contains(code) || !seen.add(code)) {
                    skipped.add("第 " + row.lineNumber() + " 行：编号 " + code + " 已存在，已跳过。");
                    continue;
                }
                String category = normalizeCategory(row.get("category"));
                String name = requireText(row.get("name"), "名称", MAX_NAME_LENGTH);
                String model = requireText(row.get("model_code"), "型号", MAX_MODEL_CODE_LENGTH);
                String brand = optionalText(row.get("brand"), "品牌", 64);
                String notes = optionalText(row.get("notes"), "备注", MAX_NOTES_LENGTH);
                EquipmentStatus status = parseStatus(row.get("status"));
                if (status == EquipmentStatus.MAINTENANCE) {
                    throw new IllegalArgumentException("CSV 导入不能直接设为“维修中”。请先导入为“正常”，再在编辑中填写故障原因送修。");
                }
                accepted.add(new Equipment(0L, code, name, category, model, status, notes, null, brand));
                specsByCode.put(code, validateSpecs(category, row.values(), definitions));
            } catch (IllegalArgumentException exception) {
                skipped.add("第 " + row.lineNumber() + " 行：" + exception.getMessage());
            }
        }

        int imported = repository.importAll(accepted, specsByCode);
        return new ImportResult(imported, skipped);
    }

    public record ImportResult(int imported, List<String> skipped) {
        public ImportResult {
            skipped = List.copyOf(skipped);
        }

        public String summary() {
            if (skipped.isEmpty()) {
                return "成功导入 " + imported + " 件器材。";
            }
            return "成功导入 " + imported + " 件器材，跳过 " + skipped.size() + " 行。";
        }
    }

    /** 类别可填代码，也可填界面上的中文名；写库统一用代码。 */
    static String normalizeCategory(String raw) {
        String text = requireText(raw, "类别", MAX_CATEGORY_LENGTH);
        for (String code : categoryCodes()) {
            if (code.equalsIgnoreCase(text)) {
                return code;
            }
        }
        return switch (text) {
            case "相机" -> "CAMERA";
            case "镜头" -> "LENS";
            case "三脚架" -> "TRIPOD";
            case "灯光" -> "LIGHT";
            case "录音设备", "音频" -> "AUDIO";
            case "配件" -> "ACCESSORY";
            default -> throw new IllegalArgumentException(
                    "无法识别类别“" + text + "”，请填写 CAMERA/LENS/TRIPOD/LIGHT/AUDIO/ACCESSORY 或对应中文名。");
        };
    }

    /** 状态允许留空（默认正常），也接受中文。 */
    static EquipmentStatus parseStatus(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            return EquipmentStatus.AVAILABLE;
        }
        return switch (text.toUpperCase(Locale.ROOT)) {
            case "AVAILABLE", "正常" -> EquipmentStatus.AVAILABLE;
            case "MAINTENANCE", "维修中" -> throw new IllegalArgumentException(
                    "CSV 导入不能直接设为“维修中”。请先导入为“正常”，再在编辑中填写故障原因送修。");
            case "RETIRED", "已退役" -> EquipmentStatus.RETIRED;
            default -> throw new IllegalArgumentException(
                    "无法识别状态“" + text + "”，请填写 AVAILABLE/RETIRED 或 正常/已退役。");
        };
    }

    private Map<String, String> normalizeSpecs(String category, Map<String, String> specs)
            throws SQLException {
        if (specs == null) {
            return null;
        }
        return validateSpecs(category, specs, specRepository.definitions());
    }

    /** 只保留该类别定义过的参数，去掉空值并检查长度。 */
    static Map<String, String> validateSpecs(String category, Map<String, String> specs,
                                             List<SpecDefinition> definitions) {
        Map<String, String> values = new LinkedHashMap<>();
        if (specs == null || specs.isEmpty()) {
            return values;
        }
        Map<String, SpecDefinition> byKey = new HashMap<>();
        for (SpecDefinition definition : definitions) {
            if (definition.category().equalsIgnoreCase(category)) {
                byKey.put(definition.key(), definition);
            }
        }
        for (Map.Entry<String, String> entry : specs.entrySet()) {
            SpecDefinition definition = byKey.get(entry.getKey());
            if (definition == null) {
                continue;
            }
            String value = optionalText(entry.getValue(), definition.label(), MAX_SPEC_VALUE_LENGTH);
            if (!value.isEmpty()) {
                values.put(definition.key(), value);
            }
        }
        return values;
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

    public static String brandLabel(String brand) {
        return brand == null || brand.isBlank() ? "未登记" : brand;
    }

    public static String formatCreatedAt(LocalDateTime createdAt) {
        return createdAt == null ? "" : CREATED_AT_FORMAT.format(createdAt);
    }
}
