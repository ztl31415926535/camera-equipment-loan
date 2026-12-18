package cn.edu.camera.replacement;

import cn.edu.camera.equipment.Equipment;
import cn.edu.camera.equipment.EquipmentFilter;
import cn.edu.camera.equipment.EquipmentService;
import cn.edu.camera.model.EquipmentStatus;
import java.util.List;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** Read-only, searchable equipment picker for the fault form. */
final class FaultEquipmentPicker {
    private record Option(String value, String label) {
        @Override public String toString() { return label; }
    }

    private final List<Equipment> equipment;
    private final ComboBox<Option> category = new ComboBox<>();
    private final ComboBox<Option> brand = new ComboBox<>();
    private final ComboBox<Option> model = new ComboBox<>();
    private final TextField keyword = new TextField();
    private final TableView<Equipment> table = new TableView<>();
    private final Label resultCount = new Label();
    private boolean updatingFilters;

    FaultEquipmentPicker(List<Equipment> equipment, long selectedId) {
        this.equipment = equipment.stream().filter(item -> item.status() != EquipmentStatus.RETIRED).toList();
        category.setId("faultPickerCategory");
        brand.setId("faultPickerBrand");
        model.setId("faultPickerModel");
        keyword.setId("faultPickerKeyword");
        table.setId("faultPickerTable");
        resultCount.getStyleClass().add("muted");
        keyword.setPromptText("输入资产编号、名称或型号");
        keyword.setAccessibleText("搜索故障器材");
        category.setAccessibleText("按类别筛选");
        brand.setAccessibleText("按品牌筛选");
        model.setAccessibleText("按型号筛选");
        category.setPrefWidth(138);
        brand.setPrefWidth(138);
        model.setPrefWidth(160);
        HBox.setHgrow(keyword, Priority.ALWAYS);

        table.setPlaceholder(new Label("没有符合筛选条件的器材。"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setPrefHeight(350);
        table.getColumns().addAll(List.of(
                column("资产编号", 98, Equipment::assetCode),
                column("器材名称", 212, Equipment::name),
                column("类别", 78, item -> EquipmentService.categoryLabel(item.category())),
                column("品牌", 98, item -> EquipmentService.brandLabel(item.brand())),
                column("型号", 150, Equipment::modelCode),
                column("状态", 82, item -> EquipmentService.statusLabel(item.status()))));

        updateOptions(category, "全部类别", EquipmentFilter.categories(this.equipment), EquipmentService::categoryLabel);
        category.valueProperty().addListener((obs, old, current) -> rebuildOptions());
        brand.valueProperty().addListener((obs, old, current) -> rebuildOptions());
        model.valueProperty().addListener((obs, old, current) -> filter());
        keyword.textProperty().addListener((obs, old, current) -> filter());
        rebuildOptions();
        table.getItems().stream().filter(item -> item.id() == selectedId).findFirst().ifPresent(item -> {
            table.getSelectionModel().select(item);
            table.scrollTo(item);
        });
    }

    Dialog<Equipment> createDialog(Window owner) {
        var reset = new Button("重置");
        reset.getStyleClass().add("ghost");
        reset.setOnAction(event -> {
            updatingFilters = true;
            category.getSelectionModel().selectFirst();
            brand.getSelectionModel().selectFirst();
            model.getSelectionModel().selectFirst();
            keyword.clear();
            updatingFilters = false;
            rebuildOptions();
        });
        var filters = new HBox(10, category, brand, model, keyword, reset);
        filters.setAlignment(Pos.CENTER_LEFT);
        var content = new VBox(10, filters, table, resultCount);
        VBox.setVgrow(table, Priority.ALWAYS);

        var dialog = new Dialog<Equipment>();
        if (owner != null) dialog.initOwner(owner);
        dialog.setTitle("选择故障器材");
        dialog.setHeaderText("选择要登记的器材");
        dialog.setResizable(true);
        var pane = dialog.getDialogPane();
        pane.setPrefWidth(owner == null ? 860 : Math.min(860, Math.max(720, owner.getWidth() - 36)));
        pane.getStylesheets().add(FaultEquipmentPicker.class.getResource("/styles/app.css").toExternalForm());
        var select = new ButtonType("选用器材", ButtonBar.ButtonData.OK_DONE);
        pane.getButtonTypes().addAll(select, ButtonType.CANCEL);
        pane.setContent(content);
        var button = (Button) pane.lookupButton(select);
        button.setId("faultPickerConfirm");
        button.getStyleClass().add("primary");
        button.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        dialog.setResultConverter(type -> type == select ? table.getSelectionModel().getSelectedItem() : null);
        table.setRowFactory(view -> {
            var row = new TableRow<Equipment>();
            row.setOnMouseClicked(event -> {
                if (!row.isEmpty() && event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                    table.getSelectionModel().select(row.getItem());
                    button.fire();
                }
            });
            return row;
        });
        return dialog;
    }

    private void rebuildOptions() {
        if (updatingFilters) return;
        updatingFilters = true;
        String chosenCategory = value(category);
        updateOptions(brand, "全部品牌", EquipmentFilter.brands(equipment, chosenCategory), Function.identity());
        updateOptions(model, "全部型号", EquipmentFilter.models(equipment, chosenCategory, value(brand)), Function.identity());
        updatingFilters = false;
        filter();
    }

    private void filter() {
        if (updatingFilters) return;
        var selected = table.getSelectionModel().getSelectedItem();
        var matches = EquipmentFilter.apply(equipment, keyword.getText(), null,
                value(category), value(brand), value(model));
        table.getSelectionModel().clearSelection();
        table.getItems().setAll(matches);
        if (selected != null) matches.stream().filter(item -> item.id() == selected.id())
                .findFirst().ifPresent(table.getSelectionModel()::select);
        resultCount.setText("共 " + matches.size() + " 件器材");
    }

    private static void updateOptions(ComboBox<Option> box, String all, List<String> values, Function<String, String> label) {
        String selected = value(box);
        box.getItems().setAll(new Option(null, all));
        values.forEach(value -> box.getItems().add(new Option(value, label.apply(value))));
        box.setValue(box.getItems().stream().filter(option -> java.util.Objects.equals(option.value(), selected))
                .findFirst().orElse(box.getItems().getFirst()));
    }

    private static String value(ComboBox<Option> box) {
        return box.getValue() == null ? null : box.getValue().value();
    }

    private static TableColumn<Equipment, String> column(String title, double width, Function<Equipment, String> value) {
        var column = new TableColumn<Equipment, String>(title);
        column.setMinWidth(Math.min(width, 76));
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }
}
