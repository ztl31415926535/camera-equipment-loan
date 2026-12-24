package cn.edu.camera.stats;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.ui.UiMotion;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.concurrent.Callable;
import javafx.animation.Interpolator;
import javafx.animation.Transition;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** 管理统计页：库存快照、所选范围的借用/故障次数、库存占比与热门器材。 */
public class StatisticsController implements AutoCloseable {
    @FXML private VBox categoryBox;
    @FXML private VBox statusBox;
    @FXML private VBox rankingHost;
    @FXML private VBox statsErrorPane;
    @FXML private VBox statsContent;
    @FXML private HBox loadingPane;
    @FXML private HBox staleBanner;
    @FXML private ToggleButton rangeAll;
    @FXML private ToggleButton range30;
    @FXML private Button refreshButton;
    @FXML private Button retry;
    @FXML private Button staleRetryButton;
    @FXML private Label metricEquipment;
    @FXML private Label metricBorrows;
    @FXML private Label metricFaults;
    @FXML private Label metricMaintenance;
    @FXML private Label metricEquipmentCaption;
    @FXML private Label metricBorrowsCaption;
    @FXML private Label metricFaultsCaption;
    @FXML private Label metricMaintenanceCaption;
    @FXML private Label feedback;
    @FXML private Label scopeNote;
    @FXML private Label loadingLabel;
    @FXML private Label statsErrorTitle;
    @FXML private Label statsErrorDetail;
    @FXML private Label staleMessage;

    private final StatisticsService service = new StatisticsService();
    private final EquipmentRankingChart ranking = new EquipmentRankingChart();
    private final ToggleGroup range = new ToggleGroup();
    private final StatisticsLoadState loadState = new StatisticsLoadState();
    private boolean closed;
    private boolean syncingRange;
    private int requestVersion;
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
        syncRangeToggle(StatisticsRange.ALL_TIME);
        range.selectedToggleProperty().addListener((observer, previous, current) -> {
            if (syncingRange || closed) return;
            if (current == null) {
                syncRangeToggle(loadState.requestedRange());
                return;
            }
            onRangeSelected(current == range30 ? StatisticsRange.RECENT_30_DAYS : StatisticsRange.ALL_TIME);
        });
        rankingHost.getChildren().add(ranking);
        startInitialLoad(StatisticsRange.ALL_TIME);
    }

    private void onRangeSelected(StatisticsRange target) {
        if (closed) return;
        if (loadState.controlsDisabled()) {
            syncRangeToggle(loadState.requestedRange());
            return;
        }
        if (!loadState.hasDisplayedData()) {
            startInitialLoad(target);
            return;
        }
        if (loadState.displayedRange() == target) {
            syncRangeToggle(target);
            return;
        }
        startRangeLoad(target);
    }

    @FXML private void refresh() {
        if (closed || loadState.controlsDisabled()) return;
        boolean replayCharts = loadState.hasDisplayedData();
        loadState.beginRefresh();
        launch(() -> service.load(loadState.requestedRange().recent()), replayCharts);
    }

    /** 错误面板的“重新加载”：首次加载失败后仍从未知状态重新取数。 */
    @FXML private void retryLoad() {
        if (closed || loadState.controlsDisabled()) return;
        if (!loadState.hasDisplayedData()) {
            startInitialLoad(loadState.requestedRange());
        } else {
            refresh();
        }
    }

    /** 保留旧数据后的重试：范围切换失败时重试当时失败的范围，否则重试刷新。 */
    @FXML private void staleRetry() {
        if (closed || loadState.controlsDisabled()) return;
        if (loadState.phase() == StatisticsLoadState.Phase.RANGE_FAILED) {
            startRangeLoad(loadState.retryRange());
        } else {
            refresh();
        }
    }

    private void startInitialLoad(StatisticsRange target) {
        loadState.beginInitial(target);
        launch(() -> service.load(target.recent()), false);
    }

    private void startRangeLoad(StatisticsRange target) {
        loadState.beginRangeSwitch(target);
        launch(() -> service.load(target.recent()), false);
    }

    private void launch(Callable<StatisticsService.Snapshot> query, boolean replayCharts) {
        if (closed) return;
        int version = ++requestVersion;
        applyState();
        BackgroundTasks.run("statistics-database", query, snapshot -> {
            if (closed || version != requestVersion) return;
            loadState.succeeded(LocalDateTime.now());
            applyState();
            render(snapshot, replayCharts);
        }, error -> {
            if (closed || version != requestVersion) return;
            loadState.failed(BackgroundTasks.message(error));
            applyState();
        });
    }

    private void render(StatisticsService.Snapshot snapshot, boolean replayCharts) {
        boolean metricsChanged = displayed == null
                || displayed.equipmentTotal() != snapshot.equipmentTotal()
                || displayed.borrowTotal() != snapshot.borrowTotal()
                || displayed.faultTotal() != snapshot.faultTotal()
                || displayed.maintenanceTotal() != snapshot.maintenanceTotal();
        if (metricsChanged) updateMetrics(snapshot);
        if (replayCharts || displayed == null || !displayed.categories().equals(snapshot.categories())) {
            renderCategory(snapshot);
        }
        if (replayCharts || displayed == null || !displayed.statuses().equals(snapshot.statuses())) {
            renderStatus(snapshot);
        }
        displayed = snapshot;
        ranking.setItems(snapshot.topEquipment(), replayCharts);
    }

    private void renderCategory(StatisticsService.Snapshot snapshot) {
        categoryBox.getChildren().clear();
        if (snapshot.categories().isEmpty()) {
            categoryBox.getChildren().add(emptyLabel(StatisticsCopy.EMPTY_INVENTORY));
        } else {
            categoryBox.getChildren().add(Charts.categoryDonut(snapshot.categories()));
        }
    }

    private void renderStatus(StatisticsService.Snapshot snapshot) {
        statusBox.getChildren().clear();
        if (snapshot.statuses().isEmpty()) {
            statusBox.getChildren().add(emptyLabel(StatisticsCopy.EMPTY_INVENTORY));
        } else {
            statusBox.getChildren().add(Charts.statusDonut(snapshot.statuses()));
        }
    }

    private void updateMetrics(StatisticsService.Snapshot snapshot) {
        if (metricMotion != null) metricMotion.stop();
        Label[] labels = {metricEquipment, metricBorrows, metricFaults, metricMaintenance};
        long[] targets = {snapshot.equipmentTotal(), snapshot.borrowTotal(),
                snapshot.faultTotal(), snapshot.maintenanceTotal()};
        long[] from = new long[labels.length];
        boolean numeric = true;
        for (int i = 0; i < labels.length; i++) {
            try {
                from[i] = Long.parseLong(labels[i].getText().trim());
            } catch (RuntimeException ex) {
                numeric = false;
                from[i] = targets[i];
            }
        }
        if (!UiMotion.enabled() || metricEquipment.getScene() == null || !numeric || Arrays.equals(from, targets)) {
            for (int i = 0; i < labels.length; i++) labels[i].setText(Long.toString(targets[i]));
            metricMotion = null;
            return;
        }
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

    private void applyState() {
        boolean content = loadState.contentVisible();
        statsContent.setVisible(content);
        statsContent.setManaged(content);
        boolean loading = loadState.loadingVisible();
        loadingPane.setVisible(loading);
        loadingPane.setManaged(loading);
        loadingLabel.setText(loadState.loadingText());
        boolean error = loadState.errorVisible();
        statsErrorPane.setVisible(error);
        statsErrorPane.setManaged(error);
        statsErrorTitle.setText(loadState.errorTitle());
        statsErrorDetail.setText(loadState.errorMessage());
        boolean stale = loadState.staleVisible();
        staleBanner.setVisible(stale);
        staleBanner.setManaged(stale);
        staleMessage.setText(loadState.staleMessage());
        staleRetryButton.setText(loadState.staleRetryLabel());
        boolean disabled = loadState.controlsDisabled();
        refreshButton.setDisable(disabled);
        rangeAll.setDisable(disabled);
        range30.setDisable(disabled);
        retry.setDisable(disabled);
        // 只让可见的错误面板按钮响应 Enter，避免加载中/已就绪时误触刷新。
        retry.setDefaultButton(error);
        staleRetryButton.setDisable(disabled);
        syncRangeToggle(loadState.requestedRange());
        if (loadState.hasDisplayedData()) applyCopy(loadState.displayedRange());
        setFeedback(loadState.feedbackText(), loadState.feedbackIsError());
    }

    private void applyCopy(StatisticsRange range) {
        if (range == null) return;
        metricEquipmentCaption.setText(StatisticsCopy.metricEquipmentCaption(range));
        metricBorrowsCaption.setText(StatisticsCopy.metricBorrowsCaption(range));
        metricFaultsCaption.setText(StatisticsCopy.metricFaultsCaption(range));
        metricMaintenanceCaption.setText(StatisticsCopy.metricMaintenanceCaption(range));
        scopeNote.setText(StatisticsCopy.scopeNote(range));
        ranking.setScopeLabel(StatisticsCopy.rankingScope(range));
    }

    private void syncRangeToggle(StatisticsRange range) {
        StatisticsRange target = range == null ? StatisticsRange.ALL_TIME : range;
        ToggleButton button = target == StatisticsRange.RECENT_30_DAYS ? range30 : rangeAll;
        if (button.isSelected()) return;
        syncingRange = true;
        try {
            button.setSelected(true);
        } finally {
            syncingRange = false;
        }
    }

    private void setFeedback(String text, boolean error) {
        String value = text == null ? "" : text;
        feedback.setText(value);
        feedback.getStyleClass().remove("stats-feedback-error");
        if (error && !value.isEmpty()) feedback.getStyleClass().add("stats-feedback-error");
    }

    private static Label emptyLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("empty-hint");
        return label;
    }

    @Override public void close() {
        closed = true;
        requestVersion++;
        if (metricMotion != null) metricMotion.stop();
    }
}
