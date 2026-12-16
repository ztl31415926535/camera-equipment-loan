package cn.edu.camera.stats;

import cn.edu.camera.ui.UiMotion;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.animation.Transition;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.util.Duration;

/** 器材分布：从十二点方向展开，图例与扇区共享同一个高亮状态。 */
final class AnimatedDonutChart extends HBox {
    record Slice(String name, long count, Color color) {}

    private static final double SIZE = 184;
    private static final double RADIUS = 69;
    private static final double STROKE = 27;
    private static final double LIFT = 7;
    private static final PseudoClass HIGHLIGHT = PseudoClass.getPseudoClass("highlighted");
    private static final Interpolator EASE_OUT = Interpolator.SPLINE(.16, 1, .3, 1);

    private final Label value = new Label();
    private final Label caption = new Label();
    private final Label share = new Label();
    private final VBox center = new VBox(2, value, caption, share);
    private final Pane ring = new Pane();
    private final List<Segment> segments = new ArrayList<>();
    private final long total;
    private final FadeTransition centerFade = new FadeTransition(Duration.millis(125), center);
    private Transition entrance;
    private Timeline highlightMotion;
    private Segment hovered;
    private Segment focused;
    private Segment highlighted;
    private double reveal;
    private boolean started;

    AnimatedDonutChart(List<Slice> slices) {
        getStyleClass().addAll("card", "donut-chart");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(14);
        setMinHeight(224);
        total = slices.stream().mapToLong(Slice::count).sum();
        if (total == 0) {
            var empty = new Label("暂无器材数据。");
            empty.getStyleClass().add("empty-hint");
            getChildren().add(empty);
            return;
        }

        var track = arc(90, 360, Color.web("#e8eff3"));
        track.setMouseTransparent(true);
        ring.getChildren().add(track);
        ring.setPrefSize(SIZE, SIZE);
        ring.setMinSize(SIZE, SIZE);
        ring.setMaxSize(SIZE, SIZE);

        value.getStyleClass().add("donut-value");
        caption.getStyleClass().add("donut-caption");
        caption.setAlignment(Pos.CENTER);
        caption.setMaxWidth(100);
        share.getStyleClass().add("donut-caption");
        center.setAlignment(Pos.CENTER);
        center.setMouseTransparent(true);
        var plot = new StackPane(ring, center);
        plot.setMaxWidth(SIZE);

        var legend = new VBox(4);
        legend.setAlignment(Pos.CENTER_LEFT);
        double offset = 0;
        for (Slice slice : slices) {
            if (slice.count() <= 0) continue;
            double angle = 360.0 * slice.count() / total;
            var segment = new Segment(slice, offset, angle);
            segments.add(segment);
            ring.getChildren().add(segment.arc);
            legend.getChildren().add(segment.legend);
            offset += angle;
        }
        // Keep the invisible hit areas fixed when the drawn sectors lift away from the ring.
        for (Segment segment : segments) ring.getChildren().add(segment.hit);
        var scroll = new ScrollPane(legend);
        scroll.getStyleClass().add("donut-legend");
        scroll.setFitToWidth(true);
        scroll.setFitToHeight(true);
        scroll.setPannable(false);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setMinWidth(105);
        scroll.setPrefViewportHeight(SIZE);
        HBox.setHgrow(scroll, Priority.ALWAYS);
        getChildren().addAll(plot, scroll);
        updateReveal(UiMotion.enabled() ? 0 : 1);

        sceneProperty().addListener((obs, previous, current) -> {
            if (current == null) {
                if (entrance != null) {
                    entrance.stop();
                    entrance = null;
                }
                hovered = focused = null;
                updateHighlight(false);
                updateReveal(1);
            } else if (!started) {
                started = true;
                startEntrance();
            }
        });
    }

    private void startEntrance() {
        if (!UiMotion.enabled()) {
            updateReveal(1);
            return;
        }
        entrance = new Transition() {
            { setCycleDuration(Duration.millis(450)); setInterpolator(EASE_OUT); }
            @Override protected void interpolate(double fraction) { updateReveal(fraction); }
        };
        entrance.setOnFinished(event -> {
            entrance = null;
            updateReveal(1);
        });
        entrance.play();
    }

    private void updateReveal(double fraction) {
        reveal = fraction;
        for (Segment segment : segments) {
            double length = Math.min(segment.angle - segment.gap,
                    Math.max(0, 360 * fraction - segment.offset - segment.gap / 2));
            segment.arc.setLength(-length);
            segment.arc.setVisible(length > 0);
            segment.hit.setMouseTransparent(fraction < 1);
        }
        updateCenter();
    }

    private void updateCenter() {
        Segment current = highlighted;
        value.setText(Long.toString(current == null ? Math.round(reveal * total) : current.slice.count()));
        caption.setText(current == null ? "件器材" : current.slice.name());
        share.setText(current == null ? "" : current.percent);
        share.setManaged(current != null);
        share.setVisible(current != null);
    }

    private void updateHighlight(boolean animate) {
        Segment next = hovered != null ? hovered : focused;
        if (highlighted == next) return;
        highlighted = next;
        if (highlightMotion != null) highlightMotion.stop();
        var targets = new ArrayList<KeyValue>();
        for (Segment segment : segments) {
            boolean selected = segment == next;
            segment.legend.pseudoClassStateChanged(HIGHLIGHT, selected);
            double mid = Math.toRadians(segment.offset + segment.angle / 2);
            double lift = selected && segments.size() > 1 ? LIFT : 0;
            targets.add(new KeyValue(segment.arc.translateXProperty(), lift * Math.sin(mid), EASE_OUT));
            targets.add(new KeyValue(segment.arc.translateYProperty(), -lift * Math.cos(mid), EASE_OUT));
            targets.add(new KeyValue(segment.arc.opacityProperty(), next == null || selected ? 1 : .46, EASE_OUT));
        }
        centerFade.stop();
        center.setOpacity(1);
        updateCenter();
        if (animate && UiMotion.enabled()) {
            highlightMotion = new Timeline(new KeyFrame(Duration.millis(next == null ? 120 : 180),
                    targets.toArray(KeyValue[]::new)));
            highlightMotion.play();
            centerFade.setFromValue(.55);
            centerFade.setToValue(1);
            centerFade.playFromStart();
        } else {
            for (Segment segment : segments) {
                segment.arc.setTranslateX(0);
                segment.arc.setTranslateY(0);
                segment.arc.setOpacity(next == null || next == segment ? 1 : .46);
            }
        }
    }

    private static Arc arc(double start, double angle, Color color) {
        var arc = new Arc(SIZE / 2, SIZE / 2, RADIUS, RADIUS, start, -angle);
        arc.setFill(null);
        arc.setStroke(color);
        arc.setStrokeWidth(STROKE);
        arc.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.BUTT);
        return arc;
    }

    private final class Segment {
        private final Slice slice;
        private final double offset;
        private final double angle;
        private final double gap;
        private final String percent;
        private final Arc arc;
        private final Arc hit;
        private final HBox legend;

        Segment(Slice slice, double offset, double angle) {
            this.slice = slice;
            this.offset = offset;
            this.angle = angle;
            gap = angle >= 359.99 ? 0 : Math.min(2, angle * .2);
            percent = String.format(Locale.ROOT, "%.1f%%", 100.0 * slice.count() / total);
            double start = 90 - offset - gap / 2;
            arc = arc(start, angle - gap, slice.color());
            arc.setMouseTransparent(true);
            hit = arc(start, angle - gap, Color.TRANSPARENT);
            hit.setOnMouseEntered(event -> hover(true));
            hit.setOnMouseExited(event -> hover(false));

            var dot = new javafx.scene.shape.Circle(4.5, slice.color());
            var name = new Label(slice.name());
            name.getStyleClass().add("legend-name");
            name.setMinWidth(0);
            name.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(name, Priority.ALWAYS);
            var count = new Label(slice.count() + " · " + percent);
            count.getStyleClass().add("legend-value");
            count.setMinWidth(Region.USE_PREF_SIZE);
            legend = new HBox(7, dot, name, count);
            legend.getStyleClass().add("donut-legend-row");
            legend.setAlignment(Pos.CENTER_LEFT);
            legend.setFocusTraversable(true);
            String detail = slice.name() + " · " + slice.count() + " 件 · " + percent;
            legend.setAccessibleText(detail);
            Tooltip.install(legend, new Tooltip(detail));
            Tooltip.install(hit, new Tooltip(detail));
            legend.setOnMouseEntered(event -> hover(true));
            legend.setOnMouseExited(event -> hover(false));
            legend.focusedProperty().addListener((obs, previous, current) -> {
                if (current) focused = this;
                else if (focused == this) focused = null;
                updateHighlight(true);
            });
        }

        private void hover(boolean on) {
            if (on) hovered = this;
            else if (hovered == this) hovered = null;
            updateHighlight(true);
        }
    }
}
