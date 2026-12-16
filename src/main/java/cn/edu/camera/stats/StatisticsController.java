package cn.edu.camera.stats;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.ui.UiMotion;
import javafx.animation.Interpolator;
import javafx.animation.Transition;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** 管理统计页：器材占比、热门器材和故障概览。 */
public class StatisticsController implements AutoCloseable {
    @FXML private VBox categoryBox;
    @FXML private VBox statusBox;
    @FXML private VBox rankingHost;
    @FXML private ToggleButton rangeAll;
    @FXML private ToggleButton range30;
    @FXML private Button refreshButton;
    @FXML private Label metricEquipment;
    @FXML private Label metricBorrows;
    @FXML private Label metricFaults;
    @FXML private Label metricMaintenance;
    @FXML private Label feedback;

    private final StatisticsService service = new StatisticsService();
    private final EquipmentRankingChart ranking = new EquipmentRankingChart();
    private final ToggleGroup range = new ToggleGroup();
    private boolean busy;
    private boolean last30Days;
    private boolean closed;
    private StatisticsService.Snapshot displayed;
    private Transition metricMotion;

    @FXML private void initialize() {
        var admin = UserSession.current();
        admin.requireAdmin();
        ranking.setOnOpenDetails(rank -> {
            if (!closed && ranking.getScene() != null) {
                RankingDetailsDialog.show(ranking.getScene().getWindow(), rank, admin);
            }
        });
        rangeAll.setToggleGroup(range);
        range30.setToggleGroup(range);
        rangeAll.setSelected(true);
        range.selectedToggleProperty().addListener((observer, previous, current) -> {
            if (current == null) {
                range.selectToggle(previous);
                return;
            }
            boolean recent = current == range30;
            if (last30Days != recent) {
                last30Days = recent;
                loadStatistics(false);
            }
        });
        rankingHost.getChildren().add(ranking);
        loadStatistics(false);
    }

    @FXML private void refresh() {
        loadStatistics(true);
    }

    private void loadStatistics(boolean replayCharts) {
        if (busy || closed) return;
        setBusy(true);
        feedback.setText("正在加载统计数据…");
        boolean useRecentRange = last30Days;
        BackgroundTasks.run("statistics-database", () -> service.load(useRecentRange), snapshot -> {
            if (closed) return;
            setBusy(false);
            render(snapshot, replayCharts);
        }, error -> {
            if (closed) return;
            setBusy(false);
            feedback.setText("统计加载失败：" + BackgroundTasks.message(error));
        });
    }

    private void render(StatisticsService.Snapshot snapshot, boolean replayCharts) {
        if (displayed == null || displayed.equipmentTotal() != snapshot.equipmentTotal()
                || displayed.borrowTotal() != snapshot.borrowTotal()
                || displayed.faultTotal() != snapshot.faultTotal()
                || displayed.maintenanceTotal() != snapshot.maintenanceTotal()) {
            updateMetrics(snapshot);
        }
        if (replayCharts || displayed == null || !displayed.categories().equals(snapshot.categories())) {
            renderCategory(snapshot);
        }
        if (replayCharts || displayed == null || !displayed.statuses().equals(snapshot.statuses())) {
            renderStatus(snapshot);
        }
        displayed = snapshot;
        ranking.setItems(snapshot.topEquipment(), replayCharts);
        feedback.setText("");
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

    private void updateMetrics(StatisticsService.Snapshot snapshot) {
        if (metricMotion != null) metricMotion.stop();
        Label[] labels = {metricEquipment, metricBorrows, metricFaults, metricMaintenance};
        long[] targets = {snapshot.equipmentTotal(), snapshot.borrowTotal(),
                snapshot.faultTotal(), snapshot.maintenanceTotal()};
        if (!UiMotion.enabled() || metricEquipment.getScene() == null) {
            for (int i = 0; i < labels.length; i++) labels[i].setText(Long.toString(targets[i]));
            return;
        }
        long[] from = new long[labels.length];
        for (int i = 0; i < labels.length; i++) from[i] = Long.parseLong(labels[i].getText());
        metricMotion = new Transition() {
            { setCycleDuration(Duration.millis(310)); setInterpolator(Interpolator.EASE_OUT); }
            @Override protected void interpolate(double fraction) {
                for (int i = 0; i < labels.length; i++) {
                    long count = fraction == 1 ? targets[i]
                            : Math.round(from[i] + (targets[i] - from[i]) * fraction);
                    labels[i].setText(Long.toString(count));
                }
            }
        };
        metricMotion.setOnFinished(event -> metricMotion = null);
        metricMotion.play();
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

    @Override public void close() {
        closed = true;
        if (metricMotion != null) metricMotion.stop();
    }
}
