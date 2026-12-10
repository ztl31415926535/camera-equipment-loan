package cn.edu.camera.ui;

import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.TranslateTransition;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ButtonBase;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/** Shared, optional motion effects for the JavaFX interface. */
public final class UiMotion {
    private static final String BUTTON_INSTALLED = "camera.ui.motion.button-installed";
    private static final String BUTTON_ANIMATION = "camera.ui.motion.button-animation";
    private static final Duration PAGE_DURATION = Duration.millis(210);
    private static final Duration PAGE_EXIT_DURATION = Duration.millis(130);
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
        next.setTranslateX(28 * sign);
        next.setScaleX(0.995);
        next.setScaleY(0.995);
        host.getChildren().add(next);

        FadeTransition fadeOut = new FadeTransition(PAGE_EXIT_DURATION, current);
        fadeOut.setToValue(0);
        TranslateTransition moveOut = new TranslateTransition(PAGE_EXIT_DURATION, current);
        moveOut.setToX(-14 * sign);

        FadeTransition fadeIn = new FadeTransition(PAGE_DURATION, next);
        fadeIn.setToValue(1);
        TranslateTransition moveIn = new TranslateTransition(PAGE_DURATION, next);
        moveIn.setToX(0);
        ScaleTransition scaleIn = new ScaleTransition(PAGE_DURATION, next);
        scaleIn.setToX(1);
        scaleIn.setToY(1);

        ParallelTransition transition = new ParallelTransition(
                fadeOut, moveOut, fadeIn, moveIn, scaleIn);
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
        node.setScaleX(0.96);
        node.setScaleY(0.96);
        ScaleTransition scale = new ScaleTransition(Duration.millis(155), node);
        scale.setToX(1);
        scale.setToY(1);
        scale.setInterpolator(Interpolator.EASE_OUT);
        scale.play();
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
