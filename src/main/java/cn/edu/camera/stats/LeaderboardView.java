package cn.edu.camera.stats;

import java.util.List;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;

/**
 * 热门器材借阅榜：口径为实际领用次数（checked_out_at 非空），top10，
 * 同名同型号合并，按名称和型号排序；支持刷新与选中事件，供 2 号学生页直接嵌入。
 */
public final class LeaderboardView extends VBox {
    public record Row(int rank, StatisticsService.EquipmentRank equipment) {}

    private final ObservableList<Row> rows = FXCollections.observableArrayList();
    private final TableView<Row> table = new TableView<>(rows);
    private final Label empty = new Label("暂无借用记录。");

    public LeaderboardView() {
        getStyleClass().add("card");
        setSpacing(8);
        Label title = new Label("热门器材 TOP" + StatisticsService.TOP);
        title.getStyleClass().add("section-title");
        empty.getStyleClass().add("empty-hint");
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label(""));
        table.setPrefHeight(280);
        TableColumn<Row, String> rank = new TableColumn<>("排名");
        rank.setCellValueFactory(c -> new ReadOnlyStringWrapper(Integer.toString(c.getValue().rank())));
        TableColumn<Row, String> equipment = new TableColumn<>("器材");
        equipment.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().equipment().name() + (c.getValue().equipment().equipmentId() == 0 ? "（暂无可借）" : "")));
        TableColumn<Row, String> category = new TableColumn<>("类别");
        category.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                cn.edu.camera.equipment.EquipmentService.categoryLabel(c.getValue().equipment().category())));
        TableColumn<Row, String> count = new TableColumn<>("借用次数");
        count.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                Long.toString(c.getValue().equipment().count())));
        rank.setPrefWidth(95);
        equipment.setPrefWidth(440);
        category.setPrefWidth(150);
        count.setPrefWidth(120);
        table.getColumns().addAll(rank, equipment, category, count);
        getChildren().addAll(title, empty, table);
    }

    /** Only the student page opens bookings. Repeated clicks on the same item also work. */
    public void onActivate(java.util.function.LongConsumer action) {
        table.setRowFactory(t -> {
            var row = new javafx.scene.control.TableRow<Row>();
            row.setOnMouseClicked(e -> {
                if (!row.isEmpty() && e.getButton() == javafx.scene.input.MouseButton.PRIMARY)
                    action.accept(row.getItem().equipment().equipmentId());
            });
            return row;
        });
        table.setOnKeyPressed(e -> {
            var selected = table.getSelectionModel().getSelectedItem();
            if (selected != null && e.getCode() == javafx.scene.input.KeyCode.ENTER)
                action.accept(selected.equipment().equipmentId());
        });
    }

    public void setItems(List<StatisticsService.EquipmentRank> items) {
        rows.clear();
        for (int i = 0; i < items.size(); i++) rows.add(new Row(i + 1, items.get(i)));
        boolean has = !items.isEmpty();
        empty.setVisible(!has);
        empty.setManaged(!has);
        table.setVisible(has);
        table.setManaged(has);
    }

    /** 选中事件：2 号可据此打开器材查询或详情。 */
    public ReadOnlyObjectProperty<Row> selectedRowProperty() {
        return table.getSelectionModel().selectedItemProperty();
    }
}
