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

    /** 管理员详情：带状态和入库时间。 */
    public static Node create(Equipment equipment, List<EquipmentSpec> specs, String error) {
        return build(equipment.assetCode(), equipment.name(), equipment.brand(), equipment.category(),
                equipment.modelCode(), EquipmentService.statusLabel(equipment.status()),
                equipment.createdAt(), equipment.notes(), specs, error);
    }

    /** 学生详情：预约目录只包含正常器材，因此状态固定显示“正常”，不显示入库时间。 */
    public static Node create(EquipmentOption option, List<EquipmentSpec> specs, String error) {
        return build(option.assetCode(), option.name(), option.brand(), option.category(),
                option.model(), EquipmentService.statusLabel(EquipmentStatus.AVAILABLE),
                null, option.notes(), specs, error);
    }

    private static Node build(String assetCode, String name, String brand, String category,
                              String model, String status, LocalDateTime createdAt, String notes,
                              List<EquipmentSpec> specs, String error) {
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
            Label message = new Label("暂无参数记录。请确认已执行 database/007_equipment_catalog.sql。");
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
