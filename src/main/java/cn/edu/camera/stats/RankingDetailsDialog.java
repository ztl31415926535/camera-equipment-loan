package cn.edu.camera.stats;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.equipment.Equipment;
import cn.edu.camera.equipment.EquipmentDetailView;
import cn.edu.camera.equipment.EquipmentService;
import cn.edu.camera.equipment.EquipmentSpec;
import cn.edu.camera.equipment.EquipmentSpecRepository;
import java.sql.SQLException;
import java.util.List;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** 同型号榜单的只读详情，复用器材模块的详情视图。 */
public final class RankingDetailsDialog {
    private RankingDetailsDialog() {}

    public static void show(Window owner, StatisticsService.EquipmentRank rank, UserSession viewer) {
        if (owner == null) return;
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(owner);
        dialog.setTitle("热门器材详情");
        dialog.setHeaderText(rank.name());
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().getStylesheets().add(
                RankingDetailsDialog.class.getResource("/styles/app.css").toExternalForm());

        var summary = new Label(EquipmentService.categoryLabel(rank.category()) + " · " + rank.model()
                + " · 借用 " + rank.count() + " 次");
        summary.setWrapText(true);
        var detail = new VBox(new Label("正在读取器材详情…"));
        var pane = new ScrollPane(new VBox(12, summary, detail));
        pane.setFitToWidth(true);
        pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        pane.setPrefViewportWidth(565);
        pane.setMaxHeight(510);
        dialog.getDialogPane().setContent(pane);
        dialog.setOnShown(event -> BackgroundTasks.run("ranking-details", () -> load(rank, viewer), data -> {
            if (!dialog.isShowing()) return;
            if (data == null) {
                detail.getChildren().setAll(new Label("器材资料已变化，请刷新榜单。"));
            } else {
                detail.getChildren().setAll(new Label("同型号器材示例"),
                        EquipmentDetailView.create(data.asset(), data.specs(), data.specError()));
            }
        }, error -> {
            if (dialog.isShowing()) detail.getChildren().setAll(new Label("器材详情读取失败，请稍后重试。"));
        }));
        dialog.show();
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
