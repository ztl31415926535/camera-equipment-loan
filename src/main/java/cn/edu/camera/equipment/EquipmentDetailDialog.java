package cn.edu.camera.equipment;

import java.util.List;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Separator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** 管理员端双击器材时的详情弹窗，内容与学生端共用 {@link EquipmentDetailView}。 */
final class EquipmentDetailDialog {

    /** 详情弹窗关闭后由列表页继续执行的动作。 */
    enum Action { NONE, EDIT, DELETE }

    private EquipmentDetailDialog() {
    }

    static Action show(Window owner, Equipment equipment, EquipmentService service) {
        List<EquipmentSpec> specs = List.of();
        String error = null;
        try {
            specs = service.loadSpecs(equipment.id());
        } catch (Exception exception) {
            error = exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
        }

        Dialog<Action> dialog = new Dialog<>();
        dialog.setTitle("器材详情");
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setHeaderText(equipment.assetCode() + " · " + equipment.name());
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().getStylesheets().add(
                EquipmentDetailDialog.class.getResource("/styles/app.css").toExternalForm());

        Button edit = new Button("编辑");
        edit.setId("detailEditButton");
        edit.getStyleClass().add("primary");
        edit.setOnAction(event -> {
            dialog.setResult(Action.EDIT);
            dialog.close();
        });
        Button delete = new Button("删除");
        delete.setId("detailDeleteButton");
        delete.getStyleClass().add("danger");
        delete.setOnAction(event -> {
            dialog.setResult(Action.DELETE);
            dialog.close();
        });
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox actions = new HBox(10, edit, delete, spacer);
        actions.setPadding(new Insets(4, 0, 0, 0));

        VBox content = new VBox(14, EquipmentDetailView.create(equipment, specs, error),
                new Separator(), actions);
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().setPrefWidth(600);
        return dialog.showAndWait().orElse(Action.NONE);
    }
}
