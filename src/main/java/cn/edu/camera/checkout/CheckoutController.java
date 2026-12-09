package cn.edu.camera.checkout;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.stage.FileChooser;

/** 审批、领用、归还：单条操作 + 当前筛选导出 CSV。 */
public class CheckoutController {
    /** Screen filters; FINISHED groups every terminal state. */
    private enum Filter {
        ALL("全部", row -> true),
        PENDING("待审批", row -> row.status() == ReservationStatus.PENDING),
        APPROVED("已批准", row -> row.status() == ReservationStatus.APPROVED),
        CHECKED_OUT("已领用", row -> row.status() == ReservationStatus.CHECKED_OUT),
        REPLACEMENT("待换机", row -> row.status() == ReservationStatus.REPLACEMENT_REQUIRED),
        FINISHED("已结束", row -> row.status() == ReservationStatus.RETURNED
                || row.status() == ReservationStatus.REJECTED
                || row.status() == ReservationStatus.CANCELLED);

        final String label;
        final Predicate<CheckoutReservation> predicate;

        Filter(String label, Predicate<CheckoutReservation> predicate) {
            this.label = label;
            this.predicate = predicate;
        }
    }

    @FXML private TableView<CheckoutReservation> reservations;
    @FXML private TableColumn<CheckoutReservation, String> idColumn;
    @FXML private TableColumn<CheckoutReservation, String> studentColumn;
    @FXML private TableColumn<CheckoutReservation, String> equipmentColumn;
    @FXML private TableColumn<CheckoutReservation, String> timeColumn;
    @FXML private TableColumn<CheckoutReservation, String> statusColumn;
    @FXML private TableColumn<CheckoutReservation, String> equipmentStatusColumn;
    @FXML private TableColumn<CheckoutReservation, String> overdueColumn;
    @FXML private ToggleButton filterAll;
    @FXML private ToggleButton filterPending;
    @FXML private ToggleButton filterApproved;
    @FXML private ToggleButton filterCheckedOut;
    @FXML private ToggleButton filterReplacement;
    @FXML private ToggleButton filterFinished;
    @FXML private Label metricPending;
    @FXML private Label metricApproved;
    @FXML private Label metricCheckedOut;
    @FXML private Label metricOverdue;
    @FXML private Label countHint;
    @FXML private Button refreshButton;
    @FXML private Button exportButton;
    @FXML private Label feedback;
    @FXML private Label detailTitle;
    @FXML private GridPane detailGrid;
    @FXML private Label detailStudent;
    @FXML private Label detailEquipment;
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
    private Filter filter = Filter.ALL;
    private boolean busy;

    @FXML private void initialize() {
        wireFilters();
        wires();
        statusColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().statusText()));
        statusColumn.setCellFactory(column -> new TableCell<>() {
            @Override protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                CheckoutReservation row = empty ? null : getTableRow().getItem();
                setText(null);
                setGraphic(row == null ? null : pill(row.status().label(), pillStyle(row.status())));
            }
        });
        equipmentStatusColumn.setCellValueFactory(
                c -> new ReadOnlyStringWrapper(c.getValue().equipmentStatusText()));
        equipmentStatusColumn.setCellFactory(column -> new TableCell<>() {
            @Override protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                CheckoutReservation row = empty ? null : getTableRow().getItem();
                setText(null);
                setGraphic(row == null ? null : pill(row.equipmentStatus().label(),
                        "pill-" + row.equipmentStatus().name().toLowerCase()));
            }
        });
        reservations.setRowFactory(view -> new TableRow<>() {
            @Override protected void updateItem(CheckoutReservation row, boolean empty) {
                super.updateItem(row, empty);
                getStyleClass().remove("overdue");
                if (!empty && row != null && row.overdue()) getStyleClass().add("overdue");
            }
        });
        reservations.setItems(filtered);
        reservations.getSelectionModel().selectedItemProperty()
                .addListener((observer, previous, current) -> showDetail(current));
        refresh();
    }

    private void wireFilters() {
        var buttons = List.of(filterAll, filterPending, filterApproved, filterCheckedOut,
                filterReplacement, filterFinished);
        Filter[] values = {Filter.ALL, Filter.PENDING, Filter.APPROVED, Filter.CHECKED_OUT,
                Filter.REPLACEMENT, Filter.FINISHED};
        for (int i = 0; i < buttons.size(); i++) {
            buttons.get(i).setToggleGroup(filters);
            buttons.get(i).setUserData(values[i]);
        }
        filters.selectedToggleProperty().addListener((observer, previous, current) -> {
            if (current == null) {
                filters.selectToggle(previous);
                return;
            }
            filter = (Filter) current.getUserData();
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
        overdueColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().overdue() ? "是" : "否"));
        overdueColumn.setCellFactory(column -> new TableCell<>() {
            @Override protected void updateItem(String value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty ? null : value);
                getStyleClass().remove("overdue-text");
            }
        });
    }

    @FXML private void refresh() { refreshWithMessage("数据已刷新。"); }

    private void refreshWithMessage(String message) {
        Long selectedId = selected() == null ? null : selected().id();
        execute(service::load, data -> {
            items.setAll(data);
            if (selectedId != null) {
                filtered.stream().filter(row -> row.id() == selectedId).findFirst()
                        .ifPresent(row -> reservations.getSelectionModel().select(row));
            }
            updateMetrics();
            applyFilter();
            feedback.setText(message + " 当前账号：" + UserSession.current().displayName()
                    + "（管理员），共 " + data.size() + " 条记录。");
        }, "刷新失败：");
    }

    private void applyFilter() {
        filtered.setPredicate(filter.predicate);
        countHint.setText("显示 " + filtered.size() + " / " + items.size() + " 条");
        exportButton.setDisable(busy || filtered.isEmpty());
        updateMetrics();
    }

    private void updateMetrics() {
        metricPending.setText(Long.toString(items.stream()
                .filter(row -> row.status() == ReservationStatus.PENDING).count()));
        metricApproved.setText(Long.toString(items.stream()
                .filter(row -> row.status() == ReservationStatus.APPROVED).count()));
        metricCheckedOut.setText(Long.toString(items.stream()
                .filter(row -> row.status() == ReservationStatus.CHECKED_OUT).count()));
        long overdue = items.stream().filter(CheckoutReservation::overdue).count();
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
        detailTitle.setText(has ? "预约 #" + row.id() : "未选择预约");
        detailStudent.setText(has ? row.studentName() : "—");
        detailEquipment.setText(has ? row.equipmentLabel() + "（" + row.modelCode() + "）" : "—");
        detailTime.setText(has ? time(row.start()) + " 至 " + time(row.end()) : "—");
        detailStatus.setText(has ? row.statusText() + " · 器材" + row.equipmentStatusText()
                + (row.overdue() ? " · 已逾期" : "") : "—");
        detailReviewed.setText(has ? stamp(row.reviewedAt()) : "—");
        detailCheckedOut.setText(has ? stamp(row.checkedOutAt()) : "—");
        detailReturned.setText(has ? stamp(row.returnedAt()) : "—");
        detailReviewNote.setText(has ? orDash(row.reviewNote()) : "—");
        detailReturnNote.setText(has ? orDash(row.returnNote()) : "—");
        note.setText("");
        if (!has) {
            noteLabel.setText("操作备注");
            note.setPromptText("审批备注可选；归还验收结果必填。");
            noteHint.setText("选择一条记录后可执行操作。");
        } else if (row.status() == ReservationStatus.PENDING) {
            noteLabel.setText("审批备注（可选，最多 500 字）");
            note.setPromptText("例如：同意借用，请按时归还。");
            noteHint.setText("批准前会复查器材状态和时段冲突；冲突或器材异常时只能拒绝。");
        } else if (row.status() == ReservationStatus.CHECKED_OUT) {
            noteLabel.setText("归还验收结果（必填，最多 1000 字）");
            note.setPromptText("例如：电池、存储卡、充电器齐全，机身无划痕。");
            noteHint.setText("登记归还后预约结束，不再占用借用时段。");
        } else {
            noteLabel.setText("操作备注");
            note.setPromptText("当前状态无需填写备注。");
            noteHint.setText(switch (row.status()) {
                case APPROVED -> "登记领用后器材进入借用中；如器材故障，请先在故障与换机页处理。";
                case REPLACEMENT_REQUIRED -> "该预约等待换机处理，请到故障与换机页完成替代器材确认。";
                case RETURNED, REJECTED, CANCELLED -> "该记录已结束，仅可查看与导出。";
                default -> "";
            });
        }
        updateButtons();
    }

    private void updateButtons() {
        CheckoutReservation row = selected();
        boolean pending = row != null && row.status() == ReservationStatus.PENDING && !busy;
        boolean approved = row != null && row.status() == ReservationStatus.APPROVED && !busy;
        boolean checkedOut = row != null && row.status() == ReservationStatus.CHECKED_OUT && !busy;
        approveButton.setDisable(!pending);
        rejectButton.setDisable(!pending);
        checkoutButton.setDisable(!approved);
        returnButton.setDisable(!checkedOut);
    }

    @FXML private void approve() {
        CheckoutReservation row = selected();
        if (row == null) return;
        String text = note.getText();
        execute(() -> { service.approve(row.id(), text); return row.id(); },
                id -> refreshWithMessage("预约 #" + id + " 已批准。"), "批准失败：");
    }

    @FXML private void reject() {
        CheckoutReservation row = selected();
        if (row == null) return;
        String text = note.getText();
        execute(() -> { service.reject(row.id(), text); return row.id(); },
                id -> refreshWithMessage("预约 #" + id + " 已拒绝。"), "拒绝失败：");
    }

    @FXML private void checkOut() {
        CheckoutReservation row = selected();
        if (row == null) return;
        execute(() -> { service.checkOut(row.id()); return row.id(); },
                id -> refreshWithMessage("预约 #" + id + " 已登记领用。"), "登记领用失败：");
    }

    @FXML private void returnEquipment() {
        CheckoutReservation row = selected();
        if (row == null) return;
        String text = note.getText();
        execute(() -> { service.returnEquipment(row.id(), text); return row.id(); },
                id -> refreshWithMessage("预约 #" + id + " 已归还验收。"), "登记归还失败：");
    }

    @FXML private void exportCsv() {
        if (filtered.isEmpty()) return;
        FileChooser chooser = new FileChooser();
        chooser.setTitle("导出当前筛选的借还记录");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV 文件", "*.csv"));
        chooser.setInitialFileName("借还记录_" + filter.name().toLowerCase() + "_"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")) + ".csv");
        File file = chooser.showSaveDialog(reservations.getScene().getWindow());
        if (file == null) return;
        try {
            ReservationCsv.write(file.toPath(), List.copyOf(filtered));
            feedback.setText("已导出 " + filtered.size() + " 条记录：" + file.getAbsolutePath());
        } catch (Exception ex) {
            feedback.setText("导出失败：" + BackgroundTasks.message(ex));
        }
    }

    private <T> void execute(Callable<T> operation, Consumer<T> onSuccess, String failurePrefix) {
        if (busy) return;
        setBusy(true);
        feedback.setText("正在处理，请稍候…");
        BackgroundTasks.run("checkout-database", operation, value -> {
            setBusy(false);
            onSuccess.accept(value);
        }, error -> {
            setBusy(false);
            feedback.setText(failurePrefix + BackgroundTasks.message(error));
        });
    }

    private void setBusy(boolean value) {
        busy = value;
        refreshButton.setDisable(value);
        exportButton.setDisable(value || filtered.isEmpty());
        reservations.setDisable(value);
        note.setDisable(value);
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
