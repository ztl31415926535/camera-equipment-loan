package cn.edu.camera.stats;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import javafx.fxml.FXML;
import javafx.scene.chart.BarChart;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;

/** 管理统计页：器材占比、热门器材、故障概览、学生借阅榜。 */
public class StatisticsController {
    @FXML private VBox categoryBox;
    @FXML private VBox statusBox;
    @FXML private VBox equipmentBox;
    @FXML private VBox leaderboardHost;
    @FXML private ToggleButton rangeAll;
    @FXML private ToggleButton range30;
    @FXML private Button refreshButton;
    @FXML private Label metricEquipment;
    @FXML private Label metricBorrows;
    @FXML private Label metricFaults;
    @FXML private Label metricMaintenance;
    @FXML private Label emptyHint;
    @FXML private Label feedback;

    private final StatisticsService service = new StatisticsService();
    private final LeaderboardView leaderboard = new LeaderboardView();
    private final ToggleGroup range = new ToggleGroup();
    private boolean busy;
    private boolean last30Days;
    private StatisticsService.Snapshot displayed;

    @FXML private void initialize() {
        UserSession.current().requireAdmin();
        rangeAll.setToggleGroup(range);
        range30.setToggleGroup(range);
        rangeAll.setSelected(true);
        range.selectedToggleProperty().addListener((observer, previous, current) -> {
            if (current == null) {
                range.selectToggle(previous);
                return;
            }
            last30Days = current == range30;
            refresh();
        });
        leaderboardHost.getChildren().add(leaderboard);
        leaderboard.selectedRowProperty().addListener((observer, previous, current) -> {
            if (current != null) {
                feedback.setText(current.equipment().model() + " · "
                        + current.equipment().name() + "，借用 " + current.equipment().count() + " 次");
            }
        });
        refresh();
    }

    @FXML private void refresh() {
        if (busy) return;
        setBusy(true);
        feedback.setText("正在加载统计数据…");
        BackgroundTasks.run("statistics-database", () -> service.load(last30Days), snapshot -> {
            setBusy(false);
            render(snapshot);
        }, error -> {
            setBusy(false);
            feedback.setText("统计加载失败：" + BackgroundTasks.message(error));
        });
    }

    private void render(StatisticsService.Snapshot snapshot) {
        metricEquipment.setText(Long.toString(snapshot.equipmentTotal()));
        metricBorrows.setText(Long.toString(snapshot.borrowTotal()));
        metricFaults.setText(Long.toString(snapshot.faultTotal()));
        metricMaintenance.setText(Long.toString(snapshot.maintenanceTotal()));
        if (displayed == null || !displayed.categories().equals(snapshot.categories())) {
            renderCategory(snapshot);
        }
        if (displayed == null || !displayed.statuses().equals(snapshot.statuses())) {
            renderStatus(snapshot);
        }
        displayed = snapshot;
        renderEquipment(snapshot);
        leaderboard.setItems(snapshot.topEquipment());
        boolean empty = snapshot.empty();
        emptyHint.setVisible(empty);
        emptyHint.setManaged(empty);
        feedback.setText(last30Days ? "近 30 天" : "全部时间");
    }

    private void renderCategory(StatisticsService.Snapshot snapshot) {
        categoryBox.getChildren().clear();
        if (snapshot.categories().isEmpty()) {
            categoryBox.getChildren().add(emptyLabel("暂无器材数据。"));
        } else {
            categoryBox.getChildren().add(Charts.categoryDonut(snapshot.categories()));
        }
    }

    private void renderStatus(StatisticsService.Snapshot snapshot) {
        statusBox.getChildren().clear();
        if (snapshot.statuses().isEmpty()) {
            statusBox.getChildren().add(emptyLabel("暂无器材数据。"));
        } else {
            statusBox.getChildren().add(Charts.statusDonut(snapshot.statuses()));
        }
    }

    private void renderEquipment(StatisticsService.Snapshot snapshot) {
        equipmentBox.getChildren().clear();
        if (snapshot.topEquipment().isEmpty()) {
            equipmentBox.getChildren().add(emptyLabel("暂无借用记录。"));
        } else {
            BarChart<String, Number> chart = Charts.equipmentBar(snapshot.topEquipment());
            equipmentBox.getChildren().add(chart);
        }
    }

    private static Label emptyLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("empty-hint");
        return label;
    }

    private void setBusy(boolean value) {
        busy = value;
        refreshButton.setDisable(value);
        rangeAll.setDisable(value);
        range30.setDisable(value);
    }
}
