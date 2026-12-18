package cn.edu.camera.booking;

import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.replacement.EquipmentItem;
import cn.edu.camera.replacement.ReplacementService;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/** Select a replacement for the student's existing booking and keep retries in the same window. */
final class StudentReplacementDialog {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ReplacementService service;
    private final long reservationId;
    private final Runnable completed;
    private final Dialog<Void> dialog = new Dialog<>();
    private final TableView<EquipmentItem> table = new TableView<>();
    private final Label original = new Label();
    private final Label schedule = new Label();
    private final Label status = new Label();
    private final Button refresh = new Button("刷新备机");
    private final Button confirm;
    private final Button back;
    private ReplacementService.ReplacementOptions options;
    private boolean loading;
    private boolean submitting;

    StudentReplacementDialog(Window owner, BookingRecord booking, ReplacementService service, Runnable completed) {
        this.service = service;
        this.reservationId = booking.id();
        this.completed = completed;

        if (owner != null) dialog.initOwner(owner);
        dialog.setTitle("选择替代器材");
        dialog.setHeaderText("预约 #" + booking.id() + " 的替代器材");
        dialog.setResizable(true);
        var pane = dialog.getDialogPane();
        pane.setPrefWidth(owner == null ? 720 : Math.min(780, Math.max(620, owner.getWidth() - 52)));
        var closeType = new ButtonType("返回", ButtonBar.ButtonData.CANCEL_CLOSE);
        var confirmType = new ButtonType("确认换机", ButtonBar.ButtonData.OK_DONE);
        pane.getButtonTypes().addAll(closeType, confirmType);
        pane.getStylesheets().addAll(
                StudentReplacementDialog.class.getResource("/styles/app.css").toExternalForm(),
                StudentReplacementDialog.class.getResource("/styles/student.css").toExternalForm());
        back = (Button) pane.lookupButton(closeType);
        confirm = (Button) pane.lookupButton(confirmType);
        confirm.setId("replacementPickerConfirm");
        confirm.getStyleClass().add("primary");
        confirm.setDefaultButton(false);
        confirm.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            event.consume();
            confirm();
        });
        dialog.setOnCloseRequest(event -> {
            if (submitting) event.consume();
        });

        original.setWrapText(true);
        original.getStyleClass().add("section-title");
        schedule.setWrapText(true);
        schedule.getStyleClass().add("muted");
        original.setText("原器材 · " + booking.assetCode() + " · " + booking.equipmentName());
        schedule.setText("原借还时间 · " + booking.start().format(TIME) + " 至 " + booking.end().format(TIME));
        var summary = new VBox(6, original, schedule);
        summary.getStyleClass().add("detail-card");

        var title = new Label("可用替代器材");
        title.getStyleClass().add("section-title");
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        refresh.setId("replacementPickerRefresh");
        refresh.setOnAction(event -> reload());
        var header = new HBox(10, title, spacer, refresh);
        header.setAlignment(Pos.CENTER_LEFT);

        table.setId("replacementPickerTable");
        table.setPrefHeight(255);
        table.setMinHeight(140);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setPlaceholder(new Label("暂无可选择的备机。"));
        table.getColumns().setAll(List.of(
                column("资产编号", 118, EquipmentItem::assetCode),
                column("器材名称", 275, EquipmentItem::name),
                column("型号", 180, EquipmentItem::modelCode)));
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> updateControls());

        status.setId("replacementPickerStatus");
        status.setWrapText(true);
        status.setMaxWidth(Double.MAX_VALUE);
        status.getStyleClass().add("status-strip");
        var content = new VBox(12, summary, header, table, status);
        VBox.setVgrow(table, Priority.ALWAYS);
        pane.setContent(content);

        updateControls();
        dialog.setOnShown(event -> reload());
    }

    void show() { dialog.show(); }

    private void reload() {
        if (loading || submitting || !dialog.isShowing()) return;
        loading = true;
        options = null;
        table.getItems().clear();
        status.setText("正在查询符合原借还时段的同型号备机…");
        updateControls();
        BackgroundTasks.run("student-replacement-options", () -> service.loadReplacementOptions(reservationId), data -> {
            loading = false;
            if (!dialog.isShowing()) return;
            applyOptions(data);
        }, error -> {
            loading = false;
            if (!dialog.isShowing()) return;
            status.setText(error instanceof IllegalArgumentException ? error.getMessage()
                    : "备机查询失败，请稍后点击刷新备机。");
            updateControls();
        });
    }

    private void applyOptions(ReplacementService.ReplacementOptions data) {
        options = data;
        var booking = data.reservation();
        original.setText("原器材 · " + booking.oldAssetCode() + " · " + booking.oldEquipmentName());
        schedule.setText("原借还时间 · " + booking.start().format(TIME) + " 至 " + booking.end().format(TIME));
        table.getSelectionModel().clearSelection();
        table.getItems().setAll(data.candidates());
        status.setText(data.candidates().isEmpty()
                ? "暂无符合原借还时段的同型号器材。可稍后刷新，或返回查看预约。"
                : "请选择一件备机。确认时会再次核查可用性，原借还时间保持不变。");
        updateControls();
    }

    private void confirm() {
        var item = table.getSelectionModel().getSelectedItem();
        if (loading || submitting || options == null || item == null) return;
        long originalId = options.reservation().oldEquipmentId();
        submitting = true;
        status.setText("正在核对占用并确认换机…");
        updateControls();
        BackgroundTasks.run("student-replacement-confirm", () -> {
            service.replace(reservationId, originalId, item.id(), "学生确认同型号故障换机");
            return null;
        }, ignored -> {
            submitting = false;
            if (!dialog.isShowing()) return;
            dialog.close();
            completed.run();
        }, error -> {
            submitting = false;
            if (!dialog.isShowing()) return;
            options = null;
            table.getItems().clear();
            status.setText(error instanceof IllegalArgumentException
                    ? error.getMessage() + " 请刷新备机后重新选择。"
                    : "换机结果暂未确认。请刷新备机核对预约后再继续。");
            updateControls();
        });
    }

    private void updateControls() {
        refresh.setDisable(loading || submitting);
        back.setDisable(submitting);
        table.setDisable(loading || submitting);
        confirm.setDisable(loading || submitting || options == null || table.getSelectionModel().getSelectedItem() == null);
    }

    private static TableColumn<EquipmentItem, String> column(String title, double width, Function<EquipmentItem, String> value) {
        var column = new TableColumn<EquipmentItem, String>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }
}
