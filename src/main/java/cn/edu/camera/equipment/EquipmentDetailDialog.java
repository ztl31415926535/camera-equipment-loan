package cn.edu.camera.equipment;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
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

    private record DetailLoad(List<EquipmentSpec> specs, boolean definitionsInitialized, String error) {
    }

    private EquipmentDetailDialog() {
    }

    /**
     * 打开详情弹窗。参数和参数定义在后台读取，加载期间禁用“编辑”“删除”，
     * 失败时可在弹窗内重试或直接关闭，不阻塞 JavaFX 应用线程。
     */
    static Action show(Window owner, Equipment equipment, EquipmentService service) {
        Dialog<Action> dialog = new Dialog<>();
        dialog.setTitle("器材详情");
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setHeaderText(equipment.assetCode() + " · " + equipment.name());
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().getStylesheets().addAll(
                EquipmentDetailDialog.class.getResource("/styles/app.css").toExternalForm(),
                EquipmentDetailDialog.class.getResource("/styles/equipment-ux.css").toExternalForm());
        dialog.getDialogPane().getStyleClass().add("equipment-ux-dialog");

        Button edit = new Button("编辑");
        edit.setId("detailEditButton");
        edit.getStyleClass().add("primary");
        edit.setDisable(true);
        edit.setOnAction(event -> {
            dialog.setResult(Action.EDIT);
            dialog.close();
        });
        Button delete = new Button("删除");
        delete.setId("detailDeleteButton");
        delete.getStyleClass().add("danger");
        delete.setDisable(true);
        delete.setOnAction(event -> {
            dialog.setResult(Action.DELETE);
            dialog.close();
        });
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox actions = new HBox(10, edit, delete, spacer);
        actions.setPadding(new Insets(4, 0, 0, 0));

        Label loadingLabel = new Label("正在读取器材详情…");
        loadingLabel.setId("detailLoadingLabel");
        loadingLabel.setStyle("-fx-text-fill: #60758a;");
        VBox detailHolder = new VBox(8);
        detailHolder.getChildren().setAll(loadingLabel);

        VBox content = new VBox(14, detailHolder, new Separator(), actions);
        dialog.getDialogPane().setContent(content);
        DetailDialogLayout.prepare(dialog, owner, 600);

        AtomicReference<Task<DetailLoad>> activeTask = new AtomicReference<>();
        final Runnable[] startLoadRef = new Runnable[1];
        java.util.function.Consumer<String> showFailure = message -> {
            Button retry = new Button("重试加载");
            retry.setId("detailRetryButton");
            retry.setOnAction(event -> startLoadRef[0].run());
            VBox failureBox = new VBox(10,
                    EquipmentDetailView.create(equipment, List.of(), message, false), retry);
            detailHolder.getChildren().setAll(failureBox);
            edit.setDisable(true);
            delete.setDisable(true);
            DetailDialogLayout.fit(dialog, owner);
        };

        Runnable startLoad = () -> {
            edit.setDisable(true);
            delete.setDisable(true);
            loadingLabel.setText("正在读取器材详情…");
            detailHolder.getChildren().setAll(loadingLabel);
            Task<DetailLoad> task = new Task<>() {
                @Override
                protected DetailLoad call() {
                    try {
                        List<EquipmentSpec> specs = service.loadSpecs(equipment.id());
                        boolean initialized = !service.specDefinitions().isEmpty();
                        return new DetailLoad(specs, initialized, null);
                    } catch (Exception exception) {
                        return new DetailLoad(List.of(), false,
                                EquipmentDetailView.describeSpecError(exception));
                    }
                }
            };
            activeTask.set(task);
            task.setOnSucceeded(event -> {
                if (activeTask.get() != task || !dialog.isShowing()) {
                    return;
                }
                DetailLoad load = task.getValue();
                if (load == null || load.error() != null) {
                    showFailure.accept(load == null ? "未知错误" : load.error());
                    return;
                }
                detailHolder.getChildren().setAll(EquipmentDetailView.create(
                        equipment, load.specs(), null, load.definitionsInitialized()));
                edit.setDisable(false);
                delete.setDisable(false);
                // 窗口必须先按加载占位显示；替换为完整参数后重新量高，否则底部内容会被裁掉。
                DetailDialogLayout.fit(dialog, owner);
            });
            task.setOnFailed(event -> {
                if (activeTask.get() != task || !dialog.isShowing()) {
                    return;
                }
                Throwable exception = task.getException();
                showFailure.accept(EquipmentDetailView.describeSpecError(exception));
            });
            Thread thread = new Thread(task, "equipment-detail-loader");
            thread.setDaemon(true);
            thread.start();
        };
        startLoadRef[0] = startLoad;
        dialog.setOnShown(event -> {
            startLoad.run();
            DetailDialogLayout.fit(dialog, owner);
        });
        dialog.setOnHidden(event -> {
            Task<DetailLoad> task = activeTask.get();
            if (task != null) {
                task.cancel();
            }
        });
        return dialog.showAndWait().orElse(Action.NONE);
    }
}
