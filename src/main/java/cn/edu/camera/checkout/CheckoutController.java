package cn.edu.camera.checkout;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import cn.edu.camera.ui.UiMotion;
import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.animation.FadeTransition;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.Duration;

/** 审批、领用、归还：单条操作 + 搜索筛选导出 CSV。 */
public class CheckoutController implements AutoCloseable {
    private final javafx.animation.PauseTransition expiryTimer = new javafx.animation.PauseTransition();
    private final FadeTransition revealActions = new FadeTransition(Duration.millis(120));
    private boolean closed;

    @Override public void close() {
        closed = true;
        expiryTimer.stop();
        revealActions.stop();
    }

    private void scheduleExpiry() {
        expiryTimer.stop();
        if (closed) return;
        var now = LocalDateTime.now();
        items.stream().filter(r -> (r.status() == ReservationStatus.APPROVED
                || r.status() == ReservationStatus.PENDING
                || r.status() == ReservationStatus.CHECKED_OUT) && r.end().isAfter(now))
                .map(CheckoutReservation::end).min(LocalDateTime::compareTo).ifPresent(end -> {
            long delay = java.time.Duration.between(now, end).toMillis() + 1;
            expiryTimer.setDuration(javafx.util.Duration.millis(delay));
            expiryTimer.setOnFinished(event -> {
                if (closed) return;
                applyFilter();
                reservations.refresh();
                showDetail(selected());
            });
            expiryTimer.playFromStart();
        });
    }

    @FXML private VBox root;
    @FXML private TableView<CheckoutReservation> reservations;
    @FXML private Label tablePlaceholder;
    @FXML private TableColumn<CheckoutReservation, String> idColumn;
    @FXML private TableColumn<CheckoutReservation, String> studentColumn;
    @FXML private TableColumn<CheckoutReservation, String> equipmentColumn;
    @FXML private TableColumn<CheckoutReservation, String> timeColumn;
    @FXML private TableColumn<CheckoutReservation, String> statusColumn;
    @FXML private ToggleButton filterAll;
    @FXML private ToggleButton filterPending;
    @FXML private ToggleButton filterApproved;
    @FXML private ToggleButton filterCheckedOut;
    @FXML private ToggleButton filterReplacement;
    @FXML private ToggleButton filterFinished;
    @FXML private TextField checkoutKeywordField;
    @FXML private Label metricPending;
    @FXML private Label metricApproved;
    @FXML private Label metricCheckedOut;
    @FXML private Label metricOverdue;
    @FXML private Label countHint;
    @FXML private Button refreshButton;
    @FXML private Button exportButton;
    @FXML private Label feedback;
    @FXML private Label detailTitle;
    @FXML private Label detailHint;
    @FXML private GridPane detailGrid;
    @FXML private ScrollPane detailScroll;
    @FXML private VBox actionArea;
    @FXML private Label detailStudent;
    @FXML private Label detailEquipment;
    @FXML private Label detailPurpose;
    @FXML private Label detailTime;
    @FXML private Label detailStatus;
    @FXML private Label detailReviewed;
    @FXML private Label detailCheckedOut;
    @FXML private Label detailReturned;
    @FXML private Label detailReviewNote;
    @FXML private Label detailReturnNote;
    @FXML private Label noteLabel;
    @FXML private Label noteHint;
    @FXML private TextArea note;
    @FXML private Button approveButton;
    @FXML private Button rejectButton;
    @FXML private Button checkoutButton;
    @FXML private Button returnButton;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final CheckoutService service = new CheckoutService(UserSession.current().username());
    private final ObservableList<CheckoutReservation> items = FXCollections.observableArrayList();
    private final FilteredList<CheckoutReservation> filtered = new FilteredList<>(items);
    private final ToggleGroup filters = new ToggleGroup();
    private final CheckoutDraftStore drafts = new CheckoutDraftStore();
    private CheckoutFilter filter = CheckoutFilter.ALL;
    private boolean busy;
    private boolean loadedOnce;
    private boolean loadFailed;
    private long lastDetailId = -1;
    private boolean noteBound;
    private boolean updatingItems;
    private CheckoutDraftStore.Kind noteKind;
    private long noteReservationId = -1;
    private String notePurpose = "";

    @FXML private void initialize() {
        var css = CheckoutController.class.getResource("/styles/checkout-ux.css");
        if (css != null && root != null) root.getStylesheets().add(css.toExternalForm());
        wireFilters();
        wires();
        statusColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().statusText()));
        statusColumn.setCellFactory(column -> new TableCell<>() {
            @Override protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                CheckoutReservation row = empty ? null : getTableRow() == null ? null : getTableRow().getItem();
                setText(null);
                if (row == null) {
                    setGraphic(null);
                    return;
                }
                setGraphic(pill(row.statusText(), statusPillStyle(row)));
            }
        });
        reservations.setRowFactory(view -> new TableRow<>() {
            @Override protected void updateItem(CheckoutReservation row, boolean empty) {
                super.updateItem(row, empty);
                getStyleClass().remove("overdue");
                if (!empty && row != null && row.overdue()) getStyleClass().add("overdue");
            }
        });
        reservations.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        reservations.setItems(filtered);
        reservations.getSelectionModel().selectedItemProperty()
                .addListener((observer, previous, current) -> {
                    if (!updatingItems) showDetail(current);
                });
        note.textProperty().addListener((observer, previous, current) -> {
            if (noteBound) drafts.save(noteKind, noteReservationId, notePurpose, current);
        });
        checkoutKeywordField.textProperty().addListener((observer, previous, current) -> applyFilter());
        revealActions.setNode(actionArea);
        revealActions.setFromValue(0.45);
        revealActions.setToValue(1);
        showDetail(null);
        refresh();
    }

    private void wireFilters() {
        var buttons = List.of(filterAll, filterPending, filterApproved, filterCheckedOut,
                filterReplacement, filterFinished);
        CheckoutFilter[] values = CheckoutFilter.values();
        for (int i = 0; i < buttons.size(); i++) {
            buttons.get(i).setToggleGroup(filters);
            buttons.get(i).setUserData(values[i]);
        }
        filters.selectedToggleProperty().addListener((observer, previous, current) -> {
            if (current == null) {
                filters.selectToggle(previous);
                return;
            }
            filter = (CheckoutFilter) current.getUserData();
            applyFilter();
        });
        filters.selectToggle(filterAll);
    }

    private void wires() {
        idColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(Long.toString(c.getValue().id())));
        studentColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().studentName()));
        equipmentColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().equipmentLabel()));
        timeColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                time(c.getValue().start()) + " → " + time(c.getValue().end())));
        timeColumn.setCellFactory(column -> new TableCell<>() {
            @Override protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                CheckoutReservation row = empty ? null : getTableRow() == null ? null : getTableRow().getItem();
                if (row == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                setText(null);
                setGraphic(new VBox(1, new Label(time(row.start())), new Label(time(row.end()))));
            }
        });
    }

    @FXML private void refresh() { refreshWithMessage(""); }

    private String keyword() {
        return checkoutKeywordField == null || checkoutKeywordField.getText() == null
                ? "" : checkoutKeywordField.getText();
    }

    private void refreshWithMessage(String message) {
        if (busy || closed) return;
        setBusy(true);
        feedback.setText(message.isBlank() ? "正在加载预约记录…" : "处理中…");
        BackgroundTasks.run("checkout-database", service::load, data -> {
            if (closed) return;
            loadedOnce = true;
            loadFailed = false;
            applyLoaded(data);
            setBusy(false);
            String receipt = message.isBlank() ? "共 " + data.size() + " 条记录。" : message;
            feedback.setText(receipt);
            if (!message.isBlank()) UiMotion.playSuccessFocus(feedback);
        }, error -> {
            if (closed) return;
            loadFailed = true;
            setBusy(false);
            feedback.setText("刷新失败：" + BackgroundTasks.message(error));
            updateEmptyState();
        });
    }

    private void applyLoaded(List<CheckoutReservation> data) {
        Long selectedId = selected() == null ? null : selected().id();
        updatingItems = true;
        try {
            items.setAll(data);
            if (selectedId != null) {
                filtered.stream().filter(row -> row.id() == selectedId).findFirst()
                        .ifPresent(row -> reservations.getSelectionModel().select(row));
            }
        } finally {
            updatingItems = false;
        }
        updateMetrics();
        applyFilter();
        showDetail(selected());
    }

    private void applyFilter() {
        scheduleExpiry();
        filtered.setPredicate(row -> filter.matches(row, keyword()));
        countHint.setText("显示 " + filtered.size() + " / " + items.size() + " 条");
        exportButton.setDisable(busy || filtered.isEmpty());
        updateMetrics();
        updateEmptyState();
    }

    private void updateEmptyState() {
        if (tablePlaceholder == null) return;
        String message;
        if (loadFailed && items.isEmpty()) {
            message = "预约记录刷新失败，请点击“刷新”重试。";
        } else if (!loadedOnce) {
            message = "正在加载预约记录…";
        } else if (items.isEmpty()) {
            message = "暂无借还记录。";
        } else if (filtered.isEmpty()) {
            message = keyword().isBlank() ? "没有符合筛选条件的预约记录。"
                    : "没有符合搜索和筛选条件的预约记录。";
        } else {
            message = "";
        }
        tablePlaceholder.setText(message);
    }

    private void updateMetrics() {
        LocalDateTime now = LocalDateTime.now();
        metricPending.setText(Long.toString(items.stream()
                .filter(row -> row.status() == ReservationStatus.PENDING && !row.expiredAt(now)).count()));
        metricApproved.setText(Long.toString(items.stream()
                .filter(row -> row.awaitingPickupAt(now)).count()));
        metricCheckedOut.setText(Long.toString(items.stream()
                .filter(row -> row.status() == ReservationStatus.CHECKED_OUT).count()));
        long overdue = items.stream().filter(row -> row.overdueAt(now)).count();
        metricOverdue.setText(Long.toString(overdue));
        styleMetric(metricPending, "is-pending", true);
        styleMetric(metricApproved, "is-approved", true);
        styleMetric(metricCheckedOut, "is-checked-out", true);
        styleMetric(metricOverdue, "is-overdue", overdue > 0);
    }

    private static void styleMetric(Label value, String style, boolean on) {
        var card = value.getParent();
        if (card == null) return;
        card.getStyleClass().remove(style);
        if (on) card.getStyleClass().add(style);
    }

    private void showDetail(CheckoutReservation row) {
        boolean has = row != null;
        detailHint.setVisible(!has);
        detailHint.setManaged(!has);
        if (!has || lastDetailId != row.id()) detailScroll.setVvalue(0);
        lastDetailId = has ? row.id() : -1;
        detailTitle.setText(has ? "预约 #" + row.id() : "未选择预约");
        detailStudent.setText(has ? row.studentDetail() : "—");
        detailEquipment.setText(has ? row.equipmentDetail() : "—");
        detailPurpose.setText(has ? orMissing(row.purpose()) : "—");
        detailTime.setText(has ? time(row.start()) + " 至 " + time(row.end()) : "—");
        detailStatus.setText(has ? row.statusText() + " · 器材" + row.equipmentStatusText() : "—");
        detailReviewed.setText(has ? stamp(row.reviewedAt()) : "—");
        detailCheckedOut.setText(has ? stamp(row.checkedOutAt()) : "—");
        detailReturned.setText(has ? stamp(row.returnedAt()) : "—");
        detailReviewNote.setText(has ? orDash(row.reviewNote()) : "—");
        detailReturnNote.setText(has ? orDash(row.returnNote()) : "—");
        bindNote(row);
        updateButtons();
        revealActions.stop();
        actionArea.setOpacity(1);
        if (actionArea.isVisible() && UiMotion.enabled()) revealActions.playFromStart();
    }

    private void bindNote(CheckoutReservation row) {
        LocalDateTime now = LocalDateTime.now();
        CheckoutDraftStore.Kind nextKind = editableNoteKind(row, now);
        long nextId = row == null ? -1 : row.id();
        String nextPurpose = row == null ? "" : normalizePurpose(row.purpose());
        boolean same = noteBound && nextKind != null && noteKind == nextKind
                && noteReservationId == nextId && notePurpose.equals(nextPurpose);
        if (!same) {
            noteBound = false;
            if (nextKind != null) {
                note.setText(drafts.draft(nextKind, nextId, nextPurpose));
                noteKind = nextKind;
                noteReservationId = nextId;
                notePurpose = nextPurpose;
                noteBound = true;
            } else {
                noteKind = null;
                noteReservationId = -1;
                notePurpose = "";
                note.setText("");
            }
        }
        if (nextKind == CheckoutDraftStore.Kind.REVIEW) {
            noteLabel.setText("审批备注（可选，最多 500 字）");
            note.setPromptText("可选；确认后随审批提交");
        } else if (nextKind == CheckoutDraftStore.Kind.RETURN) {
            noteLabel.setText("归还验收结果（必填，最多 1000 字）");
            note.setPromptText("必填；例如外观、配件与功能验收情况");
        } else {
            noteLabel.setText("");
            note.setPromptText("");
        }
    }

    private static CheckoutDraftStore.Kind editableNoteKind(CheckoutReservation row, LocalDateTime now) {
        if (row == null) return null;
        if (row.status() == ReservationStatus.PENDING && !row.expiredAt(now)) {
            return CheckoutDraftStore.Kind.REVIEW;
        }
        if (row.status() == ReservationStatus.CHECKED_OUT) return CheckoutDraftStore.Kind.RETURN;
        return null;
    }

    private boolean hasSlotConflict(CheckoutReservation row, LocalDateTime now) {
        if (row.slotConflict()) return true;
        for (CheckoutReservation other : items) {
            if (other.id() == row.id() || other.equipmentId() != row.equipmentId()) continue;
            if (other.status() == ReservationStatus.CHECKED_OUT && !other.end().isAfter(now)) return true;
        }
        return false;
    }

    private boolean hasOtherCheckedOut(CheckoutReservation row) {
        if (row.otherCheckedOut()) return true;
        for (CheckoutReservation other : items) {
            if (other.id() != row.id() && other.equipmentId() == row.equipmentId()
                    && other.status() == ReservationStatus.CHECKED_OUT) return true;
        }
        return false;
    }

    private boolean canApprove(CheckoutReservation row, LocalDateTime now) {
        return row.status() == ReservationStatus.PENDING && !row.expiredAt(now)
                && row.equipmentStatus() == EquipmentStatus.AVAILABLE
                && !hasSlotConflict(row, now);
    }

    private boolean canCheckOut(CheckoutReservation row, LocalDateTime now) {
        return row.status() == ReservationStatus.APPROVED && !row.expiredAt(now)
                && row.equipmentStatus() == EquipmentStatus.AVAILABLE
                && !hasSlotConflict(row, now) && !hasOtherCheckedOut(row);
    }

    private void updateButtons() {
        CheckoutReservation row = selected();
        LocalDateTime now = LocalDateTime.now();
        boolean pendingActive = row != null && row.status() == ReservationStatus.PENDING && !row.expiredAt(now);
        boolean checkedOut = row != null && row.status() == ReservationStatus.CHECKED_OUT;
        boolean approveOk = row != null && canApprove(row, now);
        boolean checkoutOk = row != null && canCheckOut(row, now);
        showAction(approveButton, approveOk);
        showAction(rejectButton, pendingActive);
        showAction(checkoutButton, checkoutOk);
        showAction(returnButton, checkedOut);
        GridPane.setColumnIndex(rejectButton, approveOk ? 1 : 0);
        GridPane.setColumnSpan(rejectButton, approveOk ? 1 : 2);
        show(noteLabel, pendingActive || checkedOut);
        show(note, pendingActive || checkedOut);
        show(actionArea, pendingActive || checkoutOk || checkedOut);

        String hint = row == null ? "" : switch (row.status()) {
            case PENDING -> {
                if (row.expiredAt(now)) {
                    yield "借用时段已结束，申请已过期，不能批准或拒绝。";
                }
                List<String> blockers = new ArrayList<>();
                if (row.equipmentStatus() != EquipmentStatus.AVAILABLE) {
                    blockers.add("器材当前为" + row.equipmentStatusText());
                }
                if (hasSlotConflict(row, now)) blockers.add("该时段与其他预约冲突");
                yield blockers.isEmpty() ? "该时段可用且无冲突，可以批准。"
                        : String.join("，", blockers) + "，不能批准。";
            }
            case APPROVED -> {
                if (row.expiredAt(now)) yield "借用时段已结束，未领用，不能登记领用。";
                if (row.equipmentStatus() != EquipmentStatus.AVAILABLE) {
                    yield "器材当前为" + row.equipmentStatusText() + "，暂不能登记领用。";
                }
                if (hasSlotConflict(row, now)) yield "该时段与其他预约冲突，暂不能登记领用。";
                if (hasOtherCheckedOut(row)) yield "该器材尚有未归还记录，暂不能登记领用。";
                yield "借用时段有效且器材可用，可以登记领用。";
            }
            case CHECKED_OUT -> row.overdueAt(now) ? "借用已逾期，请尽快登记归还。" : "";
            case REPLACEMENT_REQUIRED -> "该预约等待换机，审批与借还操作已暂停。";
            case RETURNED, REJECTED, CANCELLED -> "该记录已结束。";
            default -> "";
        };
        noteHint.setText(hint);
        noteHint.getStyleClass().removeAll("hint-positive", "hint-warning");
        if (!hint.isBlank()) {
            boolean positive = (pendingActive && approveOk) || checkoutOk;
            noteHint.getStyleClass().add(positive ? "hint-positive" : "hint-warning");
        }
        show(noteHint, !hint.isBlank());
    }

    private void showAction(Button button, boolean visible) {
        show(button, visible);
        button.setDisable(busy || !visible);
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    @FXML private void approve() {
        if (busy) return;
        CheckoutReservation row = selected();
        LocalDateTime now = LocalDateTime.now();
        if (row == null || row.status() != ReservationStatus.PENDING || row.expiredAt(now)) {
            updateButtons();
            return;
        }
        String text = note.getText();
        if (!validateReviewNote(text)) return;
        if (!canApprove(row, now)) {
            updateButtons();
            feedback.setText("暂不能批准：" + noteHint.getText());
            return;
        }
        if (!confirm(CheckoutAction.APPROVE, row, text)) return;
        executeWrite(CheckoutAction.APPROVE, row,
                () -> { service.approve(row.id(), text); return null; }, "批准失败：");
    }

    @FXML private void reject() {
        if (busy) return;
        CheckoutReservation row = selected();
        LocalDateTime now = LocalDateTime.now();
        if (row == null || row.status() != ReservationStatus.PENDING || row.expiredAt(now)) {
            updateButtons();
            return;
        }
        String text = note.getText();
        if (!validateReviewNote(text)) return;
        if (!confirm(CheckoutAction.REJECT, row, text)) return;
        executeWrite(CheckoutAction.REJECT, row,
                () -> { service.reject(row.id(), text); return null; }, "拒绝失败：");
    }

    @FXML private void checkOut() {
        if (busy) return;
        CheckoutReservation row = selected();
        LocalDateTime now = LocalDateTime.now();
        if (row == null || !canCheckOut(row, now)) {
            updateButtons();
            if (row != null && !noteHint.getText().isBlank()) {
                feedback.setText("暂不能领用：" + noteHint.getText());
            }
            return;
        }
        if (!confirm(CheckoutAction.CHECK_OUT, row, "")) return;
        executeWrite(CheckoutAction.CHECK_OUT, row,
                () -> { service.checkOut(row.id()); return null; }, "登记领用失败：");
    }

    @FXML private void returnEquipment() {
        if (busy) return;
        CheckoutReservation row = selected();
        if (row == null || row.status() != ReservationStatus.CHECKED_OUT) {
            updateButtons();
            return;
        }
        String text = note.getText();
        if (!validateReturnNote(text)) return;
        if (!confirm(CheckoutAction.RETURN, row, text)) return;
        executeWrite(CheckoutAction.RETURN, row,
                () -> { service.returnEquipment(row.id(), text); return null; }, "登记归还失败：");
    }

    private boolean validateReviewNote(String text) {
        try {
            CheckoutService.reviewNote(text);
            return true;
        } catch (IllegalArgumentException ex) {
            feedback.setText(ex.getMessage());
            note.requestFocus();
            return false;
        }
    }

    private boolean validateReturnNote(String text) {
        try {
            CheckoutService.returnNote(text);
            return true;
        } catch (IllegalArgumentException ex) {
            feedback.setText(ex.getMessage());
            note.requestFocus();
            return false;
        }
    }

    private boolean confirm(CheckoutAction action, CheckoutReservation row, String input) {
        CheckoutConfirmation.Message message = CheckoutConfirmation.of(action, row, input);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        if (reservations.getScene() != null && reservations.getScene().getWindow() != null) {
            alert.initOwner(reservations.getScene().getWindow());
        }
        alert.setTitle(message.title());
        alert.setHeaderText(message.header());
        alert.setContentText(message.body());
        ButtonType cancelType = new ButtonType(message.cancelButton(), ButtonBar.ButtonData.CANCEL_CLOSE);
        ButtonType confirmType = new ButtonType(message.confirmButton(), ButtonBar.ButtonData.OK_DONE);
        DialogPane pane = alert.getDialogPane();
        pane.setPrefWidth(480);
        var confirmCss = CheckoutController.class.getResource("/styles/checkout-ux.css");
        if (confirmCss != null) pane.getStylesheets().add(confirmCss.toExternalForm());
        alert.getButtonTypes().setAll(cancelType, confirmType);
        Button confirmButton = (Button) pane.lookupButton(confirmType);
        Button cancelButton = (Button) pane.lookupButton(cancelType);
        confirmButton.setDefaultButton(false);
        cancelButton.setDefaultButton(true);
        cancelButton.setCancelButton(true);
        alert.setOnShown(event -> {
            confirmButton.setDefaultButton(false);
            cancelButton.setDefaultButton(true);
            cancelButton.requestFocus();
        });
        return alert.showAndWait().filter(confirmType::equals).isPresent();
    }

    private void executeWrite(CheckoutAction action, CheckoutReservation row,
                              java.util.concurrent.Callable<Void> operation,
                              String failurePrefix) {
        if (busy) return;
        setBusy(true);
        feedback.setText("处理中…");
        BackgroundTasks.run("checkout-database", operation, ignored -> {
            if (closed) return;
            if (action == CheckoutAction.APPROVE || action == CheckoutAction.REJECT) {
                drafts.clear(CheckoutDraftStore.Kind.REVIEW, row.id(), row.purpose());
            } else if (action == CheckoutAction.RETURN) {
                drafts.clear(CheckoutDraftStore.Kind.RETURN, row.id(), row.purpose());
            }
            refreshAfterWrite(action, row.id());
        }, error -> {
            if (closed) return;
            setBusy(false);
            feedback.setText(failurePrefix + BackgroundTasks.message(error));
            updateButtons();
        });
    }

    private void refreshAfterWrite(CheckoutAction action, long reservationId) {
        BackgroundTasks.run("checkout-database", service::load, data -> {
            if (closed) return;
            loadedOnce = true;
            loadFailed = false;
            applyLoaded(data);
            setBusy(false);
            feedback.setText(successMessage(action, reservationId));
            UiMotion.playSuccessFocus(feedback);
        }, error -> {
            if (closed) return;
            loadFailed = true;
            items.clear();
            reservations.getSelectionModel().clearSelection();
            showDetail(null);
            updateMetrics();
            applyFilter();
            setBusy(false);
            feedback.setText(successMessage(action, reservationId) + "列表刷新失败："
                    + BackgroundTasks.message(error) + "。写入已完成，请点击“刷新”重新加载核对。");
            updateEmptyState();
        });
    }

    private static String successMessage(CheckoutAction action, long reservationId) {
        return switch (action) {
            case APPROVE -> "预约 #" + reservationId + " 已批准。";
            case REJECT -> "预约 #" + reservationId + " 已拒绝。";
            case CHECK_OUT -> "预约 #" + reservationId + " 已登记领用。";
            case RETURN -> "预约 #" + reservationId + " 已归还验收。";
        };
    }

    @FXML private void exportCsv() {
        if (busy || filtered.isEmpty()) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("导出当前筛选的借还记录");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV 文件", "*.csv"));
        String scope = keyword().isBlank() ? filter.name() : "搜索筛选";
        chooser.setInitialFileName("借还记录_" + scope.toLowerCase(Locale.ROOT) + "_"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")) + ".csv");
        File file = chooser.showSaveDialog(reservations.getScene().getWindow());
        if (file == null) return;
        try {
            writeCurrentCsv(file.toPath());
            feedback.setText("已导出 " + filtered.size() + " 条记录：" + file.getAbsolutePath());
        } catch (Exception ex) {
            feedback.setText("导出失败：" + BackgroundTasks.message(ex));
        }
    }

    /** 导出表格当前显示的记录及顺序。 */
    void writeCurrentCsv(java.nio.file.Path file) throws java.io.IOException {
        ReservationCsv.write(file, List.copyOf(filtered));
    }

    private void setBusy(boolean value) {
        busy = value;
        refreshButton.setDisable(value);
        exportButton.setDisable(value || filtered.isEmpty());
        reservations.setDisable(value);
        note.setDisable(value);
        if (checkoutKeywordField != null) checkoutKeywordField.setDisable(value);
        updateButtons();
    }

    private CheckoutReservation selected() {
        return reservations.getSelectionModel().getSelectedItem();
    }

    private static Label pill(String text, String styleClass) {
        Label label = new Label(text);
        label.getStyleClass().addAll("pill", styleClass);
        return label;
    }

    private static String statusPillStyle(CheckoutReservation row) {
        if (row.overdue()) return "pill-overdue";
        if (row.expired()) return "pill-expired";
        return pillStyle(row.status());
    }

    private static String pillStyle(ReservationStatus status) {
        return switch (status) {
            case PENDING -> "pill-pending";
            case APPROVED -> "pill-approved";
            case CHECKED_OUT -> "pill-checked-out";
            case RETURNED -> "pill-returned";
            case REJECTED -> "pill-rejected";
            case CANCELLED -> "pill-cancelled";
            case REPLACEMENT_REQUIRED -> "pill-replacement";
        };
    }

    private static String normalizePurpose(String purpose) {
        return purpose == null ? "" : purpose;
    }

    private static String orMissing(String value) {
        return value == null || value.isBlank() ? "未填写" : value;
    }

    private static String time(LocalDateTime value) {
        return value == null ? "" : value.format(TIME);
    }

    private static String stamp(LocalDateTime value) {
        return value == null ? "—" : value.format(TIME);
    }

    private static String orDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }
}
