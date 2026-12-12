package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.stage.Window;

/**
 * 1 号模块的新增/编辑器材对话框。只负责收集输入与基础校验，
 * 真正的数据库写入由 {@link EquipmentService} 完成。
 */
final class EquipmentEditorDialog {

    private EquipmentEditorDialog() {
    }

    /** 弹出新增对话框；用户取消时返回 Optional.empty()。 */
    static Optional<EquipmentFormData> showForCreate(Window owner) {
        return show(owner, null);
    }

    /** 弹出编辑对话框，并用当前行预填表单。 */
    static Optional<EquipmentFormData> showForEdit(Window owner, Equipment equipment) {
        return show(owner, equipment);
    }

    private static Optional<EquipmentFormData> show(Window owner, Equipment equipment) {
        boolean editing = equipment != null;
        Dialog<EquipmentFormData> dialog = new Dialog<>();
        dialog.setTitle(editing ? "编辑器材" : "新增器材");
        dialog.setHeaderText(editing
                ? "修改 " + equipment.assetCode() + " 的信息。保存后列表会自动刷新。"
                : "填写器材信息。带 * 的字段为必填项。");
        if (owner != null) {
            dialog.initOwner(owner);
        }

        ButtonType saveType = new ButtonType(editing ? "保存修改" : "新增", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(saveType, ButtonType.CANCEL);

        TextField assetCodeField = new TextField(editing ? equipment.assetCode() : "");
        assetCodeField.setPromptText("例如 CAM-03");
        TextField nameField = new TextField(editing ? equipment.name() : "");
        nameField.setPromptText("器材名称");
        TextField brandField = new TextField(editing ? equipment.brand() : "");
        TextField modelCodeField = new TextField(editing ? equipment.modelCode() : "");
        modelCodeField.setPromptText("设备型号");

        ComboBox<CategoryOption> categoryBox = new ComboBox<>();
        List<CategoryOption> categories = new ArrayList<>();
        for (String code : EquipmentService.categoryCodes()) {
            categories.add(new CategoryOption(code, EquipmentService.categoryLabel(code)));
        }
        if (editing && !equipment.category().isBlank()
                && categories.stream().noneMatch(option -> option.code().equals(equipment.category()))) {
            categories.add(new CategoryOption(equipment.category(), equipment.category()));
        }
        categoryBox.getItems().setAll(categories);
        categoryBox.setMaxWidth(Double.MAX_VALUE);

        ComboBox<StatusOption> statusBox = new ComboBox<>();
        statusBox.getItems().setAll(
                new StatusOption(EquipmentStatus.AVAILABLE),
                new StatusOption(EquipmentStatus.MAINTENANCE),
                new StatusOption(EquipmentStatus.RETIRED));
        statusBox.setMaxWidth(Double.MAX_VALUE);

        TextArea notesArea = new TextArea(editing ? equipment.notes() : "");
        notesArea.setPromptText("选填，最多 1000 个字符");
        notesArea.setPrefRowCount(3);
        notesArea.setWrapText(true);

        if (editing) {
            categories.stream()
                    .filter(option -> option.code().equals(equipment.category()))
                    .findFirst()
                    .ifPresent(categoryBox.getSelectionModel()::select);
            statusBox.getItems().stream()
                    .filter(option -> option.status() == equipment.status())
                    .findFirst()
                    .ifPresent(statusBox.getSelectionModel()::select);
        } else {
            categoryBox.getSelectionModel().selectFirst();
            statusBox.getSelectionModel().selectFirst();
        }

        Label errorLabel = new Label();
        errorLabel.setStyle("-fx-text-fill: #b91c1c;");
        errorLabel.setWrapText(true);
        errorLabel.setMaxWidth(420);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPadding(new Insets(4, 4, 4, 4));
        ColumnConstraints labelColumn = new ColumnConstraints();
        labelColumn.setMinWidth(92);
        labelColumn.setPrefWidth(92);
        ColumnConstraints fieldColumn = new ColumnConstraints();
        fieldColumn.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(labelColumn, fieldColumn);
        int row = 0;
        grid.addRow(row++, new Label("器材编号 *"), assetCodeField);
        grid.addRow(row++, new Label("名称 *"), nameField);
        grid.addRow(row++, new Label("类别 *"), categoryBox);
        grid.addRow(row++, new Label("型号 *"), modelCodeField);
        grid.addRow(row++, new Label("状态 *"), statusBox);
        grid.add(new Label("品牌"), 0, row); grid.add(brandField, 1, row++);
        Label notesLabel = new Label("备注");
        grid.add(notesLabel, 0, row);
        grid.add(notesArea, 1, row++);
        GridPane.setValignment(notesLabel, VPos.TOP);
        GridPane.setMargin(notesLabel, new Insets(7, 0, 0, 0));
        grid.add(errorLabel, 0, row, 2, 1);
        GridPane.setMargin(errorLabel, new Insets(4, 0, 0, 0));
        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().setPrefWidth(500);

        dialog.setResultConverter(button -> {
            if (button != saveType) {
                return null;
            }
            return new EquipmentFormData(
                    assetCodeField.getText(),
                    nameField.getText(),
                    categoryBox.getValue() == null ? "" : categoryBox.getValue().code(),
                    modelCodeField.getText(),
                    statusBox.getValue() == null ? null : statusBox.getValue().status(),
                    notesArea.getText(), brandField.getText());
        });

        Button saveButton = (Button) dialog.getDialogPane().lookupButton(saveType);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            String error = validate(
                    assetCodeField.getText(), nameField.getText(),
                    categoryBox.getValue(), modelCodeField.getText(),
                    statusBox.getValue(), notesArea.getText(), brandField.getText());
            if (error != null) {
                errorLabel.setText(error);
                event.consume();
            }
        });

        dialog.setOnShown(event -> assetCodeField.requestFocus());
        return dialog.showAndWait();
    }

    /** 返回第一个错误提示；全部合法时返回 null。 */
    private static String validate(String assetCode, String name, CategoryOption category,
                                   String modelCode, StatusOption status, String notes, String brand) {
        try {
            EquipmentService.requireText(assetCode, "器材编号", EquipmentService.MAX_ASSET_CODE_LENGTH);
            EquipmentService.requireText(name, "名称", EquipmentService.MAX_NAME_LENGTH);
            if (category == null || category.code().isBlank()) {
                return "请选择类别。";
            }
            EquipmentService.requireText(modelCode, "型号", EquipmentService.MAX_MODEL_CODE_LENGTH);
            if (status == null) {
                return "请选择状态。";
            }
            EquipmentService.optionalText(brand, "品牌", 64);
            EquipmentService.optionalText(notes, "备注", EquipmentService.MAX_NOTES_LENGTH);
            return null;
        } catch (IllegalArgumentException exception) {
            return exception.getMessage();
        }
    }

    /** 对话框提交的表单数据，字段仍可能带首尾空白，由 Service 统一清洗。 */
    record EquipmentFormData(String assetCode, String name, String category,
                             String modelCode, EquipmentStatus status, String notes, String brand) {
    }

    private record CategoryOption(String code, String label) {
        @Override
        public String toString() {
            return label + "（" + code + "）";
        }
    }

    private record StatusOption(EquipmentStatus status) {
        @Override
        public String toString() {
            return EquipmentService.statusLabel(status);
        }
    }
}
