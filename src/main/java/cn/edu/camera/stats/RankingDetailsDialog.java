package cn.edu.camera.stats;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.equipment.Equipment;
import cn.edu.camera.equipment.EquipmentDetailView;
import cn.edu.camera.equipment.EquipmentSpec;
import cn.edu.camera.equipment.EquipmentSpecRepository;
import java.sql.SQLException;
import java.util.List;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Window;

/** 同型号榜单的只读详情，复用器材模块的详情视图。 */
public final class RankingDetailsDialog {
    private RankingDetailsDialog() {}

    public static void show(Window owner, StatisticsService.EquipmentRank rank, UserSession viewer) {
        if (owner == null) return;
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(owner);
        dialog.setTitle("热门器材详情");
        dialog.setHeaderText(StatisticsCopy.equipmentTitle(rank.name(), rank.model()));
        var dialogPane = dialog.getDialogPane();
        dialogPane.getButtonTypes().add(ButtonType.CLOSE);
        dialogPane.getStylesheets().addAll(
                RankingDetailsDialog.class.getResource("/styles/app.css").toExternalForm(),
                RankingDetailsDialog.class.getResource("/styles/stats-ux.css").toExternalForm());

        Rectangle2D screen = Screen.getScreensForRectangle(owner.getX(), owner.getY(), owner.getWidth(), owner.getHeight())
                .stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();
        dialogPane.setPrefWidth(Math.min(644, screen.getWidth() - 24));
        var loading = new Label("正在读取器材详情…");
        loading.getStyleClass().add("muted");
        var detail = new VBox(loading);
        dialogPane.setContent(detailCard(rank, detail));
        dialog.setOnShown(event -> BackgroundTasks.run("ranking-details", () -> load(rank, viewer), data -> {
            if (!dialog.isShowing()) return;
            if (data == null) {
                showMessage(detail, "器材资料已变化，请刷新榜单。");
            } else {
                detail.getChildren().setAll(EquipmentDetailView.create(data.asset(), data.specs(), data.specError()));
            }
            fitToScreen(dialogPane, owner, screen);
        }, error -> {
            if (!dialog.isShowing()) return;
            showMessage(detail, "器材详情读取失败，请稍后重试。");
            fitToScreen(dialogPane, owner, screen);
        }));
        dialog.show();
    }

    private static VBox detailCard(StatisticsService.EquipmentRank rank, VBox detail) {
        String availability = rank.equipmentId() == 0 ? " · 该型号暂无可借器材" : "";
        var summary = new Label("类别：" + StatisticsCopy.categoryLabel(rank.category())
                + " · 借用 " + StatisticsCopy.borrowTimesText(rank.count())
                + " · 同型号器材资料" + availability);
        summary.getStyleClass().add("status-strip");
        summary.setWrapText(true);
        summary.setMaxWidth(Double.MAX_VALUE);
        var card = new VBox(14, summary, detail);
        card.getStyleClass().add("section-card");
        return card;
    }

    private static void showMessage(VBox detail, String text) {
        var message = new Label(text);
        message.getStyleClass().add("muted");
        message.setWrapText(true);
        detail.getChildren().setAll(message);
    }

    private static void fitToScreen(DialogPane pane, Window owner, Rectangle2D screen) {
        var window = pane.getScene().getWindow();
        pane.applyCss();
        double width = pane.getPrefWidth();
        double decoration = Math.max(0, window.getHeight() - pane.getHeight());
        double maxPaneHeight = screen.getHeight() - decoration - 24;
        double preferredHeight = pane.prefHeight(width);
        if (preferredHeight > maxPaneHeight) {
            // Keep the full card visible when it fits. Only content taller than the screen needs scrolling.
            var card = pane.getContent();
            double nonCardHeight = preferredHeight - card.prefHeight(Math.max(0, card.getLayoutBounds().getWidth()));
            pane.setContent(null);
            var scroller = new ScrollPane(card);
            scroller.setFitToWidth(true);
            scroller.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            scroller.setPrefViewportHeight(Math.max(80, maxPaneHeight - nonCardHeight - 8));
            pane.setContent(scroller);
        }
        window.sizeToScene();
        window.setX(Math.max(screen.getMinX(),
                Math.min(owner.getX() + (owner.getWidth() - window.getWidth()) / 2,
                        screen.getMaxX() - window.getWidth())));
        window.setY(Math.max(screen.getMinY(),
                Math.min(owner.getY() + (owner.getHeight() - window.getHeight()) / 2,
                        screen.getMaxY() - window.getHeight())));
    }

    private static Detail load(StatisticsService.EquipmentRank rank, UserSession viewer) throws SQLException {
        var item = new StatisticsService().rankedAsset(rank, viewer);
        if (item.isEmpty()) return null;
        var asset = item.get();
        try {
            return new Detail(asset, new EquipmentSpecRepository().findFor(asset.id()), null);
        } catch (SQLException exception) {
            return new Detail(asset, List.of(), "技术参数暂时无法读取。");
        }
    }

    private record Detail(Equipment asset, List<EquipmentSpec> specs, String specError) {}
}
