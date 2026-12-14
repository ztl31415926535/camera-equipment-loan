package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * 1 号模块的新增/编辑器材对话框。基础字段之外，按类别动态显示 007 定义的参数输入框；
 * 只负责收集输入与基础校验，真正的数据库写入由 {@link EquipmentService} 完成。
 */
final class EquipmentEditorDialog {

    private EquipmentEditorDialog() {
    }

    /** 弹出新增对话框；用户取消时返回 Optional.empty()。 */
    static Optional<EquipmentFormData> showForCreate(Window owner, EquipmentService service) {
        return show(owner, null, service);
    }

    /** 弹出编辑对话框，并用当前行和已有参数预填表单。 */
    static Optional<EquipmentFormData> showForEdit(Window owner, Equipment equipment, EquipmentService service) {
        return show(owner, equipment, service);
    }

    private static Optional<EquipmentFormData> show(Window owner, Equipment equipment, EquipmentService service) {
        boolean editing = equipment != null;
        SpecLoad load = loadSpecs(service, equipment);
        Dialog<EquipmentFormData> dialog = new Dialog<>();
        dialog.setTitle(editing ? "编辑器材" : "新增器材");
        dialog.setHeaderText(editing
                ? "修改 " + equipment.assetCode() + " 的信息。保存后列表会自动刷新。"
                : "填写器材信息。带 * 的字段为必填项，参数按类别显示。");
        if (owner != null) {
            dialog.initOwner(owner);
        }

        ButtonType saveType = new ButtonType(editing ? "保存修改" : "新增", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(saveType, ButtonType.CANCEL);
        dialog.getDialogPane().getStylesheets().add(
                EquipmentEditorDialog.class.getResource("/styles/app.css").toExternalForm());

        TextField assetCodeField = new TextField(editing ? equipment.assetCode() : "");
        assetCodeField.setId("assetCodeField");
        assetCodeField.setPromptText("例如 CAM-03");
        TextField nameField = new TextField(editing ? equipment.name() : "");
        nameField.setId("nameField");
        nameField.setPromptText("器材名称");
        TextField brandField = new TextField(editing ? equipment.brand() : "");
        brandField.setId("brandField");
        brandField.setPromptText("例如 Sony，留空显示未登记");
        TextField modelCodeField = new TextField(editing ? equipment.modelCode() : "");
        modelCodeField.setId("modelCodeField");
        modelCodeField.setPromptText("设备型号");

        ComboBox<CategoryOption> categoryBox = new ComboBox<>();
        categoryBox.setId("categoryBox");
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
        statusBox.setId("statusBox");
        statusBox.getItems().setAll(
                new StatusOption(EquipmentStatus.AVAILABLE),
                new StatusOption(EquipmentStatus.MAINTENANCE),
                new StatusOption(EquipmentStatus.RETIRED));
        statusBox.setMaxWidth(Double.MAX_VALUE);

        TextArea notesArea = new TextArea(editing ? equipment.notes() : "");
        notesArea.setId("notesArea");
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

        VBox specPanel = new VBox(8);
        Map<String, TextField> specFields = new LinkedHashMap<>();
        Runnable rebuildSpecs = () -> rebuildSpecs(specPanel, specFields, categoryBox.getValue(), load);
        categoryBox.valueProperty().addListener((observable, oldValue, newValue) -> rebuildSpecs.run());
        rebuildSpecs.run();

        Label errorLabel = new Label();
        errorLabel.setStyle("-fx-text-fill: #b91c1c;");
        errorLabel.setWrapText(true);
        errorLabel.setMaxWidth(440);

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
        grid.add(new Label("品牌"), 0, row);
        grid.add(brandField, 1, row++);
        Label notesLabel = new Label("备注");
        grid.add(notesLabel, 0, row);
        grid.add(notesArea, 1, row++);
        GridPane.setValignment(notesLabel, VPos.TOP);
        GridPane.setMargin(notesLabel, new Insets(7, 0, 0, 0));
        grid.add(new Separator(), 0, row++, 2, 1);
        Label specsTitle = new Label("技术参数");
        specsTitle.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #1b3b54;");
        grid.add(specsTitle, 0, row++, 2, 1);
        grid.add(specPanel, 0, row++, 2, 1);
        grid.add(errorLabel, 0, row, 2, 1);
        GridPane.setMargin(errorLabel, new Insets(4, 0, 0, 0));

        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportHeight(520);
        scroll.setPrefViewportWidth(500);
        dialog.getDialogPane().setContent(scroll);
        dialog.getDialogPane().setPrefWidth(560);

        dialog.setResultConverter(button -> {
            if (button != saveType) {
                return null;
            }
            Map<String, String> specs = load.error() == null ? collectSpecs(specFields) : null;
            return new EquipmentFormData(
                    assetCodeField.getText(),
                    nameField.getText(),
                    categoryBox.getValue() == null ? "" : categoryBox.getValue().code(),
                    modelCodeField.getText(),
                    statusBox.getValue() == null ? null : statusBox.getValue().status(),
                    notesArea.getText(), brandField.getText(), specs);
        });

        Button saveButton = (Button) dialog.getDialogPane().lookupButton(saveType);
        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            String error = validate(
                    assetCodeField.getText(), nameField.getText(),
                    categoryBox.getValue(), modelCodeField.getText(),
                    statusBox.getValue(), notesArea.getText(), brandField.getText(),
                    specFields, load.definitions());
            if (error != null) {
                errorLabel.setText(error);
                event.consume();
            }
        });

        dialog.setOnShown(event -> assetCodeField.requestFocus());
        return dialog.showAndWait();
    }

    private static SpecLoad loadSpecs(EquipmentService service, Equipment equipment) {
        try {
            List<SpecDefinition> definitions = service.specDefinitions();
            Map<String, String> values = Map.of();
            if (equipment != null) {
                Map<String, String> loaded = new LinkedHashMap<>();
                for (EquipmentSpec spec : service.loadSpecs(equipment.id())) {
                    loaded.put(spec.key(), spec.value());
                }
                values = loaded;
            }
            return new SpecLoad(definitions, values, null);
        } catch (Exception exception) {
            String message = exception.getMessage() == null
                    ? exception.getClass().getSimpleName() : exception.getMessage();
            return new SpecLoad(List.of(), Map.of(), message);
        }
    }

    private static void rebuildSpecs(VBox panel, Map<String, TextField> fields,
                                     CategoryOption category, SpecLoad load) {
        panel.getChildren().clear();
        fields.clear();
        if (load.error() != null) {
            Label message = new Label("参数定义读取失败：" + load.error() + "。保存时不会改动现有参数。");
            message.setStyle("-fx-text-fill: #b91c1c;");
            message.setWrapText(true);
            panel.getChildren().add(message);
            return;
        }
        String code = category == null ? "" : category.code();
        List<SpecDefinition> applicable = load.definitions().stream()
                .filter(definition -> definition.category().equalsIgnoreCase(code))
                .toList();
        if (applicable.isEmpty()) {
            Label message = new Label("该类别暂无参数定义，可先保存基础信息。");
            message.setStyle("-fx-text-fill: #60758a;");
            panel.getChildren().add(message);
            return;
        }
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        ColumnConstraints labelColumn = new ColumnConstraints();
        labelColumn.setMinWidth(122);
        labelColumn.setPrefWidth(122);
        ColumnConstraints fieldColumn = new ColumnConstraints();
        fieldColumn.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(labelColumn, fieldColumn);
        int row = 0;
        for (SpecDefinition definition : applicable) {
            TextField field = new TextField(load.values().getOrDefault(definition.key(), ""));
            field.setPromptText(definition.unit() == null || definition.unit().isBlank()
                    ? "选填" : "选填，单位 " + definition.unit());
            fields.put(definition.key(), field);
            grid.addRow(row++, new Label(definition.labelWithUnit()), field);
            GridPane.setHgrow(field, Priority.ALWAYS);
        }
        panel.getChildren().add(grid);
    }

    private static Map<String, String> collectSpecs(Map<String, TextField> fields) {
        Map<String, String> specs = new HashMap<>();
        fields.forEach((key, field) -> specs.put(key, field.getText()));
        return specs;
    }

    /** 返回第一个错误提示；全部合法时返回 null。 */
    private static String validate(String assetCode, String name, CategoryOption category,
                                   String modelCode, StatusOption status, String notes, String brand,
                                   Map<String, TextField> specFields, List<SpecDefinition> definitions) {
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
            for (Map.Entry<String, TextField> entry : specFields.entrySet()) {
                SpecDefinition definition = definitions.stream()
                        .filter(item -> item.category().equalsIgnoreCase(category.code())
                                && item.key().equals(entry.getKey()))
                        .findFirst()
                        .orElse(null);
                if (definition != null) {
                    EquipmentService.optionalText(entry.getValue().getText(), definition.label(),
                            EquipmentService.MAX_SPEC_VALUE_LENGTH);
                }
            }
            return null;
        } catch (IllegalArgumentException exception) {
            return exception.getMessage();
        }
    }

    /** 对话框提交的表单数据，字段仍可能带首尾空白，由 Service 统一清洗。 */
    record EquipmentFormData(String assetCode, String name, String category,
                             String modelCode, EquipmentStatus status, String notes, String brand,
                             Map<String, String> specs) {
        EquipmentFormData {
            specs = specs == null ? null : Map.copyOf(specs);
        }
    }

    private record SpecLoad(List<SpecDefinition> definitions, Map<String, String> values, String error) {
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
