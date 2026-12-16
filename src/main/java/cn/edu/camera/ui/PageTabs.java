package cn.edu.camera.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.Transition;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.util.Duration;

/** A sliding page tab behind the visible navigation buttons. */
public final class PageTabs extends HBox {
    private final Region tab = backdrop("nav-indicator");
    private final Region hover = backdrop("nav-hover");
    private final FadeTransition fade = new FadeTransition(Duration.millis(100), hover);
    private Button active;
    private Transition slide;
    private boolean animate;

    public PageTabs() {
        hover.setOpacity(0);
        getChildren().addAll(hover, tab);
    }

    private static Region backdrop(String style) {
        Region region = new Region();
        region.getStyleClass().add(style);
        region.setMouseTransparent(true);
        region.setManaged(false);
        return region;
    }

    public boolean isActive(Button button) {
        return active == button;
    }

    /** Return the direction in visual order, including when some buttons are hidden. */
    public int select(Button button) {
        int direction = 0;
        if (active == null) {
            for (var child : getChildren()) {
                if (child instanceof Button item) {
                    item.hoverProperty().addListener((obs, old, over) -> preview(item, over));
                }
            }
        } else {
            direction = Integer.compare(getChildren().indexOf(button), getChildren().indexOf(active));
            active.getStyleClass().remove("active-nav");
        }
        fade.stop();
        hover.setOpacity(0);
        active = button;
        button.getStyleClass().add("active-nav");
        animate = direction != 0 && UiMotion.enabled() && tab.getWidth() > 0;
        requestLayout();
        return direction;
    }

    private void preview(Button button, boolean over) {
        if (button == active) return;
        fade.stop();
        if (over) {
            hover.resizeRelocate(button.getLayoutX(), button.getLayoutY() + 2,
                    button.getWidth(), button.getHeight() - 6);
        }
        if (UiMotion.enabled()) {
            fade.setToValue(over ? 1 : 0);
            fade.playFromStart();
        } else {
            hover.setOpacity(over ? 1 : 0);
        }
    }

    @Override protected void layoutChildren() {
        super.layoutChildren();
        if (active == null || active.getWidth() <= 0) return;
        // Use layout coordinates, not the scaled bounds of a button being pressed.
        if (animate) {
            animate = false;
            double fromX = tab.getLayoutX(), fromWidth = tab.getWidth();
            if (slide != null) slide.stop();
            slide = new Transition() {
                { setCycleDuration(Duration.millis(160)); setInterpolator(Interpolator.EASE_BOTH); }
                @Override protected void interpolate(double progress) {
                    positionTab(fromX, fromWidth, progress);
                }
            };
            slide.setOnFinished(event -> slide = null);
            slide.play();
        } else if (slide == null) {
            positionTab(0, 0, 1);
        }
    }

    private void positionTab(double fromX, double fromWidth, double progress) {
        double x = active.getLayoutX() - 10;
        double width = active.getWidth() + 20;
        tab.resizeRelocate(fromX + (x - fromX) * progress, active.getLayoutY(),
                fromWidth + (width - fromWidth) * progress, active.getHeight());
    }
}
