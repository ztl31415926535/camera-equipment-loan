package cn.edu.camera.booking;

import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.model.ReservationStatus;
import cn.edu.camera.ui.UiMotion;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

public class BookingController {
    @FXML private VBox form;
    @FXML private ComboBox<EquipmentOption> equipment;
    @FXML private DatePicker startDate;
    @FXML private DatePicker endDate;
    @FXML private TextField startTime;
    @FXML private TextField endTime;
    @FXML private TextArea purpose;
    @FXML private Label result;
    @FXML private TableView<BookingRecord> bookings;
    @FXML private TableColumn<BookingRecord, String> idColumn;
    @FXML private TableColumn<BookingRecord, String> equipmentColumn;
    @FXML private TableColumn<BookingRecord, String> startColumn;
    @FXML private TableColumn<BookingRecord, String> endColumn;
    @FXML private TableColumn<BookingRecord, String> purposeColumn;
    @FXML private TableColumn<BookingRecord, String> statusColumn;
    @FXML private ComboBox<String> bookingFilter;
    @FXML private Button refreshButton;
    @FXML private Button cancelButton;
    @FXML private Button replacementButton;
    @FXML private Label detail;
    private final cn.edu.camera.replacement.ReplacementService replacements = new cn.edu.camera.replacement.ReplacementService(cn.edu.camera.auth.UserSession.current().username());

    // Capture the authenticated identity for this page and its background tasks.
    private final BookingService service = new BookingService(cn.edu.camera.auth.UserSession.current().username());
    private final DateTimeFormatter displayTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private List<BookingRecord> allBookings = List.of();
    private boolean busy;

    @FXML private void initialize() {
        startDate.setValue(LocalDate.now().plusDays(1));
        endDate.setValue(LocalDate.now().plusDays(1));
        idColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(Long.toString(c.getValue().id())));
        equipmentColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().assetCode() + " " + c.getValue().equipmentName()));
        startColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().start().format(displayTime)));
        endColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().end().format(displayTime)));
        purposeColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().purpose()));
        statusColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().statusText()));
        bookingFilter.getItems().setAll("全部记录", "进行中", "已结束");
        bookingFilter.getSelectionModel().selectFirst();
        bookingFilter.valueProperty().addListener((observable, previous, current) -> applyBookingFilter());
        bookings.setPlaceholder(new Label("暂无预约，连接数据库后提交第一条申请。"));
        bookings.getSelectionModel().selectedItemProperty().addListener((o, previous, current) -> updateCancelButton());
        refresh();
    }

    @FXML private void refresh() { refreshWithMessage("数据已刷新。"); }

    private void refreshWithMessage(String message) {
        refreshWithMessage(message, false);
    }

    private void refreshWithMessage(String message, boolean showSuccessMotion) {
        EquipmentOption selected = equipment.getValue();
        execute(service::load, data -> {
            equipment.getItems().setAll(data.equipment());
            equipment.setValue(null);
            if (data.equipment().contains(selected)) equipment.setValue(selected);
            allBookings = List.copyOf(data.bookings());
            applyBookingFilter();
            result.setText(message + " 共 " + data.equipment().size() + " 件状态正常的器材，"
                    + data.bookings().size() + " 条个人记录。");
            if (showSuccessMotion) {
                UiMotion.playSuccessFocus(result);
            }
        }, message.equals("数据已刷新。") ? "刷新失败。" : message + " 列表读取失败。");
    }

    @FXML private void checkTime() {
        try {
            var selected = selectedEquipment();
            var requested = readTime();
            execute(() -> service.hasConflict(selected.id(), requested), conflict ->
                result.setText(conflict
                    ? "该器材已有占用或逾期未还记录。可更换时段或提交待审批申请，由管理员决定。"
                    : "当前未发现时段冲突。最终借用安排以审批结果为准。"), "检查失败。");
        } catch (IllegalArgumentException ex) {
            result.setText(ex.getMessage());
        }
    }

    @FXML private void submit() {
        try {
            var selected = selectedEquipment();
            var requested = readTime();
            String text = purpose.getText();
            if (text == null || text.isBlank()) throw new IllegalArgumentException("请填写借用用途。");
            if (text.strip().codePointCount(0, text.strip().length()) > 500) {
                throw new IllegalArgumentException("用途最多填写 500 个字。");
            }
            execute(() -> service.submit(selected.id(), requested, text), id -> {
                purpose.clear();
                refreshWithMessage("申请 #" + id + " 已提交，等待审批。", true);
            }, "提交未确认，请刷新我的预约查看结果后再试。");
        } catch (IllegalArgumentException ex) {
            result.setText(ex.getMessage());
        }
    }

    @FXML private void cancel() {
        BookingRecord selected = bookings.getSelectionModel().getSelectedItem();
        if (selected == null || (selected.status() != ReservationStatus.PENDING && selected.status() != ReservationStatus.REPLACEMENT_REQUIRED)) {
            result.setText("请选择待审批或待换机申请。");
            return;
        }
        var dialog = new Alert(Alert.AlertType.CONFIRMATION,
                "取消申请 #" + selected.id() + "？记录会保留为已取消。", ButtonType.OK, ButtonType.CANCEL);
        Window owner = ownerWindow();
        if (owner != null) dialog.initOwner(owner);
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        execute(() -> {
            service.cancel(selected.id());
            return selected.id();
        }, id -> refreshWithMessage("申请 #" + id + " 已取消。", true), "取消未确认，请刷新查看最新状态。");
    }

    @FXML private void replaceEquipment() {
        BookingRecord selected=bookings.getSelectionModel().getSelectedItem();
        if(selected==null || selected.status()!=ReservationStatus.REPLACEMENT_REQUIRED) return;
        execute(() -> new ReplacementOptions(replacements.originalEquipment(selected.id()),replacements.candidates(selected.id())), data -> {
            if(data.items().isEmpty()) { result.setText("暂时没有同型号可用器材，可稍后刷新或取消申请。");return; }
            var dialog=new ChoiceDialog<>(data.items().getFirst(),data.items());
            dialog.setTitle("确认换机");dialog.setHeaderText("预约 #"+selected.id()+" · 原借还时段保持不变");
            dialog.setContentText("选择替代器材");
            Window owner = ownerWindow();
            if (owner != null) dialog.initOwner(owner);
            dialog.showAndWait().ifPresent(item -> execute(() -> {
                replacements.replace(selected.id(),data.original(),item.id(),"学生确认同型号故障换机");return null;
            }, ignored -> refreshWithMessage("换机成功，预约已恢复为已批准。", true),"换机失败，请刷新后重试。"));
        }, "查询替代器材失败。");
    }
    private record ReplacementOptions(long original, java.util.List<cn.edu.camera.replacement.EquipmentItem> items) {}

    private EquipmentOption selectedEquipment() {
        if (equipment.getValue() == null) throw new IllegalArgumentException("请先选择器材。");
        return equipment.getValue();
    }

    private TimeWindow readTime() {
        try {
            startDate.commitValue();
            endDate.commitValue();
            if (startDate.getValue() == null || endDate.getValue() == null) {
                throw new IllegalArgumentException("请选择借出和归还日期。");
            }
            return new TimeWindow(startDate.getValue().atTime(LocalTime.parse(startTime.getText().trim())),
                    endDate.getValue().atTime(LocalTime.parse(endTime.getText().trim())));
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("请检查日期，时间格式为 HH:mm，例如 14:30。");
        }
    }

    private <T> void execute(Callable<T> operation, Consumer<T> onSuccess, String failurePrefix) {
        if (busy) return;
        setBusy(true);
        result.setText("正在连接数据库并处理，请稍候…");
        Task<T> task = new Task<>() {
            @Override protected T call() throws Exception { return operation.call(); }
        };
        task.setOnSucceeded(event -> {
            setBusy(false);
            onSuccess.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            setBusy(false);
            result.setText(failurePrefix + " " + task.getException().getMessage());
        });
        Thread worker = new Thread(task, "student-booking-database");
        worker.setDaemon(true);
        worker.start();
    }

    private void setBusy(boolean value) {
        busy = value;
        form.setDisable(value);
        bookingFilter.setDisable(value);
        refreshButton.setDisable(value);
        bookings.setDisable(value);
        updateCancelButton();
    }

    private void updateCancelButton() {
        BookingRecord selected = bookings.getSelectionModel().getSelectedItem();
        cancelButton.setDisable(busy || selected == null || (selected.status() != ReservationStatus.PENDING && selected.status() != ReservationStatus.REPLACEMENT_REQUIRED));
        replacementButton.setDisable(busy || selected == null || selected.status() != ReservationStatus.REPLACEMENT_REQUIRED);
        detail.setText(selected==null ? "选中预约可查看审批意见和归还验收。" :
            "审批意见："+(selected.reviewNote()==null?"暂无":selected.reviewNote())+"　归还验收："+(selected.returnNote()==null?"暂无":selected.returnNote()));
    }

    private void applyBookingFilter() {
        String filter = bookingFilter.getValue();
        bookings.getItems().setAll(allBookings.stream()
                .filter(record -> switch (filter == null ? "全部记录" : filter) {
                    case "进行中" -> switch (record.status()) {
                        case PENDING, APPROVED, CHECKED_OUT, REPLACEMENT_REQUIRED -> true;
                        default -> false;
                    };
                    case "已结束" -> switch (record.status()) {
                        case REJECTED, CANCELLED, RETURNED -> true;
                        default -> false;
                    };
                    default -> true;
                })
                .toList());
        updateCancelButton();
    }

    private Window ownerWindow() {
        return bookings.getScene() == null ? null : bookings.getScene().getWindow();
    }
}
