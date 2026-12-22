package cn.edu.camera.booking;

import cn.edu.camera.model.ReservationStatus;
import cn.edu.camera.replacement.ReplacementService;
import cn.edu.camera.ui.UiMotion;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.util.Duration;
import javafx.scene.layout.HBox;

/** Member 2: only the authenticated student's applications and history. */
public class MyBookingsController extends StudentPageController {
    @FXML private ComboBox<StudentFilters.Scope> scope;
    @FXML private ComboBox<StatusFilter> status;
    @FXML private TextField keyword;
    @FXML private TableView<BookingRecord> bookings;
    @FXML private TableColumn<BookingRecord, String> idColumn, equipmentColumn, startColumn, endColumn, returnedColumn, statusColumn;
    @FXML private Button cancelButton, replacementButton, reportFaultButton;
    @FXML private HBox bookingActions;
    @FXML private Label recordCount, detail, reviewDetail, actionHint;
    private final ReplacementService replacements = new ReplacementService(user.username());
    private List<BookingRecord> records = List.of();
    private boolean filtering;
    private boolean revealFirstAffected;
    private final SimpleLongProperty attentionId = new SimpleLongProperty();
    private final Timeline attention = new Timeline();
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private record StatusFilter(String label, ReservationStatus reservationStatus, Predicate<BookingRecord> matches) {
        @Override public String toString() { return label; }
    }

    private static final StatusFilter ALL = new StatusFilter("全部状态", null, booking -> true);
    private static final StatusFilter AFFECTED = new StatusFilter("受故障影响", null, BookingRecord::maintenanceAffected);
    private static final StatusFilter REPORTED = new StatusFilter("已报障", null, BookingRecord::faultReported);

    @FXML private void initialize() {
        scope.getItems().setAll(StudentFilters.Scope.values());
        scope.setValue(StudentFilters.Scope.CURRENT);
        scope.valueProperty().addListener((o, old, value) -> { rebuildStatuses(); filter(); });
        status.valueProperty().addListener((o, old, value) -> { if (!filtering) filter(); });
        keyword.textProperty().addListener((o, old, value) -> filter());
        idColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper("#" + c.getValue().id()));
        equipmentColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().equipmentName()));
        startColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().start().format(DISPLAY)));
        endColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().end().format(DISPLAY)));
        returnedColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().returnedLabel()));
        bookings.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        statusColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(statusLabel(c.getValue())));
        bookings.setRowFactory(table -> {
            var row = new TableRow<BookingRecord>();
            row.styleProperty().bind(Bindings.createStringBinding(() -> {
                var item = row.getItem();
                return item != null && item.id() == attentionId.get() ? "-fx-background-color: #f3dadd;" : "";
            }, row.itemProperty(), attentionId));
            return row;
        });
        bookings.getSelectionModel().selectedItemProperty().addListener((o, old, item) -> updateSelection());
        rebuildStatuses();
        updateSelection();
        refresh();
    }

    public void showAffectedBookings() {
        revealFirstAffected = true;
        if (!busy) revealAffectedBooking();
    }

    private void rebuildStatuses() {
        filtering = true;
        var currentScope = scope.getValue();
        status.getItems().setAll(Arrays.stream(ReservationStatus.values())
                .filter(s -> currentScope == StudentFilters.Scope.ALL
                        || StudentFilters.current(s) == (currentScope == StudentFilters.Scope.CURRENT))
                .map(s -> new StatusFilter(s.label(), s, booking -> true))
                .toList());
        status.getItems().addFirst(ALL);
        if (currentScope != StudentFilters.Scope.HISTORY) status.getItems().add(AFFECTED);
        status.getItems().add(REPORTED);
        status.setValue(ALL);
        filtering = false;
    }

    @FXML private void refresh() {
        refreshBookings("个人预约已更新。", "个人预约读取失败。", false);
    }

    private void refreshAfterAction(String text, boolean resetFilters) {
        refreshBookings(text, text + " 但列表刷新失败，请再次刷新查看。", resetFilters);
    }

    private void refreshBookings(String text, String failure, boolean resetFilters) {
        var previous = bookings.getSelectionModel().getSelectedItem();
        execute(service::loadMyBookings, data -> {
            records = List.copyOf(data);
            if (resetFilters) {
                filtering = true;
                scope.setValue(StudentFilters.Scope.ALL);
                status.setValue(ALL);
                keyword.clear();
                filtering = false;
            }
            filter();
            if (previous != null) bookings.getItems().stream().filter(b -> b.id() == previous.id()).findFirst()
                    .ifPresent(b -> bookings.getSelectionModel().select(b));
            revealAffectedBooking();
            message(text, false);
            if (resetFilters) UiMotion.playSuccessFocus(result);
        }, failure);
    }

    private void revealAffectedBooking() {
        if (!revealFirstAffected) return;
        revealFirstAffected = false;
        var firstAffected = bookings.getItems().stream().filter(BookingRecord::maintenanceAffected).findFirst();
        if (firstAffected.isEmpty()) return;
        var booking = firstAffected.get();
        bookings.getSelectionModel().select(booking);
        bookings.scrollTo(booking);
        if (!UiMotion.enabled()) return;
        long id = booking.id();
        attention.stop();
        attentionId.set(id);
        attention.getKeyFrames().setAll(
                new KeyFrame(Duration.millis(190), event -> attentionId.set(0)),
                new KeyFrame(Duration.millis(340), event -> attentionId.set(id)),
                new KeyFrame(Duration.millis(550), event -> attentionId.set(0)));
        attention.playFromStart();
    }

    private void filter() {
        if (filtering) return;
        var previous = bookings.getSelectionModel().getSelectedItem();
        var selectedStatus = status.getValue() == null ? ALL : status.getValue();
        var matches = StudentFilters.bookings(records, scope.getValue(), selectedStatus.reservationStatus(), keyword.getText());
        bookings.getItems().setAll(matches.stream().filter(selectedStatus.matches()).toList());
        bookings.setPlaceholder(new Label("暂无符合条件的预约"));
        bookings.getSelectionModel().clearSelection();
        if (previous != null) bookings.getItems().stream().filter(b -> b.id() == previous.id()).findFirst()
                .ifPresent(b -> bookings.getSelectionModel().select(b));
        long current = records.stream().filter(b -> StudentFilters.current(b.status())).count();
        recordCount.setText("当前 " + current + " 条 · 历史 " + (records.size() - current) + " 条 · 本次显示 " + bookings.getItems().size() + " 条");
        updateSelection();
    }

    @FXML private void resetFilters() {
        scope.setValue(StudentFilters.Scope.CURRENT);
        status.setValue(ALL);
        keyword.clear();
        filter();
    }

    @FXML private void cancel() {
        var selected = bookings.getSelectionModel().getSelectedItem();
        if (selected == null || !cancellable(selected)) return;
        var dialog = new Alert(Alert.AlertType.CONFIRMATION,
                "取消申请 #" + selected.id() + "？取消后仍可在历史记录中查看。", ButtonType.OK, ButtonType.CANCEL);
        dialog.initOwner(bookings.getScene().getWindow());
        dialog.setHeaderText("确认取消预约");
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        execute(() -> { service.cancel(selected.id()); return selected.id(); },
                id -> refreshAfterAction("申请 #" + id + " 已取消。", true), "取消结果未确认，请刷新核实。");
    }

    @FXML private void replaceEquipment() {
        var selected = bookings.getSelectionModel().getSelectedItem();
        if (busy || disposed || selected == null || !replaceable(selected)) return;
        new StudentReplacementDialog(bookings.getScene().getWindow(), selected, replacements,
                () -> refreshAfterAction("换机成功，预约已恢复为已批准。", true)).show();
    }

    @FXML private void reportEquipmentFault() {
        var selected = bookings.getSelectionModel().getSelectedItem();
        if (busy || disposed || selected == null || selected.status() != ReservationStatus.CHECKED_OUT) return;
        var dialog = new Dialog<String>();
        dialog.initOwner(bookings.getScene().getWindow());
        dialog.setTitle("器材报障");
        dialog.setHeaderText("预约 #" + selected.id() + " · " + selected.assetCode() + " · " + selected.equipmentName());
        var input = new TextArea();
        input.setId("studentFaultReason");
        input.setPromptText("描述遇到的故障（最多 500 字）");
        input.setWrapText(true);
        input.setPrefRowCount(4);
        var submit = new ButtonType("提交报障", ButtonBar.ButtonData.OK_DONE);
        var pane = dialog.getDialogPane();
        pane.getStylesheets().add(getClass().getResource("/styles/app.css").toExternalForm());
        pane.getButtonTypes().addAll(submit, ButtonType.CANCEL);
        pane.setPrefWidth(520);
        pane.setContent(new javafx.scene.layout.VBox(10, input,
                new Label("提交后由管理员确认，预约仍按原流程归还。")));
        var button = (Button)pane.lookupButton(submit);
        button.setId("studentFaultSubmit");
        button.getStyleClass().add("primary");
        button.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            String value = input.getText().strip();
            return value.isEmpty() || value.codePointCount(0, value.length()) > 500;
        }, input.textProperty()));
        dialog.setResultConverter(type -> type == submit ? input.getText() : null);
        dialog.showAndWait().ifPresent(reason -> execute(
                () -> replacements.submitStudentFault(selected.id(), reason),
                created -> refreshAfterAction(created ? "已提交报障，等待管理员确认。" : "该预约已有报障等待管理员确认。", false),
                "报障未完成。"));
    }

    private boolean cancellable(BookingRecord item) {
        return item.status() == ReservationStatus.PENDING || item.status() == ReservationStatus.REPLACEMENT_REQUIRED;
    }

    private boolean replaceable(BookingRecord item) {
        return item.status() == ReservationStatus.REPLACEMENT_REQUIRED
                && item.end().isAfter(java.time.LocalDateTime.now());
    }

    private void updateSelection() {
        var item = bookings.getSelectionModel().getSelectedItem();
        cancelButton.setDisable(busy || item == null || !cancellable(item));
        replacementButton.setDisable(busy || item == null || !replaceable(item));
        boolean canReport = item != null && item.status() == ReservationStatus.CHECKED_OUT;
        reportFaultButton.setVisible(canReport);
        reportFaultButton.setManaged(canReport);
        reportFaultButton.setDisable(busy || !canReport);
        boolean canCancel = item != null && cancellable(item);
        boolean canReplace = item != null && replaceable(item);
        showAction(cancelButton, canCancel);
        showAction(replacementButton, canReplace);
        bookingActions.setVisible(canCancel || canReplace || canReport);
        bookingActions.setManaged(bookingActions.isVisible());
        if (item == null) {
            detail.setText("预约详情");
            reviewDetail.setText("审批意见：—");

            actionHint.setText("");
            return;
        }
        detail.setText("预约 #" + item.id() + " · " + statusLabel(item) + " · " + item.equipmentName() + " · " + item.assetCode() + "\n"
                + item.start().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + " → "
                + item.end().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + "\n借用用途：" + item.purpose());
        reviewDetail.setText("审批意见：" + note(item.reviewNote()));

        actionHint.setText(switch (item.status()) {
            case PENDING -> item.maintenanceAffected()
                    ? "器材正在维修，申请仍待审批。可取消后重新选择器材。"
                    : "申请已提交，正在等待审批。如不再需要，可取消申请。";
            case APPROVED -> "申请已批准，请按约定时间联系管理员领用。";
            case CHECKED_OUT -> "器材已领用，请按时归还。发现故障可提交报障。";
            case REPLACEMENT_REQUIRED -> replaceable(item)
                    ? "原器材发生故障，请选择替代器材并确认。原借还时间保持不变。"
                    : "原借还时段已结束，可取消这条待换机预约并重新申请。";
            case RETURNED -> "借还已完成。";
            case REJECTED -> "申请未通过，请查看审批意见后调整借用安排。";
            case CANCELLED -> "申请已取消，记录保留供查询。";
        });
    }

    private void showAction(Button button, boolean allowed) {
        button.setVisible(allowed);
        button.setManaged(allowed);
        button.setDisable(busy || !allowed);
    }

    private static String note(String value) { return value == null || value.isBlank() ? "暂无" : value; }
    private static String statusLabel(BookingRecord booking) {
        return booking.statusText() + (booking.faultReported() ? " · 已报障" : "");
    }

    @Override protected void setBusy(boolean value) { super.setBusy(value); updateSelection(); }

    @Override public void close() {
        attention.stop();
        attentionId.set(0);
        super.close();
    }
}
