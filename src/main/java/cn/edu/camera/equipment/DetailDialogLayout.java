package cn.edu.camera.equipment;

import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.ScrollPane;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * 详情弹窗是异步加载的：Dialog 显示时只量到“正在读取…”占位内容，加载完成后窗口不会自动变大。
 * 这里在内容更新后按真实内容重新计算窗口大小，并在屏幕较矮时只滚动正文。
 */
public final class DetailDialogLayout {
    private static final String WRAPPED = "detailDialogFitWrapped";
    private static final String ORIGINAL = "detailDialogFitOriginal";

    private DetailDialogLayout() {
    }

    /** 在 show() 之前设置首选宽度，避免加载占位内容把初始窗口压得过窄。 */
    public static void prepare(Dialog<?> dialog, Window owner, double preferredWidth) {
        Rectangle2D screen = screenFor(owner);
        dialog.getDialogPane().setPrefWidth(Math.min(preferredWidth, screen.getWidth() - 24));
    }

    /** 在首次显示以及每次异步替换正文后调用；窗口会围绕所属窗口居中并保持在可用屏幕内。 */
    public static void fit(Dialog<?> dialog, Window owner) {
        DialogPane pane = dialog.getDialogPane();
        if (pane.getScene() == null || !(pane.getScene().getWindow() instanceof Stage window)) {
            return;
        }
        Window reference = owner != null ? owner : window;
        Rectangle2D screen = screenFor(reference);
        Node content = pane.getContent();
        if (content instanceof ScrollPane scroller && Boolean.TRUE.equals(scroller.getProperties().get(WRAPPED))) {
            Node original = (Node) scroller.getProperties().get(ORIGINAL);
            scroller.setContent(null);
            pane.setContent(original);
            content = original;
        }
        double availableWidth = screen.getWidth() - 24;
        double width = pane.getPrefWidth() > 0 ? pane.getPrefWidth() : 600;
        pane.setPrefWidth(Math.min(width, availableWidth));
        pane.applyCss();
        double decoration = Math.max(0, window.getHeight() - pane.getHeight());
        double maxPaneHeight = Math.max(180, screen.getHeight() - decoration - 24);
        double preferredHeight = pane.prefHeight(pane.getPrefWidth());
        if (content != null && preferredHeight > maxPaneHeight) {
            double contentHeight = content.prefHeight(pane.getPrefWidth());
            double nonContentHeight = Math.max(0, preferredHeight - contentHeight);
            pane.setContent(null);
            ScrollPane scroller = new ScrollPane(content);
            scroller.getStyleClass().add("detail-dialog-scroll");
            scroller.setFitToWidth(true);
            scroller.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            scroller.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
            scroller.setPrefViewportHeight(Math.max(80, maxPaneHeight - nonContentHeight - 8));
            scroller.getProperties().put(WRAPPED, true);
            scroller.getProperties().put(ORIGINAL, content);
            pane.setContent(scroller);
            pane.applyCss();
        }
        window.sizeToScene();
        double centeredX = reference.getX() + (reference.getWidth() - window.getWidth()) / 2;
        double centeredY = reference.getY() + (reference.getHeight() - window.getHeight()) / 2;
        window.setX(Math.max(screen.getMinX(), Math.min(centeredX, screen.getMaxX() - window.getWidth())));
        window.setY(Math.max(screen.getMinY(), Math.min(centeredY, screen.getMaxY() - window.getHeight())));
    }

    private static Rectangle2D screenFor(Window reference) {
        if (reference != null && reference.getWidth() > 0 && reference.getHeight() > 0) {
            return Screen.getScreensForRectangle(reference.getX(), reference.getY(), reference.getWidth(), reference.getHeight())
                    .stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();
        }
        return Screen.getPrimary().getVisualBounds();
    }
}
