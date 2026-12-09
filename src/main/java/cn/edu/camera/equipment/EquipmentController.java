package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.stage.Window;

/**
 * 1 号模块控制器：从 equipment 表读取器材并显示，同时负责新增、编辑、删除。
 * 数据库访问都放在 JavaFX Task 的后台线程，结果回到应用线程更新表格。
 */
public class EquipmentController {

    @FXML private TableView<Equipment> equipmentTable;
    @FXML private TableColumn<Equipment, String> assetCodeColumn;
    @FXML private TableColumn<Equipment, String> nameColumn;
    @FXML private TableColumn<Equipment, String> categoryColumn;
    @FXML private TableColumn<Equipment, String> modelCodeColumn;
    @FXML private TableColumn<Equipment, EquipmentStatus> statusColumn;
    @FXML private TableColumn<Equipment, String> notesColumn;
    @FXML private TableColumn<Equipment, LocalDateTime> createdAtColumn;
    @FXML private TextField keywordField;
    @FXML private ComboBox<StatusOption> statusFilter;
    @FXML private Button addButton;
    @FXML private Button editButton;
    @FXML private Button deleteButton;
    @FXML private Button refreshButton;
    @FXML private Label summaryLabel;
    @FXML private Label messageLabel;

    private final EquipmentService service = new EquipmentService(cn.edu.camera.auth.UserSession.current().username());
    private boolean loading;

    @FXML
    private void initialize() {
        configureColumns();
        configureStatusFilter();
        equipmentTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        equipmentTable.setPlaceholder(new Label("正在从数据库读取器材列表…"));
        equipmentTable.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> updateActionState());
        updateActionState();
        reload();
    }

    private void configureColumns() {
        assetCodeColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().assetCode()));
        nameColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().name()));
        categoryColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(EquipmentService.categoryLabel(cell.getValue().category())));
        modelCodeColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().modelCode()));

        statusColumn.setCellValueFactory(cell -> new SimpleObjectProperty<>(cell.getValue().status()));
        statusColumn.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(EquipmentStatus item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("status-available", "status-maintenance", "status-retired");
                if (empty || item == null) {
                    setText(null);
                    return;
                }
                setText(EquipmentService.statusLabel(item));
                getStyleClass().add(switch (item) {
                    case AVAILABLE -> "status-available";
                    case MAINTENANCE -> "status-maintenance";
                    case RETIRED -> "status-retired";
                });
            }
        });

        notesColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().notes()));
        notesColumn.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null || item.isBlank()) {
                    setText(null);
                    setTooltip(null);
                    return;
                }
                setText(item);
                setTooltip(new Tooltip(item));
            }
        });

        createdAtColumn.setCellValueFactory(cell -> new SimpleObjectProperty<>(cell.getValue().createdAt()));
        createdAtColumn.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(LocalDateTime item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : EquipmentService.formatCreatedAt(item));
            }
        });
    }

    private void configureStatusFilter() {
        statusFilter.setItems(FXCollections.observableArrayList(
                new StatusOption("全部状态", null),
                new StatusOption(EquipmentService.statusLabel(EquipmentStatus.AVAILABLE), EquipmentStatus.AVAILABLE),
                new StatusOption(EquipmentService.statusLabel(EquipmentStatus.MAINTENANCE), EquipmentStatus.MAINTENANCE),
                new StatusOption(EquipmentService.statusLabel(EquipmentStatus.RETIRED), EquipmentStatus.RETIRED)));
        statusFilter.getSelectionModel().selectFirst();
        // 这里刻意不监听下拉变化：只有点击“查询/刷新/重置”或按回车才重新读取，
        // 避免用户刚选中状态、还没确认就把列表换掉。
    }

    @FXML
    private void reload() {
        reload(null, null);
    }

    /**
     * 重新读取列表。
     *
     * @param successMessage 操作成功后的提示，为 null 时显示普通加载提示
     * @param selectId       加载完成后要选中的器材 id，为 null 时保留当前选中行
     */
    private void reload(String successMessage, Long selectId) {
        if (loading) {
            return;
        }
        loading = true;
        updateActionState();
        messageLabel.setText("正在读取数据库…");
        messageLabel.setStyle("-fx-text-fill: #555;");

        String keyword = keywordField.getText();
        EquipmentStatus status = statusFilter.getValue() == null ? null : statusFilter.getValue().status();
        Long preferredId = selectId != null ? selectId : selectedEquipmentId();

        Task<List<Equipment>> task = new Task<>() {
            @Override
            protected List<Equipment> call() throws Exception {
                return service.loadEquipment(keyword, status);
            }
        };
        task.setOnSucceeded(event -> {
            List<Equipment> items = task.getValue();
            showItems(items, preferredId);
            if (successMessage != null) {
                messageLabel.setText(successMessage + "当前列表共 " + items.size() + " 件器材。");
            }
            loading = false;
            updateActionState();
        });
        task.setOnFailed(event -> {
            equipmentTable.getItems().clear();
            equipmentTable.setPlaceholder(new Label("读取失败，请检查数据库配置后点击“刷新”重试。"));
            summaryLabel.setText("未加载");
            messageLabel.setText("读取器材列表失败：" + friendlyError(task.getException())
                    + "\n请确认已执行 database/001_schema.sql 与 002_demo_data.sql，"
                    + "并按 config/db.example.properties 填写 config/db.properties。");
            messageLabel.setStyle("-fx-text-fill: #b91c1c;");
            loading = false;
            updateActionState();
        });

        Thread worker = new Thread(task, "equipment-load");
        worker.setDaemon(true);
        worker.start();
    }

    private void showItems(List<Equipment> items, Long selectedId) {
        equipmentTable.setItems(FXCollections.observableArrayList(items));
        if (items.isEmpty()) {
            equipmentTable.setPlaceholder(new Label("没有符合条件的器材，可以清空搜索条件后重试。"));
        }
        EquipmentSummary summary = EquipmentSummary.of(items);
        summaryLabel.setText(summary.description());

        if (selectedId != null) {
            items.stream()
                    .filter(item -> item.id() == selectedId)
                    .findFirst()
                    .ifPresent(item -> equipmentTable.getSelectionModel().select(item));
        }

        messageLabel.setText("已从数据库加载 " + items.size() + " 件器材。");
        messageLabel.setStyle("-fx-text-fill: #555;");
    }

    @FXML
    private void resetFilters() {
        keywordField.clear();
        statusFilter.getSelectionModel().selectFirst();
        reload();
    }

    @FXML
    private void createEquipment() {
        EquipmentEditorDialog.showForCreate(ownerWindow()).ifPresent(data ->
                runMutation("新增成功：", () -> service.create(
                        data.assetCode(), data.name(), data.category(), data.modelCode(),
                        data.status(), data.notes())));
    }

    @FXML
    private void editEquipment() {
        Equipment selected = selectedEquipment();
        if (selected == null) {
            return;
        }
        EquipmentEditorDialog.showForEdit(ownerWindow(), selected).ifPresent(data ->
                runMutation("修改成功：", () -> {
                    service.update(selected.id(), data.assetCode(), data.name(), data.category(),
                            data.modelCode(), data.status(), data.notes());
                    return selected.id();
                }));
    }

    @FXML
    private void deleteEquipment() {
        Equipment selected = selectedEquipment();
        if (selected == null) {
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        Window owner = ownerWindow();
        if (owner != null) {
            confirm.initOwner(owner);
        }
        confirm.setTitle("删除器材");
        confirm.setHeaderText("确定删除 " + selected.assetCode() + "（" + selected.name() + "）？");
        confirm.setContentText("删除后不可恢复。如果只是暂停使用，建议把状态改为“已退役”。");
        ButtonType deleteType = new ButtonType("删除", ButtonBar.ButtonData.LEFT);
        confirm.getButtonTypes().setAll(deleteType, ButtonType.CANCEL);

        Optional<ButtonType> choice = confirm.showAndWait();
        if (choice.isPresent() && choice.get() == deleteType) {
            runMutation("已删除：", () -> {
                service.delete(selected.id());
                return null;
            });
        }
    }

    /**
     * 在后台线程执行写操作，成功后按操作前的筛选条件刷新列表。
     * 失败时保留当前表格内容，只把错误显示在底部，避免用户刚填的数据白填。
     */
    private void runMutation(String successPrefix, Callable<Long> action) {
        if (loading) {
            return;
        }
        loading = true;
        updateActionState();
        messageLabel.setText("正在保存…");
        messageLabel.setStyle("-fx-text-fill: #555;");

        Task<Long> task = new Task<>() {
            @Override
            protected Long call() throws Exception {
                return action.call();
            }
        };
        task.setOnSucceeded(event -> {
            loading = false;
            updateActionState();
            reload(successPrefix, task.getValue());
        });
        task.setOnFailed(event -> {
            loading = false;
            updateActionState();
            messageLabel.setText("操作失败：" + friendlyError(task.getException()));
            messageLabel.setStyle("-fx-text-fill: #b91c1c;");
        });

        Thread worker = new Thread(task, "equipment-mutation");
        worker.setDaemon(true);
        worker.start();
    }

    private void updateActionState() {
        boolean noSelection = selectedEquipment() == null;
        addButton.setDisable(loading);
        editButton.setDisable(loading || noSelection);
        deleteButton.setDisable(loading || noSelection);
        refreshButton.setDisable(loading);
    }

    private Equipment selectedEquipment() {
        return equipmentTable.getSelectionModel().getSelectedItem();
    }

    private Long selectedEquipmentId() {
        Equipment selected = selectedEquipment();
        return selected == null ? null : selected.id();
    }

    private Window ownerWindow() {
        return equipmentTable.getScene() == null ? null : equipmentTable.getScene().getWindow();
    }

    /** 把数据库/校验异常翻译成用户能照着处理的提示。 */
    private static String friendlyError(Throwable throwable) {
        Throwable root = rootCause(throwable);
        if (root instanceof IllegalArgumentException) {
            return root.getMessage();
        }
        if (root instanceof SQLException sqlException) {
            return switch (sqlException.getErrorCode()) {
                case 1062 -> "器材编号已存在，请换一个编号后重试。";
                case 1451, 1452 -> "该器材已被预约或换机记录引用，不能删除；"
                        + "请改用“已退役”状态，或先处理相关记录。";
                case 1406 -> "输入内容超过数据库字段长度，请缩短后重试。";
                default -> messageOf(sqlException);
            };
        }
        return messageOf(root);
    }

    private static Throwable rootCause(Throwable throwable) {
        if (throwable == null) {
            return new IllegalStateException("未知错误");
        }
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private static String messageOf(Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.isBlank()
                ? throwable.getClass().getSimpleName()
                : message;
    }

    /** 状态下拉项：数据库枚举与界面中文标签的对应关系。 */
    private record StatusOption(String label, EquipmentStatus status) {
        @Override
        public String toString() {
            return label;
        }
    }
}
