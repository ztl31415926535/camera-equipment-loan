package cn.edu.camera.checkout;

import cn.edu.camera.model.ReservationStatus;
import cn.edu.camera.ui.UiMotion;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

/** JavaFX controller for approving, checking out and accepting returned equipment. */
public class CheckoutController {
    public enum Filter {
        ALL("全部"),
        PENDING("待审批"),
        APPROVED("已批准 · 待领用"),
        CHECKED_OUT("已领用 · 待归还"),
        REPLACEMENT("待换机"),
        FINISHED("已结束");

        private final String label;

        Filter(String label) {
            this.label = label;
        }

        boolean matches(ReservationStatus status) {
            return switch (this) {
                case ALL -> true;
                case PENDING -> status == ReservationStatus.PENDING;
                case APPROVED -> status == ReservationStatus.APPROVED;
                case CHECKED_OUT -> status == ReservationStatus.CHECKED_OUT;
                case REPLACEMENT -> status == ReservationStatus.REPLACEMENT_REQUIRED;
                case FINISHED -> status == ReservationStatus.RETURNED
                        || status == ReservationStatus.REJECTED
                        || status == ReservationStatus.CANCELLED;
            };
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static final DateTimeFormatter DISPLAY_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @FXML private ComboBox<Filter> filter;
    @FXML private Button refreshButton;
    @FXML private Label result;
    @FXML private TableView<CheckoutReservation> reservations;
    @FXML private TableColumn<CheckoutReservation, String> idColumn;
    @FXML private TableColumn<CheckoutReservation, String> studentColumn;
    @FXML private TableColumn<CheckoutReservation, String> equipmentColumn;
    @FXML private TableColumn<CheckoutReservation, String> startColumn;
    @FXML private TableColumn<CheckoutReservation, String> endColumn;
    @FXML private TableColumn<CheckoutReservation, String> purposeColumn;
    @FXML private TableColumn<CheckoutReservation, String> statusColumn;
    @FXML private Label detailId;
    @FXML private Label detailStatus;
    @FXML private Label detailHint;
    @FXML private GridPane lifecycleGrid;
    @FXML private Label reviewTime;
    @FXML private Label checkedOutTime;
    @FXML private Label returnedTime;
    @FXML private VBox detailNotes;
    @FXML private Label reviewNoteDetail;
    @FXML private Label returnNoteDetail;
    @FXML private VBox actionCard;
    @FXML private Label actionTitle;
    @FXML private Label noteLabel;
    @FXML private TextArea note;
    @FXML private Button approveButton;
    @FXML private Button rejectButton;
    @FXML private Button checkoutButton;
    @FXML private Button returnButton;

    // Capture the authenticated identity for this page and its background tasks.
    private final CheckoutService service = new CheckoutService(cn.edu.camera.auth.UserSession.current().username());
    private List<CheckoutReservation> allReservations = List.of();
    private boolean busy;

    @FXML
    private void initialize() {
        idColumn.setCellValueFactory(c -> text(c.getValue().id()));
        studentColumn.setCellValueFactory(c -> text(c.getValue().studentName()));
        equipmentColumn.setCellValueFactory(c -> text(c.getValue().equipmentLabel()));
        startColumn.setCellValueFactory(c -> text(c.getValue().start().format(DISPLAY_TIME)));
        endColumn.setCellValueFactory(c -> text(c.getValue().end().format(DISPLAY_TIME)));
        purposeColumn.setCellValueFactory(c -> text(c.getValue().purpose()));
        statusColumn.setCellValueFactory(c -> text(c.getValue().statusText()));

        filter.getItems().setAll(Filter.values());
        filter.setValue(Filter.ALL);
        filter.valueProperty().addListener((observable, previous, current) -> applyFilter(null));
        reservations.getSelectionModel().selectedItemProperty().addListener(
                (observable, previous, current) -> updateSelection());
        reservations.setPlaceholder(new Label("当前筛选下没有预约记录。"));
        refresh();
    }

    @FXML
    private void refresh() {
        Long selectedId = selectedId();
        execute(service::load, list -> {
            allReservations = list;
            applyFilter(selectedId);
            result.setText("数据已刷新。共 " + list.size() + " 条借用记录。");
        }, "读取审批与借还数据失败。");
    }

    @FXML
    private void approve() {
        review(true);
    }

    @FXML
    private void reject() {
        review(false);
    }

    private void review(boolean approve) {
        CheckoutReservation selected = selectedReservation();
        if (selected == null || selected.status() != ReservationStatus.PENDING) {
            result.setText("请选择一条待审批申请。");
            return;
        }
        try {
            CheckoutService.reviewNote(note.getText());
        } catch (IllegalArgumentException ex) {
            result.setText(ex.getMessage());
            return;
        }
        String reviewText = note.getText();
        execute(() -> {
            if (approve) {
                service.approve(selected.id(), reviewText);
            } else {
                service.reject(selected.id(), reviewText);
            }
            return selected.id();
        }, id -> {
            note.clear();
            reload((approve ? "申请 #" + id + " 已批准，已占用借用时段。"
                    : "申请 #" + id + " 已拒绝，时段未占用。") + " ");
        }, approve ? "批准结果未确认，请刷新后核对状态。"
                : "拒绝结果未确认，请刷新后核对状态。");
    }

    @FXML
    private void checkOut() {
        CheckoutReservation selected = selectedReservation();
        if (selected == null || selected.status() != ReservationStatus.APPROVED) {
            result.setText("请选择一条已批准且尚未领用的申请。");
            return;
        }
        execute(() -> {
            service.checkOut(selected.id());
            return selected.id();
        }, id -> {
            note.clear();
            reload("申请 #" + id + " 已登记领用，归还后请做验收。 ");
        }, "领用结果未确认，请刷新后核对状态。");
    }

    @FXML
    private void returnEquipment() {
        CheckoutReservation selected = selectedReservation();
        if (selected == null || selected.status() != ReservationStatus.CHECKED_OUT) {
            result.setText("请选择一条已领用且尚未归还的申请。");
            return;
        }
        try {
            CheckoutService.returnNote(note.getText());
        } catch (IllegalArgumentException ex) {
            result.setText(ex.getMessage());
            return;
        }
        String acceptanceText=note.getText();
        execute(() -> {
            service.returnEquipment(selected.id(), acceptanceText);
            return selected.id();
        }, id -> {
            note.clear();
            reload("申请 #" + id + " 已归还验收，记录已保留在借还历史中。 ");
        }, "归还结果未确认，请刷新后核对状态。");
    }

    private void reload(String message) {
        Long selectedId = selectedId();
        execute(service::load, list -> {
            allReservations = list;
            applyFilter(selectedId);
            result.setText(message + "当前共 " + list.size() + " 条记录。");
            UiMotion.playSuccessFocus(result);
        }, "刷新借还记录失败。");
    }

    private void applyFilter(Long keepSelectedId) {
        Filter selectedFilter = filter.getValue() == null ? Filter.ALL : filter.getValue();
        List<CheckoutReservation> visible = allReservations.stream()
                .filter(item -> selectedFilter.matches(item.status()))
                .toList();
        reservations.getItems().setAll(visible);
        if (keepSelectedId != null) {
            visible.stream().filter(item -> item.id() == keepSelectedId).findFirst()
                    .ifPresent(item -> reservations.getSelectionModel().select(item));
        }
        updateSelection();
    }

    private void updateSelection() {
        CheckoutReservation selected = selectedReservation();
        if (selected == null) {
            detailId.setText("未选择记录");
            show(detailStatus, false);
            detailHint.setText("选择一条记录，查看它的审批、领用和归还进度。");
            show(lifecycleGrid, false);
            show(detailNotes, false);
        } else {
            detailId.setText("申请 #" + selected.id());
            detailStatus.setText(selected.statusText());
            show(detailStatus, true);
            detailHint.setText("该记录的处理进度如下；器材当前状态为“"
                    + selected.equipmentStatusText() + "”。");
            reviewTime.setText(timeOrDash(selected.reviewedAt()));
            checkedOutTime.setText(timeOrDash(selected.checkedOutAt()));
            returnedTime.setText(timeOrDash(selected.returnedAt()));
            show(lifecycleGrid, true);

            boolean hasReviewNote = hasText(selected.reviewNote());
            boolean hasReturnNote = hasText(selected.returnNote());
            reviewNoteDetail.setText(hasReviewNote ? "审批备注　" + selected.reviewNote() : "");
            returnNoteDetail.setText(hasReturnNote ? "归还验收　" + selected.returnNote() : "");
            show(reviewNoteDetail, hasReviewNote);
            show(returnNoteDetail, hasReturnNote);
            show(detailNotes, hasReviewNote || hasReturnNote);
        }

        boolean pending = selected != null && selected.status() == ReservationStatus.PENDING;
        boolean approved = selected != null && selected.status() == ReservationStatus.APPROVED;
        boolean checkedOut = selected != null && selected.status() == ReservationStatus.CHECKED_OUT;
        boolean actionable = pending || approved || checkedOut;

        show(actionCard, actionable);
        show(approveButton, pending);
        show(rejectButton, pending);
        show(checkoutButton, approved);
        show(returnButton, checkedOut);
        show(noteLabel, pending || checkedOut);
        show(note, pending || checkedOut);
        actionTitle.setText(pending ? "审批申请" : approved ? "登记领用" : "归还验收");
        noteLabel.setText(checkedOut ? "归还验收说明" : "审批备注");

        approveButton.setDisable(busy || !pending);
        rejectButton.setDisable(busy || !pending);
        checkoutButton.setDisable(busy || !approved);
        returnButton.setDisable(busy || !checkedOut);
        note.setDisable(busy || !(pending || checkedOut));
        refreshButton.setDisable(busy);
        filter.setDisable(busy);
        reservations.setDisable(busy);
        note.setPromptText(checkedOut
                ? "归还验收结果（必填，最多 1000 字），例如电池、存储卡、充电器齐全，机身有轻微划痕"
                : "审批备注（可选，最多 500 字），拒绝时建议写明原因");
    }

    private CheckoutReservation selectedReservation() {
        return reservations.getSelectionModel().getSelectedItem();
    }

    private Long selectedId() {
        CheckoutReservation selected = selectedReservation();
        return selected == null ? null : selected.id();
    }

    private <T> void execute(Callable<T> operation, Consumer<T> onSuccess, String failurePrefix) {
        if (busy) {
            return;
        }
        busy = true;
        updateSelection();
        result.setText("正在连接数据库并处理，请稍候…");
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return operation.call();
            }
        };
        task.setOnSucceeded(event -> {
            busy = false;
            onSuccess.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            busy = false;
            updateSelection();
            result.setText(failurePrefix + " " + friendlyMessage(task.getException()));
        });
        Thread worker = new Thread(task, "checkout-database");
        worker.setDaemon(true);
        worker.start();
    }

    private static ReadOnlyStringWrapper text(Object value) {
        return new ReadOnlyStringWrapper(String.valueOf(value));
    }

    private static String timeOrDash(LocalDateTime value) {
        return value == null ? "未处理" : value.format(DISPLAY_TIME);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static void show(Node node, boolean value) {
        node.setVisible(value);
        node.setManaged(value);
    }

    private static String friendlyMessage(Throwable throwable) {
        Throwable root = throwable;
        while (root != null && root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        if (root == null) {
            return "未知错误";
        }
        String message = root.getMessage();
        return message == null || message.isBlank() ? root.getClass().getSimpleName() : message;
    }
}
