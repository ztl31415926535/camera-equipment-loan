package cn.edu.camera.stats;

import java.util.List;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * 热门器材借阅榜：口径为实际领用次数（checked_out_at 非空）的所选范围 top10。
 * 类别统一使用 StatisticsService 已查询的 category 字段并转为中文；名称与型号重复时去重。
 * 支持刷新与选中事件，供学生页直接嵌入；调用方可用 setScopeLabel 标注范围。
 */
public final class LeaderboardView extends VBox {
    public record Row(int rank, StatisticsService.EquipmentRank equipment) {}

    private final ObservableList<Row> rows = FXCollections.observableArrayList();
    private final TableView<Row> table = new TableView<>(rows);
    private final Label empty = new Label(StatisticsCopy.EMPTY_BORROWS);
    private final Label scope = new Label(StatisticsCopy.DEFAULT_RANKING_SCOPE);

    public LeaderboardView() {
        getStyleClass().add("card");
        setSpacing(8);
        Label title = new Label("热门器材 TOP" + StatisticsService.TOP);
        title.getStyleClass().add("section-title");
        scope.getStyleClass().add("rank-unit");
        scope.setAccessibleText("排行口径：" + scope.getText());
        Tooltip.install(scope, new Tooltip("按实际领用时间统计已借用次数；统计范围以页面选择为准。"));
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var heading = new HBox(8, title, scope, spacer);
        heading.setAlignment(Pos.CENTER_LEFT);
        empty.getStyleClass().add("empty-hint");
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label(""));
        table.setPrefHeight(280);
        TableColumn<Row, String> rank = new TableColumn<>("排名");
        rank.setCellValueFactory(c -> new ReadOnlyStringWrapper(Integer.toString(c.getValue().rank())));
        TableColumn<Row, String> equipment = new TableColumn<>("器材（名称 / 型号）");
        equipment.setCellValueFactory(c -> new ReadOnlyStringWrapper(StatisticsCopy.leaderboardEquipment(
                c.getValue().equipment().name(), c.getValue().equipment().model(),
                c.getValue().equipment().equipmentId() != 0)));
        TableColumn<Row, String> category = new TableColumn<>("类别");
        category.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                StatisticsCopy.categoryLabel(c.getValue().equipment().category())));
        TableColumn<Row, String> count = new TableColumn<>("借用次数");
        count.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                StatisticsCopy.borrowTimesText(c.getValue().equipment().count())));
        rank.setPrefWidth(78);
        equipment.setPrefWidth(430);
        category.setPrefWidth(140);
        count.setPrefWidth(120);
        table.getColumns().addAll(rank, equipment, category, count);
        getChildren().addAll(heading, empty, table);
    }

    /** 页面口径标签（如“全部时间 · 按实际借用次数”）；不传时保持中性的“按实际借用次数”。 */
    public void setScopeLabel(String text) {
        String label = text == null || text.isBlank() ? StatisticsCopy.DEFAULT_RANKING_SCOPE : text.trim();
        scope.setText(label);
        scope.setAccessibleText("排行口径：" + label);
    }

    /** Only the student page opens bookings. Repeated clicks on the same item also work. */
    public void onActivate(java.util.function.LongConsumer action) {
        table.setRowFactory(t -> {
            var row = new javafx.scene.control.TableRow<Row>();
            row.setOnMouseClicked(e -> {
                if (!row.isEmpty() && e.getButton() == javafx.scene.input.MouseButton.PRIMARY)
                    action.accept(row.getItem().equipment().equipmentId());
            });
            row.itemProperty().addListener((obs, old, item) -> {
                if (item == null) {
                    row.setAccessibleText(null);
                    row.setTooltip(null);
                    return;
                }
                var rank = item.equipment();
                String detail = StatisticsCopy.rankingDetail(rank.category(), rank.name(), rank.model(),
                        rank.count(), rank.equipmentId() != 0);
                row.setAccessibleText("第 " + item.rank() + " 名，" + detail);
                row.setTooltip(new Tooltip(detail + "\n单击预约"));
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
        List<StatisticsService.EquipmentRank> copy = items == null ? List.of() : List.copyOf(items);
        rows.clear();
        for (int i = 0; i < copy.size(); i++) rows.add(new Row(i + 1, copy.get(i)));
        boolean has = !copy.isEmpty();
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
