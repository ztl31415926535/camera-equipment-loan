package cn.edu.camera.booking;

import cn.edu.camera.model.ReservationStatus;
import cn.edu.camera.replacement.EquipmentItem;
import cn.edu.camera.replacement.ReplacementService;
import cn.edu.camera.ui.UiMotion;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.util.StringConverter;

/** Member 2: only the authenticated student's applications and history. */
public class MyBookingsController extends StudentPageController {
    @FXML private ComboBox<StudentFilters.Scope> scope;
    @FXML private ComboBox<ReservationStatus> status;
    @FXML private TextField keyword;
    @FXML private TableView<BookingRecord> bookings;
    @FXML private TableColumn<BookingRecord, String> idColumn, equipmentColumn, startColumn, endColumn, returnedColumn, statusColumn;
    @FXML private Button cancelButton, replacementButton;
    @FXML private HBox bookingActions;
    @FXML private Label recordCount, detail, reviewDetail, actionHint;
    private final ReplacementService replacements = new ReplacementService(user.username());
    private List<BookingRecord> records = List.of();
    private boolean filtering;
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    @FXML private void initialize() {
        scope.getItems().setAll(StudentFilters.Scope.values());
        scope.setValue(StudentFilters.Scope.CURRENT);
        status.setConverter(new StringConverter<>() {
            @Override public String toString(ReservationStatus value) { return value == null ? "全部状态" : statusText(value); }
            @Override public ReservationStatus fromString(String text) { return null; }
        });
        scope.valueProperty().addListener((o, old, value) -> { rebuildStatuses(); filter(); });
        status.valueProperty().addListener((o, old, value) -> { if (!filtering) filter(); });
        keyword.textProperty().addListener((o, old, value) -> filter());
        idColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper("#" + c.getValue().id()));
        equipmentColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().equipmentName()));
        startColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().start().format(DISPLAY)));
        endColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().end().format(DISPLAY)));
        returnedColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().returnedLabel()));
        bookings.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        statusColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().statusText()));
        bookings.setPlaceholder(new Label("暂无预约"));
        bookings.getSelectionModel().selectedItemProperty().addListener((o, old, item) -> updateSelection());
        rebuildStatuses();
        updateSelection();
        refresh();
    }

    private void rebuildStatuses() {
        filtering = true;
        status.getItems().setAll(Arrays.stream(ReservationStatus.values()).filter(s -> scope.getValue() == StudentFilters.Scope.ALL
                || StudentFilters.current(s) == (scope.getValue() == StudentFilters.Scope.CURRENT)).toList());
        status.getItems().addFirst(null);
        status.setValue(null);
        filtering = false;
    }

    @FXML private void refresh() { refreshWithMessage("个人预约已更新。", false); }

    private void refreshWithMessage(String text, boolean completedAction) {
        var previous = bookings.getSelectionModel().getSelectedItem();
        execute(service::loadMyBookings, data -> {
            records = List.copyOf(data);
            if (completedAction) {
                filtering = true;
                scope.setValue(StudentFilters.Scope.ALL);
                status.setValue(null);
                keyword.clear();
                filtering = false;
            }
            filter();
            if (previous != null) bookings.getItems().stream().filter(b -> b.id() == previous.id()).findFirst()
                    .ifPresent(b -> bookings.getSelectionModel().select(b));
            message(text, false);
            if (completedAction) UiMotion.playSuccessFocus(result);
        }, completedAction ? text + " 但列表刷新失败，请再次刷新查看。" : "个人预约读取失败。");
    }

    private void filter() {
        if (filtering) return;
        var previous = bookings.getSelectionModel().getSelectedItem();
        bookings.getItems().setAll(StudentFilters.bookings(records, scope.getValue(), status.getValue(), keyword.getText()));
        bookings.getSelectionModel().clearSelection();
        if (previous != null) bookings.getItems().stream().filter(b -> b.id() == previous.id()).findFirst()
                .ifPresent(b -> bookings.getSelectionModel().select(b));
        long current = records.stream().filter(b -> StudentFilters.current(b.status())).count();
        recordCount.setText("当前 " + current + " 条 · 历史 " + (records.size() - current) + " 条 · 本次显示 " + bookings.getItems().size() + " 条");
        updateSelection();
    }

    @FXML private void resetFilters() {
        scope.setValue(StudentFilters.Scope.CURRENT);
        status.setValue(null);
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
                id -> refreshWithMessage("申请 #" + id + " 已取消。", true), "取消结果未确认，请刷新核实。");
    }

    @FXML private void replaceEquipment() {
        var selected = bookings.getSelectionModel().getSelectedItem();
        if (selected == null || !replaceable(selected)) return;
        execute(() -> new ReplacementOptions(replacements.originalEquipment(selected.id()), replacements.candidates(selected.id())), data -> {
            if (data.items().isEmpty()) {
                message("暂时没有符合原时段的同型号替代器材。可稍后刷新，或联系管理员处理；也可取消申请。", true);
                return;
            }
            var dialog = new ChoiceDialog<>(data.items().getFirst(), data.items());
            dialog.initOwner(bookings.getScene().getWindow());
            dialog.setTitle("选择替代器材");
            dialog.setHeaderText("预约 #" + selected.id() + " · " + selected.equipmentName()
                    + "\n借还时间不变，确认后将重新核查可用状态。");
            dialog.setContentText("替代器材");
            dialog.showAndWait().ifPresent(item -> execute(() -> {
                replacements.replace(selected.id(), data.original(), item.id(), "学生确认同型号故障换机");
                return null;
            }, ignored -> refreshWithMessage("换机成功，预约已恢复为已批准。", true), "换机未成功，请刷新后重新选择。"));
        }, "替代器材读取失败。");
    }

    private record ReplacementOptions(long original, List<EquipmentItem> items) {}
    private boolean cancellable(BookingRecord item) {
        return item.status() == ReservationStatus.PENDING || item.status() == ReservationStatus.REPLACEMENT_REQUIRED;
    }

    private boolean replaceable(BookingRecord item) {
        return item.status() == ReservationStatus.REPLACEMENT_REQUIRED
                && item.end().isAfter(java.time.LocalDateTime.now());
    }

    private void updateSelection() {
        var item = bookings.getSelectionModel().getSelectedItem();
        boolean canCancel = item != null && cancellable(item);
        boolean canReplace = item != null && replaceable(item);
        showAction(cancelButton, canCancel);
        showAction(replacementButton, canReplace);
        bookingActions.setVisible(canCancel || canReplace);
        bookingActions.setManaged(bookingActions.isVisible());
        if (item == null) {
            detail.setText("预约详情");
            reviewDetail.setText("审批意见：—");

            actionHint.setText("");
            return;
        }
        detail.setText("预约 #" + item.id() + " · " + item.statusText() + " · " + item.equipmentName() + " · " + item.assetCode() + "\n"
                + item.start().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + " → "
                + item.end().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + "\n借用用途：" + item.purpose());
        reviewDetail.setText("审批意见：" + note(item.reviewNote()));

        actionHint.setText(switch (item.status()) {
            case PENDING -> "申请已提交，正在等待审批。如不再需要，可取消申请。";
            case APPROVED -> "申请已批准，请按约定时间联系管理员领用。";
            case CHECKED_OUT -> "器材已领用，请按时归还；如遇故障请联系管理员。";
            case REPLACEMENT_REQUIRED -> canReplace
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
    private static String statusText(ReservationStatus status) {
        return switch (status) {
            case PENDING -> "待审批"; case APPROVED -> "已批准"; case CHECKED_OUT -> "已领用";
            case REPLACEMENT_REQUIRED -> "待换机"; case REJECTED -> "已拒绝";
            case CANCELLED -> "已取消"; case RETURNED -> "已归还";
        };
    }

    @Override protected void setBusy(boolean value) { super.setBusy(value); updateSelection(); }
}
