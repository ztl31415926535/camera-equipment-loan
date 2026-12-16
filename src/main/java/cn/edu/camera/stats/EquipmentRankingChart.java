package cn.edu.camera.stats;

import cn.edu.camera.ui.UiMotion;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/** 管理端借用榜：用现有排行榜的排序和次数生成横向柱。 */
final class EquipmentRankingChart extends VBox {
    private static final Interpolator EASE_OUT = Interpolator.SPLINE(.16, 1, .3, 1);

    private final VBox rows = new VBox(3);
    private final Label units = new Label("借用次数");
    private final Map<StatisticsService.EquipmentRank, DoubleProperty> widths = new HashMap<>();
    private List<StatisticsService.EquipmentRank> items = List.of();
    private Timeline animation;

    EquipmentRankingChart() {
        getStyleClass().addAll("card", "equipment-ranking");
        setSpacing(10);
        var title = new Label("热门器材 TOP" + StatisticsService.TOP);
        title.getStyleClass().add("section-title");
        units.getStyleClass().add("rank-unit");
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var heading = new HBox(8, title, spacer, units);
        heading.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(heading, rows);
        showEmpty();
        sceneProperty().addListener((obs, old, current) -> {
            if (current == null && animation != null) {
                animation.stop();
                animation = null;
            }
        });
    }

    void setItems(List<StatisticsService.EquipmentRank> ranks, boolean replayEntrance) {
        if (!replayEntrance && items.equals(ranks)) return;
        if (animation != null) {
            animation.stop();
            animation = null;
        }
        var previous = new HashMap<EquipmentKey, Double>();
        boolean entrance = replayEntrance || items.isEmpty();
        if (!entrance) widths.forEach((rank, width) -> previous.put(EquipmentKey.of(rank), width.get()));
        items = List.copyOf(ranks);
        rows.getChildren().clear();
        widths.clear();

        if (items.isEmpty()) {
            showEmpty();
            return;
        }

        units.setVisible(true);
        units.setManaged(true);
        long max = Math.max(1, items.stream().mapToLong(StatisticsService.EquipmentRank::count).max().orElse(1));
        boolean animate = UiMotion.enabled() && getScene() != null;
        animation = animate ? new Timeline() : null;
        for (int i = 0; i < items.size(); i++) {
            var rank = items.get(i);
            double target = (double) rank.count() / max;
            var extent = new SimpleDoubleProperty(animate ? previous.getOrDefault(EquipmentKey.of(rank), 0.0) : target);
            widths.put(rank, extent);
            rows.getChildren().add(barRow(i + 1, rank, extent));
            if (animate) {
                double delay = entrance ? i * 25 : 0;
                animation.getKeyFrames().addAll(
                        new KeyFrame(Duration.millis(delay), new KeyValue(extent, extent.get())),
                        new KeyFrame(Duration.millis(delay + 330), new KeyValue(extent, target, EASE_OUT)));
            }
        }

        if (animate) {
            animation.setOnFinished(event -> animation = null);
            animation.play();
        }
    }

    private void showEmpty() {
        units.setVisible(false);
        units.setManaged(false);
        var empty = new Label("暂无借用记录。");
        empty.getStyleClass().add("empty-hint");
        rows.getChildren().setAll(empty);
    }

    private static HBox barRow(int position, StatisticsService.EquipmentRank rank, DoubleProperty extent) {
        var number = new Label(Integer.toString(position));
        number.getStyleClass().add("rank-position");
        var name = new Label(rank.name());
        name.getStyleClass().add("rank-name");
        name.setMinWidth(0);
        var model = new Label(rank.model());
        model.getStyleClass().add("rank-model");
        model.setMinWidth(0);
        var identity = new VBox(1, name, model);
        identity.setMinWidth(130);
        identity.setPrefWidth(248);

        var fill = new Region();
        fill.getStyleClass().add("rank-fill");
        fill.setMinWidth(0);
        fill.setMaxWidth(Region.USE_PREF_SIZE);
        var track = new StackPane(fill);
        track.getStyleClass().add("rank-track");
        track.setAlignment(Pos.CENTER_LEFT);
        track.setMinWidth(55);
        track.setMinHeight(10);
        track.setMaxHeight(10);
        fill.prefWidthProperty().bind(track.widthProperty().multiply(extent));
        HBox.setHgrow(track, Priority.ALWAYS);

        var count = new Label(Long.toString(rank.count()));
        count.getStyleClass().add("rank-count");
        count.setMinWidth(Region.USE_PREF_SIZE);
        count.setPrefWidth(72);
        count.setAlignment(Pos.CENTER_RIGHT);

        var row = new HBox(12, number, identity, track, count);
        row.getStyleClass().add("rank-row");
        row.setAlignment(Pos.CENTER_LEFT);
        row.setFocusTraversable(true);
        String detail = rank.name() + " · " + rank.model() + " · 借用 " + rank.count() + " 次";
        row.setAccessibleText("第 " + position + " 名，" + detail);
        Tooltip.install(row, new Tooltip(detail));
        return row;
    }

    private record EquipmentKey(long id, String name, String model, String category) {
        static EquipmentKey of(StatisticsService.EquipmentRank rank) {
            return new EquipmentKey(rank.equipmentId(), rank.name(), rank.model(), rank.category());
        }
    }
}
