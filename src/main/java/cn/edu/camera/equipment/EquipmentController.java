package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.io.File;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TableRow;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

/**
 * 1 号模块控制器：从 equipment 表读取器材并显示，同时负责新增、编辑、删除。
 * 数据库访问都放在 JavaFX Task 的后台线程，结果回到应用线程更新表格。
 */
public class EquipmentController {

    private static final int DEFAULT_PAGE_SIZE = 7;
    private static final double TABLE_HEADER_HEIGHT = 36;
    private static final double TABLE_ROW_HEIGHT = 34;
    private static final double TABLE_FRAME_HEIGHT = 2;

    @FXML private TableView<Equipment> equipmentTable;
    @FXML private TableColumn<Equipment, String> nameColumn;
    @FXML private TableColumn<Equipment, String> brandColumn;
    @FXML private TableColumn<Equipment, String> categoryColumn;
    @FXML private TableColumn<Equipment, String> modelCodeColumn;
    @FXML private TextField keywordField;
    @FXML private ComboBox<String> categoryFilter;
    @FXML private ComboBox<String> brandFilter;
    @FXML private ComboBox<String> modelFilter;
    @FXML private ComboBox<EquipmentStatus> statusFilter;
    @FXML private Button addButton;
    @FXML private Button refreshButton;
    @FXML private Button importButton;
    @FXML private Button exportButton;
    @FXML private Button templateButton;
    @FXML private Button importSkippedButton;
    @FXML private Button prevPageButton;
    @FXML private Button nextPageButton;
    @FXML private TextField pageField;
    @FXML private Label pageTotalLabel;
    @FXML private Label summaryLabel;
    @FXML private Label messageLabel;
    @FXML private StackPane messageBox;
    @FXML private HBox specFilterRow;
    @FXML private FlowPane specFilterPane;

    private final EquipmentService service = new EquipmentService(cn.edu.camera.auth.UserSession.current().username());
    private List<Equipment> allItems = List.of();
    private List<Equipment> filteredItems = List.of();
    private List<SpecDefinition> specDefinitions = List.of();
    private Map<Long, Map<String, String>> specValues = Map.of();
    private final Map<String, ComboBox<String>> specControls = new LinkedHashMap<>();
    private int currentPage = 1;
    private int pageSize = DEFAULT_PAGE_SIZE;
    private int totalPages;
    private boolean loading;
    private boolean filtering;
    private boolean rebuildingSpecFilters;
    private List<String> lastImportSkipped = List.of();
    private List<String> pendingImportSkipped = List.of();

    @FXML
    private void initialize() {
        configureColumns();
        configureCatalogFilters();
        configurePagination();
        equipmentTable.heightProperty().addListener((observable, oldHeight, newHeight) ->
                updatePageSizeForHeight(newHeight.doubleValue()));
        equipmentTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        equipmentTable.setPlaceholder(new Label("正在从数据库读取器材列表…"));
        equipmentTable.setRowFactory(table -> {
            TableRow<Equipment> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2 && !row.isEmpty()) {
                    showDetails();
                }
            });
            return row;
        });
        equipmentTable.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> updateActionState());
        messageLabel.setText("");
        messageLabel.textProperty().addListener((observable, oldValue, newValue) -> {
            boolean visible = newValue != null && !newValue.isBlank();
            messageBox.setVisible(visible);
            messageBox.setManaged(visible);
        });
        messageBox.setVisible(false);
        messageBox.setManaged(false);
        updateActionState();
        reload();
    }

    private void configureColumns() {
        nameColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().name()));
        brandColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(EquipmentService.brandLabel(cell.getValue().brand())));
        categoryColumn.setCellValueFactory(cell ->
                new SimpleStringProperty(EquipmentService.categoryLabel(cell.getValue().category())));
        modelCodeColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().modelCode()));
    }

    /** 与器材预约页一致的类别/品牌/型号联动，筛选在已加载数据上完成，不再查库。 */
    private void configureCatalogFilters() {
        statusFilter.getItems().setAll(EquipmentStatus.values());
        statusFilter.getItems().addFirst(null);
        statusFilter.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(EquipmentStatus status) {
                return status == null ? "全部状态" : EquipmentService.statusLabel(status);
            }

            @Override
            public EquipmentStatus fromString(String text) {
                return null;
            }
        });
        statusFilter.valueProperty().addListener((observable, oldValue, newValue) -> filter());
        categoryFilter.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(String code) {
                return code == null ? "全部类别" : EquipmentService.categoryLabel(code);
            }

            @Override
            public String fromString(String text) {
                return text;
            }
        });
        brandFilter.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(String value) {
                return value == null ? "全部品牌" : value;
            }

            @Override
            public String fromString(String text) {
                return text;
            }
        });
        modelFilter.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(String value) {
                return value == null ? "全部型号" : value;
            }

            @Override
            public String fromString(String text) {
                return text;
            }
        });
        categoryFilter.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (filtering) {
                return;
            }
            rebuildBrands(null);
            rebuildModels(null);
            rebuildSpecFilters(false);
            filter();
        });
        brandFilter.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (!filtering) {
                rebuildModels(null);
                filter();
            }
        });
        modelFilter.valueProperty().addListener((observable, oldValue, newValue) -> filter());
        keywordField.textProperty().addListener((observable, oldValue, newValue) -> filter());
    }

    private void configurePagination() {
        pageField.setTextFormatter(new TextFormatter<>(change ->
                change.getControlNewText().matches("\\d{0,4}") ? change : null));
        pageField.focusedProperty().addListener((observable, oldValue, focused) -> {
            if (!focused) {
                normalizePageField();
            }
        });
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
        showMessage("正在读取数据库…", "#555");

        Long preferredId = selectId != null ? selectId : selectedEquipmentId();

        Task<CatalogData> task = new Task<>() {
            @Override
            protected CatalogData call() throws Exception {
                // 一次读全量，类别/品牌/型号/关键词都在内存中筛选，交互与预约页一致。
                List<Equipment> items = service.loadEquipment(null, null);
                try {
                    return new CatalogData(items, service.specDefinitions(), service.loadAllSpecs(), null);
                } catch (SQLException exception) {
                    // 007 未执行时仍允许使用基础器材管理，只关闭参数筛选。
                    return new CatalogData(items, List.of(), Map.of(), "参数表未升级，参数筛选暂不可用。");
                }
            }
        };
        task.setOnSucceeded(event -> {
            CatalogData data = task.getValue();
            loading = false;
            updateActionState();
            allItems = List.copyOf(data.equipment());
            specDefinitions = List.copyOf(data.definitions());
            specValues = Map.copyOf(data.specValues());
            rebuildFilterOptions(categoryFilter.getValue(), brandFilter.getValue(), modelFilter.getValue());
            applyFilters(false);
            selectEquipment(preferredId);
            if (successMessage != null) {
                showMessage(successMessage, "#166534");
            } else if (data.specWarning() != null) {
                showMessage(data.specWarning(), "#a15c00");
            } else {
                showMessage("", "#555");
            }
        });
        task.setOnFailed(event -> {
            filteredItems = List.of();
            currentPage = 1;
            renderPage();
            equipmentTable.setPlaceholder(new Label("读取失败，请检查数据库配置后点击“刷新”重试。"));
            summaryLabel.setText("未加载");
            String failure = "读取器材列表失败：" + friendlyError(task.getException())
                    + "\n请确认已执行 database/001_schema.sql 与 002_demo_data.sql，"
                    + "并按 config/db.example.properties 填写 config/db.properties。";
            if (successMessage != null && !successMessage.isBlank()) {
                String headline = successMessage.lines().findFirst().orElse(successMessage).strip();
                showMessage(headline + " 但列表刷新失败，请点“刷新”重试。\n"
                        + successMessage + "\n" + failure, "#b91c1c");
            } else {
                showMessage(failure, "#b91c1c");
            }
            loading = false;
            updateActionState();
        });

        Thread worker = new Thread(task, "equipment-load");
        worker.setDaemon(true);
        worker.start();
    }

    private void rebuildFilterOptions(String preferredCategory, String preferredBrand, String preferredModel) {
        filtering = true;
        categoryFilter.getItems().setAll(EquipmentFilter.categories(allItems));
        categoryFilter.getItems().addFirst(null);
        categoryFilter.setValue(categoryFilter.getItems().contains(preferredCategory) ? preferredCategory : null);
        brandFilter.getItems().setAll(EquipmentFilter.brands(allItems, categoryFilter.getValue()));
        brandFilter.getItems().addFirst(null);
        brandFilter.setValue(brandFilter.getItems().contains(preferredBrand) ? preferredBrand : null);
        modelFilter.getItems().setAll(
                EquipmentFilter.models(allItems, categoryFilter.getValue(), brandFilter.getValue()));
        modelFilter.getItems().addFirst(null);
        modelFilter.setValue(modelFilter.getItems().contains(preferredModel) ? preferredModel : null);
        filtering = false;
        rebuildSpecFilters(true);
    }

    private void rebuildBrands(String preferred) {
        filtering = true;
        brandFilter.getItems().setAll(EquipmentFilter.brands(allItems, categoryFilter.getValue()));
        brandFilter.getItems().addFirst(null);
        brandFilter.setValue(brandFilter.getItems().contains(preferred) ? preferred : null);
        filtering = false;
    }

    private void rebuildModels(String preferred) {
        filtering = true;
        modelFilter.getItems().setAll(
                EquipmentFilter.models(allItems, categoryFilter.getValue(), brandFilter.getValue()));
        modelFilter.getItems().addFirst(null);
        modelFilter.setValue(modelFilter.getItems().contains(preferred) ? preferred : null);
        filtering = false;
    }

    /**
     * 按当前类别生成参数下拉。没有选择类别时不显示参数行，避免把镜头焦段套到三脚架上；
     * 同一类别的参数项始终按 007 的 sort_order 排列。
     */
    private void rebuildSpecFilters(boolean preserveSelection) {
        Map<String, String> previous = new LinkedHashMap<>();
        if (preserveSelection) {
            specControls.forEach((key, control) -> {
                if (control.getValue() != null) {
                    previous.put(key, control.getValue());
                }
            });
        }
        rebuildingSpecFilters = true;
        specControls.clear();
        specFilterPane.getChildren().clear();
        String category = categoryFilter.getValue();
        if (category != null) {
            specDefinitions.stream()
                    .filter(definition -> Objects.equals(category, definition.category()))
                    .sorted(Comparator.comparingInt(SpecDefinition::sortOrder)
                            .thenComparing(SpecDefinition::key))
                    .forEach(definition -> addSpecControl(definition, previous.get(definition.key())));
        }
        rebuildingSpecFilters = false;
        boolean visible = !specControls.isEmpty();
        specFilterRow.setVisible(visible);
        specFilterRow.setManaged(visible);
    }

    private void addSpecControl(SpecDefinition definition, String preferred) {
        List<String> values = EquipmentFilter.specValues(allItems, definition.category(),
                definition.key(), specValues);
        if (values.isEmpty()) {
            return;
        }
        ComboBox<String> control = new ComboBox<>(FXCollections.observableArrayList(values));
        control.getItems().addFirst(null);
        control.setPrefWidth(150);
        control.setMaxWidth(160);
        control.setPromptText("全部" + definition.label());
        control.setTooltip(new Tooltip(definition.labelWithUnit()));
        control.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(String value) {
                return value == null ? "全部" + definition.label()
                        : definition.label() + "：" + value;
            }

            @Override
            public String fromString(String text) {
                return text;
            }
        });
        if (preferred != null && values.contains(preferred)) {
            control.setValue(preferred);
        }
        control.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (!rebuildingSpecFilters) {
                filter();
            }
        });
        specFilterPane.getChildren().add(control);
        specControls.put(definition.key(), control);
    }

    private void filter() {
        applyFilters(true);
    }

    private void applyFilters(boolean resetPage) {
        if (loading || filtering) {
            return;
        }
        filteredItems = List.copyOf(EquipmentFilter.apply(allItems, keywordField.getText(), statusFilter.getValue(),
                categoryFilter.getValue(), brandFilter.getValue(), modelFilter.getValue(),
                specValues, selectedSpecFilters()));
        if (resetPage) {
            currentPage = 1;
        }
        renderPage();
        equipmentTable.setPlaceholder(new Label(
                allItems.isEmpty() ? "数据库中没有器材，请先新增或导入。" : "没有符合条件的器材，可以清空筛选条件后重试。"));
        summaryLabel.setText(EquipmentSummary.of(filteredItems).description());
    }

    private Map<String, String> selectedSpecFilters() {
        Map<String, String> selected = new LinkedHashMap<>();
        specControls.forEach((key, control) -> {
            if (control.getValue() != null) {
                selected.put(key, control.getValue());
            }
        });
        return selected;
    }

    private void renderPage() {
        totalPages = EquipmentPager.pageCount(filteredItems.size(), pageSize);
        currentPage = EquipmentPager.clampPage(currentPage, totalPages);
        equipmentTable.setItems(FXCollections.observableArrayList(
                EquipmentPager.slice(filteredItems, currentPage, pageSize)));
        if (totalPages == 0) {
            pageField.setText("");
            pageTotalLabel.setText("共 0 页");
        } else {
            pageField.setText(String.valueOf(currentPage));
            pageTotalLabel.setText("共 " + totalPages + " 页");
        }
        updatePageControls();
    }

    /** 根据表格当前可用高度调整每页行数，让放大后的窗口显示更多器材。 */
    private void updatePageSizeForHeight(double tableHeight) {
        if (tableHeight <= 0) {
            return;
        }
        int visibleRows = EquipmentPager.visibleRowCount(
                tableHeight, TABLE_HEADER_HEIGHT, TABLE_ROW_HEIGHT, TABLE_FRAME_HEIGHT);
        if (visibleRows == pageSize) {
            return;
        }
        int firstVisibleIndex = Math.max(0, (currentPage - 1) * pageSize);
        pageSize = visibleRows;
        currentPage = firstVisibleIndex / pageSize + 1;
        renderPage();
    }

    @FXML
    private void previousPage() {
        if (loading || currentPage <= 1) {
            return;
        }
        currentPage--;
        renderPage();
    }

    @FXML
    private void nextPage() {
        if (loading || totalPages == 0 || currentPage >= totalPages) {
            return;
        }
        currentPage++;
        renderPage();
    }

    @FXML
    private void goToPage() {
        if (loading || totalPages == 0) {
            normalizePageField();
            return;
        }
        int requested = parsePage(pageField.getText());
        if (requested < 0) {
            normalizePageField();
            return;
        }
        currentPage = Math.max(1, Math.min(requested, totalPages));
        renderPage();
    }

    private void normalizePageField() {
        if (totalPages == 0) {
            pageField.setText("");
        } else {
            pageField.setText(String.valueOf(currentPage));
        }
    }

    private static int parsePage(String text) {
        try {
            return Integer.parseInt(text == null ? "" : text.trim());
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private void updatePageControls() {
        boolean noData = totalPages == 0;
        prevPageButton.setDisable(loading || noData || currentPage <= 1);
        nextPageButton.setDisable(loading || noData || currentPage >= totalPages);
        pageField.setDisable(loading || noData);
    }

    private void selectEquipment(Long id) {
        if (id == null) {
            return;
        }
        int index = -1;
        for (int position = 0; position < filteredItems.size(); position++) {
            if (filteredItems.get(position).id() == id) {
                index = position;
                break;
            }
        }
        if (index < 0) {
            return;
        }
        int targetPage = EquipmentPager.pageOfIndex(index, pageSize);
        if (targetPage != currentPage) {
            currentPage = targetPage;
            renderPage();
        }
        Equipment item = filteredItems.get(index);
        equipmentTable.getSelectionModel().select(item);
        equipmentTable.scrollTo(item);
    }

    @FXML
    private void resetFilters() {
        keywordField.clear();
        filtering = true;
        statusFilter.setValue(null);
        categoryFilter.setValue(null);
        brandFilter.setValue(null);
        modelFilter.setValue(null);
        filtering = false;
        rebuildFilterOptions(null, null, null);
        filter();
    }

    @FXML
    private void createEquipment() {
        EquipmentEditorDialog.showForCreate(ownerWindow(), service).ifPresent(data -> {
            runMutation("已新增 " + data.assetCode() + "（" + data.name() + "）。", () -> {
                long id = service.createWithSpecs(
                        data.assetCode(), data.name(), data.category(), data.modelCode(),
                        data.status(), data.notes(), data.specs(), data.brand());
                EquipmentDraftStore.remove(EquipmentDraftStore.NEW_KEY);
                return id;
            }, true);
        });
    }

    @FXML
    private void editEquipment() {
        Equipment selected = selectedEquipment();
        if (selected == null) {
            return;
        }
        EquipmentEditorDialog.showForEdit(ownerWindow(), selected, service).ifPresent(data -> {
            runMutation("已保存 " + data.assetCode() + "（" + data.name() + "）的修改。", () -> {
                service.updateWithSpecsAndFault(selected.id(), data.assetCode(), data.name(), data.category(),
                        data.modelCode(), data.status(), data.notes(), data.specs(),
                        data.faultReason(), data.brand());
                EquipmentDraftStore.remove(selected.id());
                return selected.id();
            }, true);
        });
    }

    @FXML
    private void showDetails() {
        if (loading) {
            return;
        }
        Equipment selected = selectedEquipment();
        if (selected == null) {
            return;
        }
        switch (EquipmentDetailDialog.show(ownerWindow(), selected, service)) {
            case EDIT -> editEquipment();
            case DELETE -> deleteEquipment();
            case NONE -> {
            }
        }
    }

    @FXML
    private void exportCsv() {
        if (loading) {
            return;
        }
        File file = chooseCsvFile(true, "导出器材 CSV",
                "equipment-" + LocalDate.now() + ".csv");
        if (file == null) {
            return;
        }
        List<Equipment> items = List.copyOf(filteredItems);
        runCsvTask("正在导出 " + items.size() + " 件器材…", () -> {
            service.exportCsv(file.toPath(), items);
            return "已导出 " + items.size() + " 件器材到 " + file.getName() + "。";
        }, false);
    }

    @FXML
    private void importCsv() {
        if (loading) {
            return;
        }
        File file = chooseCsvFile(false, "导入器材 CSV", null);
        if (file == null) {
            return;
        }
        lastImportSkipped = List.of();
        pendingImportSkipped = List.of();
        updateSkippedButton();
        runCsvTask("正在导入 " + file.getName() + "…", () -> {
            EquipmentService.ImportResult result = service.importCsv(file.toPath());
            pendingImportSkipped = result.skipped();
            if (result.skipped().isEmpty()) {
                return result.summary();
            }
            return result.summary() + "\n点击“查看跳过明细”查看全部 " + result.skipped().size() + " 行。";
        }, true);
    }

    /** 导入跳过的行全部保存在内存中，需要时通过可滚动的明细窗口逐条查看。 */
    @FXML
    private void showImportSkipped() {
        if (lastImportSkipped.isEmpty()) {
            return;
        }
        Dialog<Void> dialog = new Dialog<>();
        Window owner = ownerWindow();
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.setTitle("导入跳过明细");
        dialog.setHeaderText("共 " + lastImportSkipped.size() + " 行被跳过");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().getStylesheets().addAll(
                EquipmentController.class.getResource("/styles/app.css").toExternalForm(),
                EquipmentController.class.getResource("/styles/equipment-ux.css").toExternalForm());
        dialog.getDialogPane().getStyleClass().add("equipment-ux-dialog");
        VBox list = new VBox(10);
        for (int index = 0; index < lastImportSkipped.size(); index++) {
            Label item = new Label((index + 1) + ". " + lastImportSkipped.get(index));
            item.setWrapText(true);
            item.setMaxWidth(Double.MAX_VALUE);
            item.setStyle("-fx-text-fill: #172b3f;");
            list.getChildren().add(item);
        }
        list.setPadding(new Insets(4, 8, 4, 4));
        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportWidth(560);
        scroll.setPrefViewportHeight(300);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        dialog.getDialogPane().setContent(scroll);
        dialog.getDialogPane().setPrefWidth(640);
        dialog.showAndWait();
    }

    @FXML
    private void downloadTemplate() {
        if (loading) {
            return;
        }
        File file = chooseCsvFile(true, "下载 CSV 模板", "equipment-template.csv");
        if (file == null) {
            return;
        }
        runCsvTask("正在生成模板…", () -> {
            service.writeCsvTemplate(file.toPath());
            return "模板已保存到 " + file.getName() + "，按表头填写后再导入。";
        }, false);
    }

    private File chooseCsvFile(boolean save, String title, String initialName) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV 文件", "*.csv"));
        if (initialName != null) {
            chooser.setInitialFileName(initialName);
        }
        Window owner = ownerWindow();
        File file = save ? chooser.showSaveDialog(owner) : chooser.showOpenDialog(owner);
        if (file != null && save && !file.getName().toLowerCase().endsWith(".csv")) {
            file = new File(file.getParentFile(), file.getName() + ".csv");
        }
        return file;
    }

    /** CSV 读写也走后台线程，避免大文件或数据库操作卡住界面。 */
    private void runCsvTask(String busyText, Callable<String> action, boolean reloadAfter) {
        if (loading) {
            return;
        }
        loading = true;
        updateActionState();
        showMessage(busyText, "#555");

        Task<String> task = new Task<>() {
            @Override
            protected String call() throws Exception {
                return action.call();
            }
        };
        task.setOnSucceeded(event -> {
            loading = false;
            if (!pendingImportSkipped.isEmpty()) {
                lastImportSkipped = pendingImportSkipped;
            }
            pendingImportSkipped = List.of();
            updateActionState();
            updateSkippedButton();
            if (reloadAfter) {
                reload(task.getValue(), null);
            } else {
                showMessage(task.getValue(), "#166534");
            }
        });
        task.setOnFailed(event -> {
            loading = false;
            pendingImportSkipped = List.of();
            updateActionState();
            showMessage("CSV 操作失败：" + friendlyError(task.getException()), "#b91c1c");
        });

        Thread worker = new Thread(task, "equipment-csv");
        worker.setDaemon(true);
        worker.start();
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
            runMutation("已删除 " + selected.assetCode() + "（" + selected.name() + "）。", () -> {
                service.delete(selected.id());
                EquipmentDraftStore.remove(selected.id());
                return null;
            }, false);
        }
    }

    /**
     * 在后台线程执行写操作，成功后按操作前的筛选条件刷新列表。
     * 失败时保留当前表格内容，只把错误显示在底部，避免用户刚填的数据白填。
     */
    private void runMutation(String successMessage, Callable<Long> action, boolean keepDraft) {
        if (loading) {
            return;
        }
        loading = true;
        updateActionState();
        showMessage("正在保存…", "#555");

        Task<Long> task = new Task<>() {
            @Override
            protected Long call() throws Exception {
                return action.call();
            }
        };
        task.setOnSucceeded(event -> {
            loading = false;
            updateActionState();
            reload(successMessage, task.getValue());
        });
        task.setOnFailed(event -> {
            loading = false;
            updateActionState();
            String message = "操作失败：" + friendlyError(task.getException());
            if (keepDraft) {
                message += "\n已保留草稿，重新打开新增或编辑窗口可恢复。";
            }
            showMessage(message, "#b91c1c");
        });

        Thread worker = new Thread(task, "equipment-mutation");
        worker.setDaemon(true);
        worker.start();
    }

    @FXML
    private void dismissMessage() {
        messageLabel.setText("");
        messageLabel.setTooltip(null);
    }

    /**
     * 列表标题行空间有限：只显示第一行摘要，完整内容放进悬停提示；
     * 导入结果里的逐行跳过原因仍然可以查看。
     */
    private void showMessage(String text, String color) {
        String full = text == null ? "" : text;
        String summary = full.lines().findFirst().orElse("");
        messageLabel.setText(summary);
        messageLabel.setTooltip(full.isBlank() ? null : new Tooltip(full));
        messageLabel.setStyle("-fx-text-fill: " + color + ";");
    }

    private void updateActionState() {
        addButton.setDisable(loading);
        refreshButton.setDisable(loading);
        importButton.setDisable(loading);
        exportButton.setDisable(loading);
        templateButton.setDisable(loading);
        updateSkippedButton();
        updatePageControls();
    }

    private void updateSkippedButton() {
        if (importSkippedButton == null) {
            return;
        }
        boolean visible = !lastImportSkipped.isEmpty();
        importSkippedButton.setVisible(visible);
        importSkippedButton.setManaged(visible);
        importSkippedButton.setDisable(loading);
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

    private record CatalogData(List<Equipment> equipment, List<SpecDefinition> definitions,
                               Map<Long, Map<String, String>> specValues, String specWarning) {
    }

}
