package cn.edu.camera.replacement;

import cn.edu.camera.auth.UserSession;
import cn.edu.camera.common.BackgroundTasks;
import cn.edu.camera.equipment.Equipment;
import cn.edu.camera.equipment.EquipmentService;
import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import cn.edu.camera.ui.UiMotion;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

public class ReplacementController implements AutoCloseable {
    enum ImpactFilter {
        ALL("全部"), APPROVED("已批准"), UNAPPROVED("未批准");

        private final String label;
        ImpactFilter(String label) { this.label = label; }
        @Override public String toString() { return label; }

        boolean includes(AffectedReservation row) {
            return switch (this) {
                case ALL -> true;
                case APPROVED -> row.status() == ReservationStatus.APPROVED
                        || row.status() == ReservationStatus.REPLACEMENT_REQUIRED;
                case UNAPPROVED -> row.status() == ReservationStatus.PENDING;
            };
        }
    }

    @FXML private Button pickEquipmentButton, clearEquipmentButton, refreshButton, historyButton, reportFaultButton;
    @FXML private TextArea reason;
    @FXML private Label selectedName, selectedMeta, result, impactSummary, candidateHint;
    @FXML private HBox workflowStepOne, workflowStepTwo, workflowStepThree;
    @FXML private Region workflowLineOne, workflowLineTwo;
    @FXML private ComboBox<ImpactFilter> impactFilter;
    @FXML private TableView<AffectedReservation> affectedReservations;
    @FXML private TableColumn<AffectedReservation, String> reservationIdColumn, studentColumn, timeColumn, purposeColumn;
    @FXML private TableColumn<AffectedReservation, ReservationStatus> reservationStatusColumn;
    @FXML private VBox candidatePanel;
    @FXML private TableView<EquipmentItem> candidates;
    @FXML private TableColumn<EquipmentItem, String> candidateCodeColumn, candidateNameColumn, candidateModelColumn;

    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final String username = UserSession.current().username();
    private final ReplacementService service = new ReplacementService(username);
    private final EquipmentService catalog = new EquipmentService(username);
    private EquipmentItem selected;
    private List<AffectedReservation> affected = List.of();
    private boolean previewReady;
    private boolean reportedForSelection;
    private boolean busy;
    private boolean closed;

    @FXML
    private void initialize() {
        reservationIdColumn.setCellValueFactory(c -> text(c.getValue().id()));
        studentColumn.setCellValueFactory(c -> text(c.getValue().studentName()));
        timeColumn.setCellValueFactory(c -> text(c.getValue().start().format(DISPLAY_TIME)
                + "\n" + c.getValue().end().format(DISPLAY_TIME)));
        reservationStatusColumn.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(c.getValue().status()));
        reservationStatusColumn.setCellFactory(column -> new TableCell<>() {
            private final Label chip = new Label();

            @Override protected void updateItem(ReservationStatus status, boolean empty) {
                super.updateItem(status, empty);
                if (empty || status == null) {
                    setGraphic(null);
                    return;
                }
                chip.setText(status.label());
                chip.getStyleClass().setAll("label", "replacement-status", switch (status) {
                    case APPROVED -> "replacement-approved";
                    case REPLACEMENT_REQUIRED -> "replacement-waiting";
                    default -> "replacement-pending";
                });
                setGraphic(chip);
            }
        });
        purposeColumn.setCellValueFactory(c -> text(c.getValue().purpose()));
        affectedReservations.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        candidateCodeColumn.setCellValueFactory(c -> text(c.getValue().assetCode()));
        candidateNameColumn.setCellValueFactory(c -> text(c.getValue().name()));
        candidateModelColumn.setCellValueFactory(c -> text(c.getValue().modelCode()));
        candidates.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        impactFilter.getItems().setAll(ImpactFilter.values());
        impactFilter.setValue(ImpactFilter.ALL);
        impactFilter.valueProperty().addListener((obs, old, current) -> filterAffected());
        affectedReservations.getSelectionModel().selectedItemProperty().addListener(
                (obs, old, row) -> loadCandidates(row));
        closeCandidatePanel();
        filterAffected();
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
        if (selected == null || selected.id() != equipment.id()) {
            reportedForSelection = false;
            previewReady = false;
            affected = List.of();
            selected = new EquipmentItem(equipment.id(), equipment.assetCode(), equipment.name(),
                    equipment.modelCode(), equipment.status());
            updateEquipmentSummary();
            updateWorkflow(1);
            impactFilter.setValue(ImpactFilter.ALL);
        }
        refresh();
    }

    @FXML
    private void clearEquipment() {
        if (busy || selected == null || reportedForSelection) return;
        selected = null;
        previewReady = false;
        affected = List.of();
        impactFilter.setValue(ImpactFilter.ALL);
        filterAffected();
        updateEquipmentSummary();
        result.setText("选择器材后，可预览受影响的预约。");
        updateWorkflow(1);
        updateActions();
    }

    @FXML
    private void refresh() {
        if (selected == null) return;
        result.setText("正在核对受影响的预约…");
        loadPreview(null);
    }

    private void loadPreview(String receiptText) {
        long equipmentId = selected.id();
        previewReady = false;
        affected = List.of();
        filterAffected();
        execute(() -> service.load(equipmentId), data -> {
            selected = data.equipment();
            affected = data.affected();
            previewReady = true;
            updateEquipmentSummary();
            filterAffected();
            updateWorkflow(reportedForSelection ? 3 : 2);
            updateActions();
            result.setText(receiptText == null
                    ? (affected.isEmpty() ? "核对完成，该器材没有未结束的受影响预约。" : "核对完成。请检查预约状态并填写故障原因。")
                    : receiptText);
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
        selectedMeta.setText(selected.assetCode() + " · " + selected.modelCode() + " · " + selected.statusText());
    }

    private void filterAffected() {
        affectedReservations.getSelectionModel().clearSelection();
        var filter = impactFilter.getValue();
        affectedReservations.getItems().setAll(affected.stream().filter(filter::includes).toList());
        long unapproved = affected.stream().filter(ImpactFilter.UNAPPROVED::includes).count();
        impactSummary.setText(previewReady
                ? "已批准 " + (affected.size() - unapproved) + " 条 · 未批准 " + unapproved + " 条" : "");
        affectedReservations.setPlaceholder(new Label(previewReady
                ? "没有符合筛选条件的受影响预约。" : "选择器材后核对受影响的预约。"));
        closeCandidatePanel();
    }

    @FXML
    private void reportFault() {
        if (selected == null || !previewReady || busy) return;
        final String faultReason;
        try {
            faultReason = ReplacementService.requireReason(reason.getText());
        } catch (IllegalArgumentException error) {
            result.setText(error.getMessage());
            return;
        }

        long approved = affected.stream().filter(row -> row.status() == ReservationStatus.APPROVED).count();
        long pending = affected.stream().filter(ImpactFilter.UNAPPROVED::includes).count();
        var confirmType = new ButtonType("确认登记", ButtonBar.ButtonData.OK_DONE);
        var confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "器材将标为维修中。预计 " + approved + " 条已批准预约将转为待换机，另有 "
                        + pending + " 条待审批预约受影响，继续保持待审批。\n\n故障原因：" + faultReason,
                confirmType, ButtonType.CANCEL);
        if (ownerWindow() != null) confirm.initOwner(ownerWindow());
        confirm.setTitle("确认登记故障");
        confirm.setHeaderText(selected.assetCode() + " · " + selected.name());
        confirm.getDialogPane().setPrefWidth(565);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != confirmType) return;

        long equipmentId = selected.id();
        result.setText("正在登记故障…");
        execute(() -> service.reportFault(equipmentId, faultReason), this::showReceipt,
                error -> result.setText("故障登记结果未确认，请刷新核对。" + BackgroundTasks.message(error)));
    }

    private void showReceipt(ReplacementService.FaultReceipt receipt) {
        reason.clear();
        reportedForSelection = true;
        selected = new EquipmentItem(selected.id(), selected.assetCode(), selected.name(), selected.modelCode(),
                EquipmentStatus.MAINTENANCE);
        updateEquipmentSummary();
        String message = "故障已登记，器材已标为维修中。本次新增待换机 "
                + receipt.newlyWaiting() + " 条，另有 " + receipt.pendingAffected() + " 条待审批预约受影响。";
        result.setText(message);
        updateWorkflow(3);
        UiMotion.playSuccessFocus(result);
        loadPreview(message);
    }

    private void loadCandidates(AffectedReservation reservation) {
        closeCandidatePanel();
        if (reservation == null || reservation.status() != ReservationStatus.REPLACEMENT_REQUIRED) return;
        candidatePanel.setVisible(true);
        candidatePanel.setManaged(true);
        candidateHint.setText("正在查询同型号备机…");
        execute(() -> service.candidates(reservation.id()), items -> {
            candidates.getItems().setAll(items);
            candidateHint.setText(items.isEmpty() ? "当前没有符合原借还时段的同型号备机。"
                    : "共 " + items.size() + " 件 · 由学生在我的预约中确认");
        }, error -> candidateHint.setText("读取备机失败。" + BackgroundTasks.message(error)));
    }

    private void closeCandidatePanel() {
        candidates.getItems().clear();
        candidatePanel.setVisible(false);
        candidatePanel.setManaged(false);
        candidateHint.setText("");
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
        boolean canClear = selected != null && !reportedForSelection;
        clearEquipmentButton.setVisible(canClear);
        clearEquipmentButton.setManaged(canClear);
        clearEquipmentButton.setDisable(busy || !canClear);
        affectedReservations.setDisable(busy);
        candidates.setDisable(busy);
        reason.setDisable(busy);
        impactFilter.setDisable(busy || !previewReady);
        refreshButton.setDisable(busy || selected == null);
        historyButton.setDisable(busy);
        reportFaultButton.setDisable(busy || !previewReady);
    }

    private Window ownerWindow() {
        return affectedReservations.getScene() == null ? null : affectedReservations.getScene().getWindow();
    }

    private static ReadOnlyStringWrapper text(Object value) {
        return new ReadOnlyStringWrapper(String.valueOf(value));
    }

    @Override public void close() {
        closed = true;
    }
}
