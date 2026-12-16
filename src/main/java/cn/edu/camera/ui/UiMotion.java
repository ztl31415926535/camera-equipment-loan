package cn.edu.camera.ui;

import java.util.List;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ButtonBase;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/** Shared, optional motion effects for the JavaFX interface. */
public final class UiMotion {
    private static final String BUTTON_INSTALLED = "camera.ui.motion.button-installed";
    private static final String BUTTON_ANIMATION = "camera.ui.motion.button-animation";
    private static final String NAV_ANIMATION = "camera.ui.motion.nav-animation";
    private static final String WORKFLOW_STEP = "camera.ui.motion.workflow-step";
    private static final String WORKFLOW_ANIMATION = "camera.ui.motion.workflow-animation";
    private static final String SUCCESS_ANIMATION = "camera.ui.motion.success-animation";
    private static final String SUCCESS_NODE = "camera.ui.motion.success-node";
    private static final Duration PAGE_DURATION = Duration.millis(150);
    private static final Duration PAGE_EXIT_DURATION = Duration.millis(90);
    private static final Duration LOGIN_DURATION = Duration.millis(270);

    private UiMotion() {
    }

    /** Set -Dcamera.motion=false to disable all motion without changing the UI code. */
    public static boolean enabled() {
        return Boolean.parseBoolean(System.getProperty("camera.motion", "true"));
    }

    public static void installButtonFeedback(Parent root) {
        if (!enabled()) {
            return;
        }
        installRecursively(root);
    }

    private static void installRecursively(Node node) {
        if (node instanceof ButtonBase button
                && button.getProperties().putIfAbsent(BUTTON_INSTALLED, Boolean.TRUE) == null) {
            button.addEventHandler(MouseEvent.MOUSE_PRESSED, event -> {
                if (event.getButton() == MouseButton.PRIMARY && !button.isDisabled()) {
                    animateScale(button, 0.97, 70);
                }
            });
            button.addEventHandler(MouseEvent.MOUSE_RELEASED,
                    event -> animateScale(button, 1.0, 105));
            button.addEventHandler(MouseEvent.MOUSE_EXITED,
                    event -> animateScale(button, 1.0, 105));
        }
        if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(UiMotion::installRecursively);
        }
    }

    public static void playLoginIntro(Node card) {
        Platform.runLater(() -> {
            reset(card);
            if (!enabled()) {
                return;
            }
            card.setOpacity(0);
            card.setTranslateY(16);
            card.setScaleX(0.985);
            card.setScaleY(0.985);

            FadeTransition fade = new FadeTransition(LOGIN_DURATION, card);
            fade.setToValue(1);
            TranslateTransition move = new TranslateTransition(LOGIN_DURATION, card);
            move.setToY(0);
            ScaleTransition scale = new ScaleTransition(LOGIN_DURATION, card);
            scale.setToX(1);
            scale.setToY(1);

            ParallelTransition intro = new ParallelTransition(fade, move, scale);
            intro.setInterpolator(Interpolator.EASE_OUT);
            intro.play();
        });
    }

    public static void switchContent(StackPane host, Parent next, int direction, Runnable finished) {
        installButtonFeedback(next);
        int sign = Integer.compare(direction, 0);
        if (!enabled() || host.getChildren().isEmpty() || sign == 0) {
            host.getChildren().setAll(next);
            reset(next);
            finished.run();
            return;
        }

        Node current = host.getChildren().getLast();
        reset(next);
        next.setOpacity(0);
        next.setTranslateX(16 * sign);
        host.getChildren().add(next);

        FadeTransition fadeOut = new FadeTransition(PAGE_EXIT_DURATION, current);
        fadeOut.setToValue(0);
        TranslateTransition moveOut = new TranslateTransition(PAGE_EXIT_DURATION, current);
        moveOut.setToX(-8 * sign);

        FadeTransition fadeIn = new FadeTransition(PAGE_DURATION, next);
        fadeIn.setToValue(1);
        TranslateTransition moveIn = new TranslateTransition(PAGE_DURATION, next);
        moveIn.setToX(0);

        ParallelTransition transition = new ParallelTransition(
                fadeOut, moveOut, fadeIn, moveIn);
        transition.setInterpolator(Interpolator.EASE_OUT);
        transition.setOnFinished(event -> {
            host.getChildren().setAll(next);
            reset(current);
            reset(next);
            finished.run();
        });
        transition.play();
    }

    public static void emphasize(Node node) {
        if (!enabled() || node == null) {
            return;
        }
        node.setScaleX(0.98);
        node.setScaleY(0.98);
        ScaleTransition scale = new ScaleTransition(Duration.millis(110), node);
        scale.setToX(1);
        scale.setToY(1);
        scale.setInterpolator(Interpolator.EASE_OUT);
        scale.play();
    }

    public static void moveNavIndicator(
            Pane host, Rectangle indicator, Node target, boolean animate) {
        if (host == null || indicator == null || target == null) {
            return;
        }
        Platform.runLater(() -> {
            if (host.getScene() == null || target.getScene() == null) {
                return;
            }
            Bounds sceneBounds = target.localToScene(target.getBoundsInLocal());
            Bounds targetBounds = host.sceneToLocal(sceneBounds);
            double targetX = targetBounds.getMinX();
            double targetY = targetBounds.getMinY();
            double targetWidth = targetBounds.getWidth();
            double targetHeight = targetBounds.getHeight();
            if (targetWidth <= 0 || targetHeight <= 0) {
                return;
            }

            Object previous = indicator.getProperties().remove(NAV_ANIMATION);
            if (previous instanceof Animation animation) {
                animation.stop();
            }
            boolean firstPosition = !indicator.isVisible() || indicator.getWidth() <= 0;
            indicator.setVisible(true);
            if (!enabled() || !animate || firstPosition) {
                indicator.setX(targetX);
                indicator.setY(targetY);
                indicator.setWidth(targetWidth);
                indicator.setHeight(targetHeight);
                return;
            }

            Timeline slide = new Timeline(
                    new KeyFrame(Duration.millis(95),
                            new KeyValue(indicator.xProperty(), targetX - 3, Interpolator.EASE_BOTH),
                            new KeyValue(indicator.yProperty(), targetY, Interpolator.EASE_BOTH),
                            new KeyValue(indicator.widthProperty(), targetWidth + 6, Interpolator.EASE_BOTH),
                            new KeyValue(indicator.heightProperty(), targetHeight, Interpolator.EASE_BOTH)),
                    new KeyFrame(Duration.millis(150),
                            new KeyValue(indicator.xProperty(), targetX, Interpolator.EASE_OUT),
                            new KeyValue(indicator.yProperty(), targetY, Interpolator.EASE_OUT),
                            new KeyValue(indicator.widthProperty(), targetWidth, Interpolator.EASE_OUT),
                            new KeyValue(indicator.heightProperty(), targetHeight, Interpolator.EASE_OUT)));
            indicator.getProperties().put(NAV_ANIMATION, slide);
            slide.setOnFinished(event -> indicator.getProperties().remove(NAV_ANIMATION, slide));
            slide.play();
        });
    }

    public static void updateWorkflow(
            int currentStep, List<? extends Node> steps, List<? extends Region> lines) {
        if (steps == null || steps.isEmpty()) {
            return;
        }
        int target = Math.max(1, Math.min(currentStep, steps.size()));
        Node stateHolder = steps.getFirst();
        Integer previous = (Integer) stateHolder.getProperties().get(WORKFLOW_STEP);
        if (enabled() && previous != null && previous == target) return;
        Object oldAnimation = stateHolder.getProperties().remove(WORKFLOW_ANIMATION);
        if (oldAnimation instanceof Animation animation) {
            animation.stop();
        }
        stateHolder.getProperties().put(WORKFLOW_STEP, target);

        for (int index = 0; index < steps.size(); index++) {
            Node step = steps.get(index);
            step.getStyleClass().removeAll("workflow-step-active", "workflow-step-complete");
            if (index + 1 < target) {
                step.getStyleClass().add("workflow-step-complete");
            } else if (index + 1 == target) {
                step.getStyleClass().add("workflow-step-active");
            }
            step.setOpacity(1);
            step.setScaleX(1);
            step.setScaleY(1);
        }
        for (int index = 0; index < lines.size(); index++) {
            Region line = lines.get(index);
            line.getStyleClass().remove("workflow-line-complete");
            if (index + 1 < target) {
                line.getStyleClass().add("workflow-line-complete");
            }
            line.setClip(null);
            line.setVisible(index + 1 < target);
        }

        if (!enabled() || previous == null || previous == target) {
            return;
        }
        if (target < previous) {
            emphasize(steps.get(target - 1));
            return;
        }

        SequentialTransition sequence = new SequentialTransition();
        for (int stepNumber = previous + 1; stepNumber <= target; stepNumber++) {
            Region line = lines.get(stepNumber - 2);
            var progress = new SimpleDoubleProperty(0);
            var clip = new Rectangle();
            clip.widthProperty().bind(line.widthProperty().multiply(progress));
            clip.heightProperty().bind(line.heightProperty());
            line.setClip(clip);
            var fill = new Timeline(new KeyFrame(Duration.millis(200),
                    new KeyValue(progress, 1, Interpolator.EASE_BOTH)));

            Node step = steps.get(stepNumber - 1);
            step.setOpacity(0.55);
            step.setScaleX(0.94);
            step.setScaleY(0.94);
            FadeTransition fade = new FadeTransition(Duration.millis(120), step);
            fade.setToValue(1);
            ScaleTransition scale = new ScaleTransition(Duration.millis(120), step);
            scale.setToX(1);
            scale.setToY(1);
            ParallelTransition reveal = new ParallelTransition(fade, scale);
            reveal.setInterpolator(Interpolator.EASE_OUT);
            sequence.getChildren().addAll(fill, reveal);
        }
        stateHolder.getProperties().put(WORKFLOW_ANIMATION, sequence);
        sequence.setOnFinished(event -> {
            stateHolder.getProperties().remove(WORKFLOW_ANIMATION, sequence);
            lines.forEach(line -> line.setClip(null));
        });
        sequence.play();
    }

    public static void playSuccessFocus(Node anchor) {
        if (!enabled() || anchor == null) {
            return;
        }
        Platform.runLater(() -> {
            StackPane host = findContentHost(anchor);
            if (host == null || anchor.getScene() == null) {
                return;
            }
            Object previousAnimation = anchor.getProperties().remove(SUCCESS_ANIMATION);
            if (previousAnimation instanceof Animation animation) {
                animation.stop();
            }
            Object previousNode = anchor.getProperties().remove(SUCCESS_NODE);
            if (previousNode instanceof Node node && node.getParent() == host) {
                host.getChildren().remove(node);
            }

            Bounds sceneBounds = anchor.localToScene(anchor.getBoundsInLocal());
            Bounds localBounds = host.sceneToLocal(sceneBounds);
            Group focus = new Group();
            focus.setManaged(false);
            focus.setMouseTransparent(true);
            focus.setLayoutX(localBounds.getMaxX() - 20);
            focus.setLayoutY((localBounds.getMinY() + localBounds.getMaxY()) / 2);

            Color accent = Color.web("#1b8298");
            Circle outer = new Circle(7, Color.TRANSPARENT);
            outer.setStroke(accent);
            outer.setStrokeWidth(2);
            Circle inner = new Circle(4, Color.TRANSPARENT);
            inner.setStroke(accent.deriveColor(0, 1, 1, 0.8));
            inner.setStrokeWidth(1.5);
            Circle dot = new Circle(2.4, accent);
            focus.getChildren().addAll(outer, inner, dot);
            host.getChildren().add(focus);

            ScaleTransition outerScale = new ScaleTransition(Duration.millis(360), outer);
            outerScale.setFromX(0.55);
            outerScale.setFromY(0.55);
            outerScale.setToX(2.35);
            outerScale.setToY(2.35);
            outerScale.setInterpolator(Interpolator.EASE_OUT);
            FadeTransition outerFade = new FadeTransition(Duration.millis(360), outer);
            outerFade.setFromValue(0.9);
            outerFade.setToValue(0);

            ScaleTransition innerScale = new ScaleTransition(Duration.millis(300), inner);
            innerScale.setDelay(Duration.millis(55));
            innerScale.setFromX(0.6);
            innerScale.setFromY(0.6);
            innerScale.setToX(2.0);
            innerScale.setToY(2.0);
            innerScale.setInterpolator(Interpolator.EASE_OUT);
            FadeTransition innerFade = new FadeTransition(Duration.millis(300), inner);
            innerFade.setDelay(Duration.millis(55));
            innerFade.setFromValue(0.8);
            innerFade.setToValue(0);

            ScaleTransition dotScale = new ScaleTransition(Duration.millis(150), dot);
            dotScale.setFromX(0.45);
            dotScale.setFromY(0.45);
            dotScale.setToX(1.25);
            dotScale.setToY(1.25);
            dotScale.setAutoReverse(true);
            dotScale.setCycleCount(2);
            FadeTransition dotFade = new FadeTransition(Duration.millis(170), dot);
            dotFade.setDelay(Duration.millis(190));
            dotFade.setToValue(0);

            ParallelTransition pulse = new ParallelTransition(
                    outerScale, outerFade, innerScale, innerFade, dotScale, dotFade);
            anchor.getProperties().put(SUCCESS_ANIMATION, pulse);
            anchor.getProperties().put(SUCCESS_NODE, focus);
            pulse.setOnFinished(event -> {
                host.getChildren().remove(focus);
                anchor.getProperties().remove(SUCCESS_ANIMATION, pulse);
                anchor.getProperties().remove(SUCCESS_NODE, focus);
            });
            pulse.play();
        });
    }

    private static StackPane findContentHost(Node node) {
        StackPane fallback = null;
        Parent parent = node.getParent();
        while (parent != null) {
            if (parent instanceof StackPane stackPane) {
                fallback = stackPane;
                if (stackPane.getStyleClass().contains("content-host")) {
                    return stackPane;
                }
            }
            parent = parent.getParent();
        }
        return fallback;
    }

    private static void animateScale(Node node, double target, double durationMillis) {
        if (!enabled()) {
            return;
        }
        Object previous = node.getProperties().get(BUTTON_ANIMATION);
        if (previous instanceof Animation animation) {
            animation.stop();
        }
        ScaleTransition scale = new ScaleTransition(Duration.millis(durationMillis), node);
        scale.setToX(target);
        scale.setToY(target);
        scale.setInterpolator(Interpolator.EASE_BOTH);
        node.getProperties().put(BUTTON_ANIMATION, scale);
        scale.setOnFinished(event -> {
            if (node.getProperties().get(BUTTON_ANIMATION) == scale) {
                node.getProperties().remove(BUTTON_ANIMATION);
            }
        });
        scale.play();
    }

    private static void reset(Node node) {
        node.setOpacity(1);
        node.setTranslateX(0);
        node.setTranslateY(0);
        node.setScaleX(1);
        node.setScaleY(1);
    }
}
