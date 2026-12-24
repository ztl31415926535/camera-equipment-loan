package cn.edu.camera.replacement;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.equipment.Equipment;
import cn.edu.camera.equipment.EquipmentService;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import cn.edu.camera.ui.UiMotion;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.animation.PauseTransition;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.stage.Window;
import javafx.util.Duration;

public class ReplacementController implements AutoCloseable {
    enum ImpactFilter {
        ALL("全部"), WAITING("待换机"), APPROVED("已批准"), PENDING("待审批"), CHECKED_OUT("已领用");

        private final String label;
        ImpactFilter(String label) { this.label = label; }
        @Override public String toString() { return label; }

        boolean includes(AffectedReservation row) {
            return switch (this) {
                case ALL -> true;
                case WAITING -> row.status() == ReservationStatus.REPLACEMENT_REQUIRED;
                case APPROVED -> row.status() == ReservationStatus.APPROVED;
                case PENDING -> row.status() == ReservationStatus.PENDING;
                case CHECKED_OUT -> row.status() == ReservationStatus.CHECKED_OUT;
            };
        }
    }

    @FXML private Button pickEquipmentButton, clearEquipmentButton, refreshButton, historyButton, reportFaultButton;
    @FXML private Button studentFaultInboxButton;
    @FXML private ScrollPane replacementPage;
    @FXML private TextArea reason;
    @FXML private Label selectedName, selectedMeta, result, impactSummary, checkedOutNotice;
    @FXML private HBox workflowStepOne, workflowStepTwo, workflowStepThree;
    @FXML private Region workflowLineOne, workflowLineTwo;
    @FXML private ComboBox<ImpactFilter> impactFilter;
    @FXML private TableView<AffectedReservation> affectedReservations;
    @FXML private TableColumn<AffectedReservation, String> reservationIdColumn, studentColumn, timeColumn, purposeColumn;
    @FXML private TableColumn<AffectedReservation, AffectedReservation> reservationStatusColumn;

    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final String username = UserSession.current().username();
    private final ReplacementService service = new ReplacementService(username);
    private final EquipmentService catalog = new EquipmentService(username);
    private EquipmentItem selected;
    private StudentFaultReport selectedStudentFault;
    private Runnable refreshStudentFaultInbox = () -> {};
    private List<AffectedReservation> affected = List.of();
    private final PauseTransition resetWorkflow = new PauseTransition(Duration.millis(850));
    private String receiptMessage;
    private boolean previewReady;
    private boolean busy;
    private boolean closed;

    @FXML
    private void initialize() {
        reservationIdColumn.setCellValueFactory(c -> text(c.getValue().id()));
        studentColumn.setCellValueFactory(c -> text(c.getValue().studentName()));
        timeColumn.setCellValueFactory(c -> text(c.getValue().start().format(DISPLAY_TIME)
                + "\n" + c.getValue().end().format(DISPLAY_TIME)));
        reservationStatusColumn.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue()));
        reservationStatusColumn.setCellFactory(column -> new TableCell<>() {
            private final Label chip = new Label();

            @Override protected void updateItem(AffectedReservation row, boolean empty) {
                super.updateItem(row, empty);
                if (empty || row == null) {
                    setGraphic(null);
                    return;
                }
                LocalDateTime now = LocalDateTime.now();
                chip.setText(row.statusText(now));
                chip.getStyleClass().setAll("label", "replacement-status", switch (row.status()) {
                    case APPROVED -> "replacement-approved";
                    case REPLACEMENT_REQUIRED -> "replacement-waiting";
                    case CHECKED_OUT -> row.overdueAt(now) ? "replacement-overdue" : "replacement-checked-out";
                    default -> "replacement-pending";
                });
                setGraphic(chip);
            }
        });
        purposeColumn.setCellValueFactory(c -> text(c.getValue().purpose()));
        affectedReservations.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        impactFilter.getItems().setAll(ImpactFilter.values());
        impactFilter.setValue(ImpactFilter.ALL);
        impactFilter.valueProperty().addListener((obs, old, current) -> filterAffected());
        filterAffected();
        resetWorkflow.setOnFinished(event -> updateWorkflow(1));
        updateWorkflow(1);
        updateActions();
    }

    @FXML
    private void pickEquipment() {
        String previousMessage = result.getText();
        result.setText("正在读取器材目录…");
        execute(() -> catalog.loadEquipment(null, null), items -> {
            result.setText(previousMessage);
            long selectedId = selected == null ? 0 : selected.id();
            new FaultEquipmentPicker(items, selectedId).createDialog(ownerWindow())
                    .showAndWait().ifPresent(this::selectEquipment);
        }, error -> result.setText("读取器材目录失败。" + BackgroundTasks.message(error)));
    }

    private void selectEquipment(Equipment equipment) {
        clearStudentFaultSelection();
        selectAsset(new EquipmentItem(equipment.id(), equipment.assetCode(), equipment.name(),
                equipment.modelCode(), equipment.status()));
    }

    private void selectAsset(EquipmentItem equipment) {
        resetWorkflow.stop();
        if (selected == null || selected.id() != equipment.id() || receiptMessage != null) {
            receiptMessage = null;
            previewReady = false;
            affected = List.of();
            updateWorkflow(1);
            impactFilter.setValue(ImpactFilter.ALL);
        }
        selected = equipment;
        updateEquipmentSummary();
        refresh();
    }

    @FXML
    private void clearEquipment() {
        if (busy || selected == null || receiptMessage != null) return;
        selected = null;
        clearStudentFaultSelection();
        previewReady = false;
        affected = List.of();
        impactFilter.setValue(ImpactFilter.ALL);
        filterAffected();
        updateEquipmentSummary();
        result.setText("选择器材后，可预览受影响的预约。");
        updateWorkflow(1);
        updateActions();
    }

    private void clearStudentFaultSelection() {
        if (selectedStudentFault != null) reason.clear();
        selectedStudentFault = null;
    }

    @FXML
    private void refresh() {
        if (selected == null) return;
        result.setText(receiptMessage == null ? "正在核对受影响的预约…" : receiptMessage);
        loadPreview();
    }

    private void loadPreview() {
        long equipmentId = selected.id();
        String receiptText = receiptMessage;
        previewReady = false;
        affected = List.of();
        filterAffected();
        execute(() -> service.load(equipmentId), data -> {
            selected = data.equipment();
            affected = data.affected();
            previewReady = true;
            updateEquipmentSummary();
            filterAffected();
            if (receiptText == null
                    && (selected.status() != EquipmentStatus.MAINTENANCE || selectedStudentFault != null)) {
                updateWorkflow(2);
            }
            updateActions();
            if (receiptText != null) {
                result.setText(receiptText);
            } else if (selected.status() == EquipmentStatus.MAINTENANCE && selectedStudentFault == null) {
                result.setText(affected.isEmpty()
                        ? "该器材已在维修中，无需重复登记故障；当前没有未结束的受影响预约。"
                        : "该器材已在维修中，无需重复登记故障；可在下方查看受影响的预约。");
            } else {
                result.setText(affected.isEmpty() ? "核对完成，该器材没有未结束的受影响预约。" : "核对完成。请检查预约状态并填写故障原因。");
            }
        }, error -> {
            result.setText(receiptText == null
                    ? "读取预约失败，请刷新重试。" + BackgroundTasks.message(error)
                    : receiptText + "\n预约列表刷新失败，请点击刷新重试。");
        });
    }

    private void updateEquipmentSummary() {
        selectedMeta.setVisible(selected != null);
        selectedMeta.setManaged(selected != null);
        if (selected == null) {
            selectedName.setText("尚未选择故障器材");
            selectedMeta.setText("");
            return;
        }
        selectedName.setText(selected.name());
        selectedMeta.setText(selected.assetCode() + " · " + selected.modelCode() + " · " + selected.statusText()
                + (selectedStudentFault == null ? "" : "\n来自学生报障 · 预约 #" + selectedStudentFault.reservationId()));
    }

    public void connectStudentFaultInbox(long count, Runnable refreshCount) {
        refreshStudentFaultInbox = refreshCount;
        showStudentFaultCount(count);
    }

    public void showStudentFaultCount(long count) {
        studentFaultInboxButton.setText("待确认报障 " + count + " 件");
        studentFaultInboxButton.setVisible(count > 0);
        studentFaultInboxButton.setManaged(count > 0);
    }

    public void revealStudentFaultInbox() {
        replacementPage.setVvalue(0);
        studentFaultInboxButton.requestFocus();
    }

    @FXML private void showStudentFaultInbox() {
        execute(service::pendingStudentFaultReports, reports -> {
            showStudentFaultCount(reports.stream().map(row -> row.equipment().id()).distinct().count());
            refreshStudentFaultInbox.run();
            if (reports.isEmpty()) {
                result.setText("暂无待确认的学生报障。");
                return;
            }
            StudentFaultInboxDialog.pick(ownerWindow(), reports).ifPresent(choice -> {
                if (choice.archive()) archiveRetiredReport(choice.report());
                else useStudentFaultReport(choice.report());
            });
        }, error -> result.setText("读取待确认报障失败。" + BackgroundTasks.message(error)));
    }

    private void useStudentFaultReport(StudentFaultReport report) {
        selectedStudentFault = report;
        reason.setText(report.reason());
        updateWorkflow(1);
        selectAsset(report.equipment());
    }

    private void archiveRetiredReport(StudentFaultReport report) {
        var confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "器材 " + report.equipment().assetCode() + " 已退役。归档后该报障将退出待确认列表。",
                ButtonType.OK, ButtonType.CANCEL);
        if (ownerWindow() != null) confirm.initOwner(ownerWindow());
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        execute(() -> {
            service.archiveRetiredStudentFault(report.id(), report.equipment().id());
            return null;
        }, ignored -> {
            result.setText("已归档退役器材的学生报障。");
            refreshStudentFaultInbox.run();
        }, error -> {
            result.setText("归档失败。" + BackgroundTasks.message(error));
            refreshStudentFaultInbox.run();
        });
    }

    private void filterAffected() {
        affectedReservations.getSelectionModel().clearSelection();
        var filter = impactFilter.getValue();
        affectedReservations.getItems().setAll(affected.stream().filter(filter::includes).toList());
        ReplacementImpact impact = ReplacementImpact.of(affected, LocalDateTime.now());
        impactSummary.setText(previewReady ? impact.summary() : "");
        boolean showReturnNotice = previewReady && impact.hasCheckedOut();
        checkedOutNotice.setVisible(showReturnNotice);
        checkedOutNotice.setManaged(showReturnNotice);
        checkedOutNotice.setText(showReturnNotice
                ? impact.checkedOutLine() + "：原预约保持「已领用」，不会自动换机。请先办理归还并完成归还验收。"
                : "");
        affectedReservations.setPlaceholder(new Label(previewReady
                ? (affected.isEmpty() ? "该器材当前没有未结束的受影响预约。" : "没有符合筛选条件的受影响预约。")
                : "选择器材后核对受影响的预约。"));
    }

    @FXML
    private void reportFault() {
        if (selected == null || !previewReady || busy || receiptMessage != null) return;
        if (selected.status() == EquipmentStatus.MAINTENANCE && selectedStudentFault == null) {
            result.setText("该器材已在维修中，无需重复登记故障。请刷新核对受影响的预约。");
            return;
        }
        final String faultReason;
        try {
            faultReason = ReplacementService.requireReason(reason.getText());
        } catch (IllegalArgumentException error) {
            result.setText(error.getMessage());
            return;
        }

        if (!FaultConfirmDialog.confirm(ownerWindow(), selected, faultReason, affected, LocalDateTime.now())) return;

        long equipmentId = selected.id();
        var studentFault = selectedStudentFault;
        result.setText("正在登记故障…");
        execute(() -> studentFault == null ? service.reportFault(equipmentId, faultReason)
                : service.confirmStudentFault(studentFault.id(), equipmentId, faultReason), this::showReceipt, error -> {
            result.setText("故障登记结果未确认，请刷新核对。" + BackgroundTasks.message(error));
            if (studentFault != null) refreshStudentFaultInbox.run();
        });
    }

    private void showReceipt(ReplacementService.FaultReceipt receipt) {
        reason.clear();
        selectedStudentFault = null;
        refreshStudentFaultInbox.run();
        selected = new EquipmentItem(selected.id(), selected.assetCode(), selected.name(), selected.modelCode(),
                EquipmentStatus.MAINTENANCE);
        updateEquipmentSummary();
        receiptMessage = "故障已登记，器材已标为维修中。本次新增待换机 "
                + receipt.newlyWaiting() + " 条，另有 " + receipt.pendingAffected() + " 条待审批预约受影响。";
        if (receipt.checkedOutAffected() > 0) {
            receiptMessage += "\n" + receipt.checkedOutLine()
                    + "：原预约保持「已领用」，不会自动换机。请先办理归还并完成归还验收。";
        }
        result.setText(receiptMessage);
        if (UiMotion.enabled()) {
            updateWorkflow(3);
            resetWorkflow.playFromStart();
        } else {
            updateWorkflow(1);
        }
        UiMotion.playSuccessFocus(result);
        // Make the newly waiting rows visible even if an old status filter was active.
        impactFilter.setValue(ImpactFilter.ALL);
        loadPreview();
    }

    @FXML
    private void showHistory() {
        execute(service::history, history -> {
            var area = new TextArea(history);
            area.setEditable(false);
            area.setWrapText(true);
            area.setPrefSize(740, 400);
            var dialog = new Dialog<Void>();
            dialog.setTitle("故障与换机记录");
            if (ownerWindow() != null) dialog.initOwner(ownerWindow());
            dialog.getDialogPane().setContent(area);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.showAndWait();
        }, error -> result.setText("读取故障与换机记录失败。" + BackgroundTasks.message(error)));
    }

    private void updateWorkflow(int currentStep) {
        UiMotion.updateWorkflow(currentStep, List.of(workflowStepOne, workflowStepTwo, workflowStepThree),
                List.of(workflowLineOne, workflowLineTwo));
    }

    private <T> void execute(Callable<T> action, Consumer<T> success, Consumer<Throwable> failure) {
        if (busy || closed) return;
        setBusy(true);
        BackgroundTasks.run("replacement-database", action, value -> {
            if (closed) return;
            setBusy(false);
            success.accept(value);
        }, error -> {
            if (closed) return;
            setBusy(false);
            failure.accept(error);
        });
    }

    private void setBusy(boolean value) {
        busy = value;
        updateActions();
    }

    private void updateActions() {
        pickEquipmentButton.setDisable(busy);
        studentFaultInboxButton.setDisable(busy);
        boolean canClear = selected != null && receiptMessage == null;
        clearEquipmentButton.setVisible(canClear);
        clearEquipmentButton.setManaged(canClear);
        clearEquipmentButton.setDisable(busy || !canClear);
        affectedReservations.setDisable(busy);
        // A pending student report is still confirmable; all other maintenance proofs are read-only.
        boolean maintenance = selected != null && selected.status() == EquipmentStatus.MAINTENANCE
                && selectedStudentFault == null;
        reason.setDisable(busy || receiptMessage != null || (previewReady && maintenance));
        impactFilter.setDisable(busy || !previewReady);
        refreshButton.setDisable(busy || selected == null);
        historyButton.setDisable(busy);
        reportFaultButton.setDisable(busy || !previewReady || receiptMessage != null || maintenance);
    }

    private Window ownerWindow() {
        return affectedReservations.getScene() == null ? null : affectedReservations.getScene().getWindow();
    }

    private static ReadOnlyStringWrapper text(Object value) {
        return new ReadOnlyStringWrapper(String.valueOf(value));
    }

    @Override public void close() {
        closed = true;
        resetWorkflow.stop();
    }
}
