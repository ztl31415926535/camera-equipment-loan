package cn.edu.camera.equipment;

import cn.edu.camera.booking.EquipmentOption;
import cn.edu.camera.model.EquipmentStatus;
import java.time.LocalDateTime;
import java.util.List;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * 管理员双击和学生端“查看详情”共用的只读详情视图。
 * 参数来自 007 的 equipment_spec，按类别只显示适用项。
 */
public final class EquipmentDetailView {
    private static final String MUTED = "-fx-text-fill: #60758a;";
    private static final String VALUE = "-fx-text-fill: #172b3f; -fx-font-weight: bold;";
    private static final String SECTION = "-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #1b3b54;";
    private static final String ERROR = "-fx-text-fill: #b91c1c;";

    private EquipmentDetailView() {
    }

    /** 管理员详情：带状态和入库时间。保留旧调用，默认参数定义已初始化。 */
    public static Node create(Equipment equipment, List<EquipmentSpec> specs, String error) {
        return create(equipment, specs, error, true);
    }

    /**
     * 管理员详情。definitionsInitialized 为 false 时（007 未执行或参数定义为空），
     * 空参数文案会明确提示“参数定义尚未初始化”，而不是让用户误以为这件器材暂无参数。
     */
    public static Node create(Equipment equipment, List<EquipmentSpec> specs, String error,
                              boolean definitionsInitialized) {
        return build(equipment.assetCode(), equipment.name(), equipment.brand(), equipment.category(),
                equipment.modelCode(), EquipmentService.statusLabel(equipment.status()),
                equipment.createdAt(), equipment.notes(), specs, error, definitionsInitialized);
    }

    /** 学生详情：预约目录只包含正常器材，因此状态固定显示“正常”，不显示入库时间。 */
    public static Node create(EquipmentOption option, List<EquipmentSpec> specs, String error) {
        return create(option, specs, error, true);
    }

    /** 学生详情重载，参数定义是否初始化由调用方查询后传入。 */
    public static Node create(EquipmentOption option, List<EquipmentSpec> specs, String error,
                              boolean definitionsInitialized) {
        return build(option.assetCode(), option.name(), option.brand(), option.category(),
                option.model(), EquipmentService.statusLabel(EquipmentStatus.AVAILABLE),
                null, option.notes(), specs, error, definitionsInitialized);
    }

    private static Node build(String assetCode, String name, String brand, String category,
                              String model, String status, LocalDateTime createdAt, String notes,
                              List<EquipmentSpec> specs, String error, boolean definitionsInitialized) {
        VBox root = new VBox(12);
        root.setPadding(new Insets(2, 4, 4, 4));
        root.setPrefWidth(540);
        root.setMaxWidth(620);

        GridPane info = new GridPane();
        info.setHgap(14);
        info.setVgap(8);
        int row = 0;
        addInfoRow(info, row++, "资产编号", assetCode);
        addInfoRow(info, row++, "名称", name);
        addInfoRow(info, row++, "类别", EquipmentService.categoryLabel(category));
        addInfoRow(info, row++, "品牌", EquipmentService.brandLabel(brand));
        addInfoRow(info, row++, "型号", model);
        addInfoRow(info, row++, "状态", status);
        if (createdAt != null) {
            addInfoRow(info, row++, "入库时间", EquipmentService.formatCreatedAt(createdAt));
        }
        addInfoRow(info, row, "备注", notes == null || notes.isBlank() ? "暂无补充说明。" : notes);
        root.getChildren().add(info);

        root.getChildren().add(new Separator());
        Label section = new Label("技术参数");
        section.setStyle(SECTION);
        root.getChildren().add(section);

        if (error != null && !error.isBlank()) {
            Label message = new Label("参数读取失败：" + error);
            message.setStyle(ERROR);
            message.setWrapText(true);
            root.getChildren().add(message);
            return root;
        }
        if (specs == null || specs.isEmpty()) {
            Label message = new Label(emptySpecMessage(definitionsInitialized));
            message.setStyle(MUTED);
            message.setWrapText(true);
            root.getChildren().add(message);
            return root;
        }

        GridPane parameters = new GridPane();
        parameters.setHgap(18);
        parameters.setVgap(7);
        int specRow = 0;
        for (EquipmentSpec spec : specs) {
            Label label = new Label(spec.label());
            label.setStyle(MUTED);
            Label value = new Label(spec.displayValue());
            value.setStyle(VALUE);
            value.setWrapText(true);
            parameters.add(label, 0, specRow);
            parameters.add(value, 1, specRow);
            GridPane.setHgrow(value, Priority.ALWAYS);
            specRow++;
        }
        root.getChildren().add(parameters);
        return root;
    }

    /** 无参数记录时区分“确实暂无数据”与“007 参数定义尚未初始化”，便于单独测试。 */
    static String emptySpecMessage(boolean definitionsInitialized) {
        return definitionsInitialized
                ? "该器材暂无技术参数。如需补充，可由管理员编辑该器材。"
                : "参数定义尚未初始化。请先执行 database/007_equipment_catalog.sql，再查看或补充技术参数。";
    }

    /**
     * 把后台读取参数时的异常转换成能给用户看的说明；表不存在时明确指出 007 未执行。
     * 其它错误保留原始消息，避免把连接或权限问题误报成参数定义未初始化。
     */
    static String describeSpecError(Throwable exception) {
        if (exception == null) {
            return "未知错误";
        }
        String detail = exception.getMessage();
        if (detail == null || detail.isBlank()) {
            detail = exception.getClass().getSimpleName();
        }
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current instanceof java.sql.SQLException sqlException
                    && ("42S02".equals(sqlException.getSQLState())
                    || "42S22".equals(sqlException.getSQLState()))) {
                return "参数表尚未初始化。请先执行 database/007_equipment_catalog.sql。（" + detail + "）";
            }
            String message = current.getMessage();
            if (message == null) {
                continue;
            }
            String lower = message.toLowerCase(java.util.Locale.ROOT);
            boolean tableMissing = lower.contains("doesn't exist") || lower.contains("does not exist")
                    || lower.contains("no such table") || lower.contains("unknown table")
                    || message.contains("不存在");
            boolean aboutSpecs = lower.contains("equipment_spec") || message.contains("参数");
            if (tableMissing && aboutSpecs) {
                return "参数表尚未初始化。请先执行 database/007_equipment_catalog.sql。（" + detail + "）";
            }
            if (current instanceof java.sql.SQLException && tableMissing) {
                return "数据表尚未初始化。请先确认已执行 database/001_schema.sql 与 database/007_equipment_catalog.sql。（"
                        + detail + "）";
            }
        }
        return detail;
    }

    private static void addInfoRow(GridPane grid, int row, String labelText, String valueText) {
        Label label = new Label(labelText);
        label.setStyle(MUTED);
        Label value = new Label(valueText == null || valueText.isBlank() ? "未登记" : valueText);
        value.setStyle(VALUE);
        value.setWrapText(true);
        grid.add(label, 0, row);
        grid.add(value, 1, row);
        GridPane.setHgrow(value, Priority.ALWAYS);
    }
}
