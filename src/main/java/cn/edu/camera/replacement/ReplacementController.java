package cn.edu.camera.replacement;

import cn.edu.camera.ui.UiMotion;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.stage.Window;

/** JavaFX controller for reporting equipment faults and replacing affected reservations. */
public class ReplacementController {
    @FXML private ComboBox<EquipmentItem> faultyEquipment;
    @FXML private TextArea reason;
    @FXML private Button refreshButton;
    @FXML private Button historyButton;
    @FXML private Button reportFaultButton;
    @FXML private Label result;
    @FXML private HBox workflowStepOne;
    @FXML private HBox workflowStepTwo;
    @FXML private HBox workflowStepThree;
    @FXML private Region workflowLineOne;
    @FXML private Region workflowLineTwo;

    @FXML private TableView<AffectedReservation> affectedReservations;
    @FXML private TableColumn<AffectedReservation, String> reservationIdColumn;
    @FXML private TableColumn<AffectedReservation, String> studentColumn;
    @FXML private TableColumn<AffectedReservation, String> oldEquipmentColumn;
    @FXML private TableColumn<AffectedReservation, String> startColumn;
    @FXML private TableColumn<AffectedReservation, String> endColumn;
    @FXML private TableColumn<AffectedReservation, String> purposeColumn;

    @FXML private TableView<EquipmentItem> candidates;
    @FXML private TableColumn<EquipmentItem, String> candidateCodeColumn;
    @FXML private TableColumn<EquipmentItem, String> candidateNameColumn;
    @FXML private TableColumn<EquipmentItem, String> candidateModelColumn;

    private static final DateTimeFormatter DISPLAY_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final ReplacementService service = new ReplacementService(cn.edu.camera.auth.UserSession.current().username());
    private boolean busy;
    private boolean applyingData;

    @FXML
    private void initialize() {
        reservationIdColumn.setCellValueFactory(c -> text(c.getValue().id()));
        studentColumn.setCellValueFactory(c -> text(c.getValue().studentName()));
        oldEquipmentColumn.setCellValueFactory(c -> text(
                c.getValue().oldAssetCode() + " · " + c.getValue().oldEquipmentName()));
        startColumn.setCellValueFactory(c -> text(c.getValue().start().format(DISPLAY_TIME)));
        endColumn.setCellValueFactory(c -> text(c.getValue().end().format(DISPLAY_TIME)));
        purposeColumn.setCellValueFactory(c -> text(c.getValue().purpose()));

        candidateCodeColumn.setCellValueFactory(c -> text(c.getValue().assetCode()));
        candidateNameColumn.setCellValueFactory(c -> text(c.getValue().name()));
        candidateModelColumn.setCellValueFactory(c -> text(c.getValue().modelCode()));

        affectedReservations.setPlaceholder(new Label("该器材目前没有等待换机的预约。"));
        candidates.setPlaceholder(new Label("选择一条受影响预约后查找同型号替代器材。"));

        faultyEquipment.valueProperty().addListener((observable, previous, current) -> {
            if (!applyingData) {
                loadSelectedEquipment();
            }
        });
        affectedReservations.getSelectionModel().selectedItemProperty().addListener(
                (observable, previous, current) -> loadCandidates(current));
        candidates.getSelectionModel().selectedItemProperty().addListener(
                (observable, previous, current) -> updateActions());
        updateWorkflow(1);
        refresh();
    }

    @FXML
    private void refresh() {
        EquipmentItem selected = faultyEquipment.getValue();
        Long equipmentId = selected == null ? null : selected.id();
        execute(() -> service.load(equipmentId), data -> {
            applyData(data, equipmentId);
            result.setText("数据已刷新。请选择器材登记故障，或继续处理等待换机的预约。");
        }, "刷新失败。");
    }

    private void loadSelectedEquipment() {
        EquipmentItem selected = faultyEquipment.getValue();
        candidates.getItems().clear();
        if (selected == null) {
            affectedReservations.getItems().clear();
            updateActions();
            updateWorkflow(1);
            return;
        }
        execute(() -> service.load(selected.id()), data -> {
            applyData(data, selected.id());
            result.setText(data.affected().isEmpty()
                    ? "该器材没有等待换机的预约。"
                    : "找到 " + data.affected().size() + " 条等待换机的预约，请逐条选择替代器材。");
        }, "读取受影响预约失败。");
    }

    @FXML
    private void reportFault() {
        EquipmentItem selected = faultyEquipment.getValue();
        if (selected == null) {
            result.setText("请先选择故障器材。");
            return;
        }
        try {
            String faultReason = ReplacementService.requireReason(reason.getText());
            ButtonType confirmType = new ButtonType("确认登记", ButtonBar.ButtonData.OK_DONE);
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "器材将进入维修状态，相关已批准预约将转为待换机。\n\n故障原因：" + faultReason,
                    confirmType, ButtonType.CANCEL);
            Window owner = ownerWindow();
            if (owner != null) {
                confirm.initOwner(owner);
            }
            confirm.setTitle("确认登记故障");
            confirm.setHeaderText("确认登记 " + selected.assetCode() + " · " + selected.name() + " 的故障？");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != confirmType) {
                return;
            }
            execute(() -> service.reportFault(selected.id(), faultReason), data -> {
                reason.clear();
                applyData(data, selected.id());
                result.setText("故障已登记，器材已进入维修状态；共有 "
                        + data.affected().size() + " 条已批准预约需要换机。");
                UiMotion.playSuccessFocus(result);
            }, "故障登记结果未确认，请刷新后核对状态。");
        } catch (IllegalArgumentException ex) {
            result.setText(ex.getMessage());
        }
    }

    private void loadCandidates(AffectedReservation reservation) {
        candidates.getItems().clear();
        updateActions();
        if (reservation == null || applyingData) {
            if (!applyingData) {
                updateWorkflow(affectedReservations.getItems().isEmpty() ? 1 : 2);
            }
            return;
        }
        updateWorkflow(3);
        execute(() -> service.candidates(reservation.id()), items -> {
            candidates.getItems().setAll(items);
            result.setText(items.isEmpty()
                    ? "当前没有同型号且时段不冲突的替代器材。"
                    : "找到 " + items.size() + " 件可用替代器材，由学生在我的预约中确认。");
        }, "替代器材查询失败。");
    }

    @FXML private void showHistory() {
        execute(service::history, text -> {
            var area=new TextArea(text);area.setEditable(false);area.setPrefSize(760,440);
            var dialog=new Dialog<Void>();dialog.setTitle("故障与换机记录");
            Window owner = ownerWindow();
            if (owner != null) {
                dialog.initOwner(owner);
            }
            dialog.getDialogPane().setContent(area);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.showAndWait();
        }, "历史记录读取失败。");
    }

    private void applyData(ReplacementService.PageData data, Long selectedEquipmentId) {
        applyingData = true;
        try {
            faultyEquipment.getItems().setAll(data.equipment());
            EquipmentItem selected = data.equipment().stream()
                    .filter(item -> selectedEquipmentId != null && item.id() == selectedEquipmentId)
                    .findFirst().orElse(null);
            faultyEquipment.setValue(selected);
            affectedReservations.getItems().setAll(data.affected());
            candidates.getItems().clear();
        } finally {
            applyingData = false;
        }
        updateActions();
        updateWorkflow(data.affected().isEmpty() ? 1 : 2);
    }

    private void updateWorkflow(int currentStep) {
        UiMotion.updateWorkflow(
                currentStep,
                List.of(workflowStepOne, workflowStepTwo, workflowStepThree),
                List.of(workflowLineOne, workflowLineTwo));
    }

    private <T> void execute(Callable<T> action, Consumer<T> success, String failurePrefix) {
        if (busy) {
            return;
        }
        setBusy(true);
        Task<T> task = new Task<>() {
            @Override protected T call() throws Exception {
                return action.call();
            }
        };
        task.setOnSucceeded(event -> {
            setBusy(false);
            success.accept(task.getValue());
        });
        task.setOnFailed(event -> {
            setBusy(false);
            result.setText(failurePrefix + " " + friendlyMessage(task.getException()));
        });
        Thread worker = new Thread(task, "replacement-database");
        worker.setDaemon(true);
        worker.start();
    }

    private void setBusy(boolean value) {
        busy = value;
        updateActions();
    }

    private void updateActions() {
        faultyEquipment.setDisable(busy);
        affectedReservations.setDisable(busy);
        candidates.setDisable(busy);
        reason.setDisable(busy);
        refreshButton.setDisable(busy);
        historyButton.setDisable(busy);
        reportFaultButton.setDisable(busy || faultyEquipment.getValue() == null);
    }

    private Window ownerWindow() {
        return affectedReservations.getScene() == null
                ? null
                : affectedReservations.getScene().getWindow();
    }

    private static ReadOnlyStringWrapper text(Object value) {
        return new ReadOnlyStringWrapper(String.valueOf(value));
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
