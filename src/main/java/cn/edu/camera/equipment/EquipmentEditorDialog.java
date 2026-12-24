package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * 1 号模块的新增/编辑器材对话框。基础字段之外，按类别动态显示 007 定义的参数输入框；
 * 参数读取在后台线程完成，加载期间禁用表单，失败可以重试。
 * 本轮输入按类别缓存在对话框中，关闭时按器材 ID 存入内存草稿，服务保存成功后再清理。
 */
final class EquipmentEditorDialog {

    private EquipmentEditorDialog() {
    }

    /** 弹出新增对话框；用户取消时返回 Optional.empty()。 */
    static Optional<EquipmentFormData> showForCreate(Window owner, EquipmentService service) {
        return show(owner, null, service);
    }

    /** 弹出编辑对话框，并用当前行、已有参数或上次草稿预填表单。 */
    static Optional<EquipmentFormData> showForEdit(Window owner, Equipment equipment, EquipmentService service) {
        return show(owner, equipment, service);
    }

    private static Optional<EquipmentFormData> show(Window owner, Equipment equipment, EquipmentService service) {
        final boolean editing = equipment != null;
        final long entityKey = editing ? equipment.id() : EquipmentDraftStore.NEW_KEY;
        final Optional<EquipmentDraftStore.Draft> saved = EquipmentDraftStore.get(entityKey);
        final EquipmentFormData savedData = saved.map(EquipmentDraftStore.Draft::data).orElse(null);
        final EquipmentStatus originalStatus = editing ? equipment.status() : null;
        final boolean originalMaintenance = originalStatus == EquipmentStatus.MAINTENANCE;

        Dialog<EquipmentFormData> dialog = new Dialog<>();
        dialog.setTitle(editing ? "编辑器材" : "新增器材");
        dialog.setHeaderText(editing
                ? "修改 " + equipment.assetCode() + " 的信息。保存后列表会自动刷新。"
                : "填写器材信息。带 * 的字段为必填项，参数按类别显示。");
        if (owner != null) {
            dialog.initOwner(owner);
        }
        ButtonType saveType = new ButtonType(editing ? "保存修改" : "新增", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(saveType, ButtonType.CANCEL);
        dialog.getDialogPane().getStylesheets().addAll(
                EquipmentEditorDialog.class.getResource("/styles/app.css").toExternalForm(),
                EquipmentEditorDialog.class.getResource("/styles/equipment-ux.css").toExternalForm());
        dialog.getDialogPane().getStyleClass().add("equipment-ux-dialog");
        Button saveButton = (Button) dialog.getDialogPane().lookupButton(saveType);
        saveButton.setDisable(true);

        final List<EquipmentStatus> editableStatuses = new ArrayList<>();
        if (originalMaintenance) {
            editableStatuses.add(EquipmentStatus.MAINTENANCE);
        }
        editableStatuses.add(EquipmentStatus.AVAILABLE);
        if (editing && originalStatus == EquipmentStatus.AVAILABLE) {
            editableStatuses.add(EquipmentStatus.MAINTENANCE);
        }
        editableStatuses.add(EquipmentStatus.RETIRED);
        EquipmentStatus initialStatus = savedData != null && editableStatuses.contains(savedData.status())
                ? savedData.status()
                : editing && editableStatuses.contains(originalStatus) ? originalStatus : EquipmentStatus.AVAILABLE;

        final LinkedHashSet<String> categoryCodeSet = new LinkedHashSet<>();
        addCategoryCode(categoryCodeSet, EquipmentService.categoryCodes().toArray(String[]::new));
        if (editing) {
            addCategoryCode(categoryCodeSet, equipment.category());
        }
        if (savedData != null) {
            addCategoryCode(categoryCodeSet, savedData.category());
        }
        final List<CategoryOption> categories = new ArrayList<>();
        for (String code : categoryCodeSet) {
            categories.add(new CategoryOption(code, EquipmentService.categoryLabel(code)));
        }
        final String initialCategory = savedData != null && categoryCodeSet.contains(savedData.category())
                ? savedData.category()
                : editing && categoryCodeSet.contains(equipment.category()) ? equipment.category()
                : categories.isEmpty() ? "" : categories.get(0).code();

        TextField assetCodeField = new TextField(savedData != null ? nullToEmpty(savedData.assetCode())
                : editing ? nullToEmpty(equipment.assetCode()) : "");
        assetCodeField.setId("assetCodeField");
        assetCodeField.setPromptText("例如 CAM-03");
        TextField nameField = new TextField(savedData != null ? nullToEmpty(savedData.name())
                : editing ? nullToEmpty(equipment.name()) : "");
        nameField.setId("nameField");
        nameField.setPromptText("器材名称");
        TextField brandField = new TextField(savedData != null ? nullToEmpty(savedData.brand())
                : editing ? nullToEmpty(equipment.brand()) : "");
        brandField.setId("brandField");
        brandField.setPromptText("例如 Sony，留空显示未登记");
        TextField modelCodeField = new TextField(savedData != null ? nullToEmpty(savedData.modelCode())
                : editing ? nullToEmpty(equipment.modelCode()) : "");
        modelCodeField.setId("modelCodeField");
        modelCodeField.setPromptText("设备型号");

        ComboBox<CategoryOption> categoryBox = new ComboBox<>();
        categoryBox.setId("categoryBox");
        categoryBox.getItems().setAll(categories);
        categoryBox.setMaxWidth(Double.MAX_VALUE);
        categories.stream().filter(option -> option.code().equals(initialCategory)).findFirst()
                .ifPresent(categoryBox.getSelectionModel()::select);

        ComboBox<StatusOption> statusBox = new ComboBox<>();
        statusBox.setId("statusBox");
        statusBox.getItems().setAll(editableStatuses.stream().map(StatusOption::new).toList());
        statusBox.setMaxWidth(Double.MAX_VALUE);
        statusBox.getItems().stream().filter(option -> option.status() == initialStatus).findFirst()
                .ifPresent(statusBox.getSelectionModel()::select);

        TextArea notesArea = new TextArea(savedData != null ? nullToEmpty(savedData.notes())
                : editing ? nullToEmpty(equipment.notes()) : "");
        notesArea.setId("notesArea");
        notesArea.setPromptText("选填，最多 1000 个字符");
        notesArea.setPrefRowCount(3);
        notesArea.setWrapText(true);

        TextArea faultReasonArea = new TextArea(savedData != null ? nullToEmpty(savedData.faultReason()) : "");
        faultReasonArea.setId("faultReasonArea");
        faultReasonArea.setPromptText("请填写具体的故障现象，最多 1000 个字符");
        faultReasonArea.setPrefRowCount(2);
        faultReasonArea.setWrapText(true);
        Label faultHint = new Label("选“维修中”必须填写故障原因；保存时会登记故障，并按规则处理受影响的预约。");
        faultHint.setWrapText(true);
        faultHint.setMaxWidth(400);
        faultHint.setStyle("-fx-text-fill: #60758a; -fx-font-size: 12px;");
        VBox faultReasonBox = new VBox(4, new Label("故障原因 *"), faultReasonArea, faultHint);

        GridPane specPanel = new GridPane();
        specPanel.setHgap(12);
        specPanel.setVgap(8);
        ColumnConstraints specLabelColumn = new ColumnConstraints();
        specLabelColumn.setMinWidth(122);
        specLabelColumn.setPrefWidth(122);
        ColumnConstraints specFieldColumn = new ColumnConstraints();
        specFieldColumn.setHgrow(Priority.ALWAYS);
        specPanel.getColumnConstraints().addAll(specLabelColumn, specFieldColumn);
        Map<String, TextField> specFields = new LinkedHashMap<>();
        VBox specHolder = new VBox(8, specPanel);

        Map<String, Map<String, String>> categorySpecs = new LinkedHashMap<>();
        if (saved.isPresent()) {
            saved.get().specsByCategory().forEach((code, values) ->
                    categorySpecs.put(code, new LinkedHashMap<>(values)));
        }
        final SpecLoad[] loaded = new SpecLoad[1];
        final boolean[] loadedOk = {false};
        final EquipmentDraftStore.Draft[] baseline = new EquipmentDraftStore.Draft[1];
        final boolean[] discarding = {false};
        final AtomicReference<Task<SpecLoad>> activeTask = new AtomicReference<>();

        rebuildSpecs(specPanel, specFields, categoryBox.getValue(), null, categorySpecs);

        Label errorLabel = new Label();
        errorLabel.setStyle("-fx-text-fill: #b91c1c;");
        errorLabel.setWrapText(true);
        errorLabel.setMaxWidth(440);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(10);
        grid.setPadding(new Insets(4, 4, 4, 4));
        ColumnConstraints labelColumn = new ColumnConstraints();
        labelColumn.setMinWidth(92);
        labelColumn.setPrefWidth(92);
        ColumnConstraints fieldColumn = new ColumnConstraints();
        fieldColumn.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(labelColumn, fieldColumn);
        int row = 0;
        grid.addRow(row++, new Label("器材编号 *"), assetCodeField);
        grid.addRow(row++, new Label("名称 *"), nameField);
        grid.addRow(row++, new Label("类别 *"), categoryBox);
        grid.addRow(row++, new Label("型号 *"), modelCodeField);
        grid.addRow(row++, new Label("状态 *"), statusBox);
        grid.add(faultReasonBox, 0, row++, 2, 1);
        grid.add(new Label("品牌"), 0, row);
        grid.add(brandField, 1, row++);
        Label notesLabel = new Label("备注");
        grid.add(notesLabel, 0, row);
        grid.add(notesArea, 1, row++);
        GridPane.setValignment(notesLabel, VPos.TOP);
        GridPane.setMargin(notesLabel, new Insets(7, 0, 0, 0));
        grid.add(new Separator(), 0, row++, 2, 1);
        Label specsTitle = new Label("技术参数");
        specsTitle.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: #1b3b54;");
        grid.add(specsTitle, 0, row++, 2, 1);
        grid.add(specHolder, 0, row++, 2, 1);
        grid.add(errorLabel, 0, row, 2, 1);
        GridPane.setMargin(errorLabel, new Insets(4, 0, 0, 0));

        ScrollPane scroll = new ScrollPane(grid);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportHeight(500);
        scroll.setPrefViewportWidth(500);

        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(18, 18);
        spinner.setMinSize(18, 18);
        spinner.setMaxSize(18, 18);
        Label loadingLabel = new Label(editing ? "正在读取器材参数…" : "正在读取参数定义…");
        loadingLabel.setId("editorLoadingLabel");
        loadingLabel.setStyle("-fx-text-fill: #47657c;");
        HBox loadingBox = new HBox(8, spinner, loadingLabel);
        loadingBox.setAlignment(Pos.CENTER_LEFT);

        Label loadErrorLabel = new Label();
        loadErrorLabel.setId("editorLoadErrorLabel");
        loadErrorLabel.setStyle("-fx-text-fill: #b91c1c;");
        loadErrorLabel.setWrapText(true);
        loadErrorLabel.setMaxWidth(500);
        Button retryButton = new Button("重试加载");
        retryButton.setId("editorRetryButton");
        VBox loadFailureBox = new VBox(6, loadErrorLabel, retryButton);
        loadFailureBox.setVisible(false);
        loadFailureBox.setManaged(false);

        VBox root = new VBox(10);
        Button discardDraftButton = new Button("放弃草稿并关闭");
        discardDraftButton.setId("discardEquipmentDraftButton");
        if (saved.isPresent()) {
            Label draftNoticeLabel = new Label("已恢复上次未保存的草稿（仅在本次运行期间保留）。");
            draftNoticeLabel.setWrapText(true);
            draftNoticeLabel.setMaxWidth(Double.MAX_VALUE);
            draftNoticeLabel.setStyle("-fx-text-fill: #47657c;");
            HBox.setHgrow(draftNoticeLabel, Priority.ALWAYS);
            HBox draftNotice = new HBox(8, draftNoticeLabel, discardDraftButton);
            draftNotice.setAlignment(Pos.CENTER_LEFT);
            root.getChildren().add(draftNotice);
        }
        root.getChildren().addAll(loadingBox, loadFailureBox, scroll);
        dialog.getDialogPane().setContent(root);
        dialog.getDialogPane().setPrefWidth(560);

        final Predicate<EquipmentStatus> needsFaultReason = status ->
                editing && originalStatus != EquipmentStatus.MAINTENANCE && status == EquipmentStatus.MAINTENANCE;
        Runnable syncFaultReason = () -> {
            EquipmentStatus status = statusBox.getValue() == null ? null : statusBox.getValue().status();
            boolean visible = needsFaultReason.test(status);
            faultReasonBox.setVisible(visible);
            faultReasonBox.setManaged(visible);
        };
        statusBox.valueProperty().addListener((observable, oldValue, newValue) -> syncFaultReason.run());
        syncFaultReason.run();

        categoryBox.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (loadedOk[0] && oldValue != null) {
                captureSpecs(oldValue, specFields, categorySpecs);
            }
            rebuildSpecs(specPanel, specFields, newValue, loaded[0], categorySpecs);
        });

        Supplier<EquipmentFormData> readForm = () -> new EquipmentFormData(
                assetCodeField.getText(),
                nameField.getText(),
                categoryBox.getValue() == null ? "" : categoryBox.getValue().code(),
                modelCodeField.getText(),
                statusBox.getValue() == null ? null : statusBox.getValue().status(),
                notesArea.getText(), brandField.getText(),
                loadedOk[0] ? collectSpecs(specFields) : null,
                faultReasonArea.getText());

        Supplier<EquipmentDraftStore.Draft> snapshot = () -> {
            if (!loadedOk[0]) {
                return null;
            }
            captureSpecs(categoryBox.getValue(), specFields, categorySpecs);
            Map<String, Map<String, String>> copiedSpecs = new LinkedHashMap<>();
            categorySpecs.forEach((code, values) -> copiedSpecs.put(code, new LinkedHashMap<>(values)));
            return new EquipmentDraftStore.Draft(readForm.get(), copiedSpecs);
        };

        java.util.function.Consumer<String> showLoadFailure = message -> {
            loadedOk[0] = false;
            loadingBox.setVisible(false);
            loadingBox.setManaged(false);
            loadErrorLabel.setText("读取参数失败：" + message + "\n请检查数据库连接后点击“重试加载”，或关闭对话框。");
            loadFailureBox.setVisible(true);
            loadFailureBox.setManaged(true);
            grid.setDisable(true);
            saveButton.setDisable(true);
            retryButton.setDisable(false);
        };

        Runnable startLoad = () -> {
            loadedOk[0] = false;
            loadingBox.setVisible(true);
            loadingBox.setManaged(true);
            loadFailureBox.setVisible(false);
            loadFailureBox.setManaged(false);
            loadErrorLabel.setText("");
            grid.setDisable(true);
            saveButton.setDisable(true);
            retryButton.setDisable(true);
            errorLabel.setText("");

            Task<SpecLoad> task = new Task<>() {
                @Override
                protected SpecLoad call() {
                    return loadSpecs(service, equipment);
                }
            };
            activeTask.set(task);
            task.setOnSucceeded(event -> {
                if (activeTask.get() != task || !dialog.isShowing()) {
                    return;
                }
                SpecLoad load = task.getValue();
                if (load == null || load.error() != null) {
                    showLoadFailure.accept(load == null ? "未知错误" : load.error());
                    return;
                }
                loaded[0] = load;
                if (saved.isEmpty() && editing) {
                    categorySpecs.put(equipment.category(), new LinkedHashMap<>(load.values()));
                }
                loadedOk[0] = true;
                loadingBox.setVisible(false);
                loadingBox.setManaged(false);
                loadFailureBox.setVisible(false);
                loadFailureBox.setManaged(false);
                grid.setDisable(false);
                saveButton.setDisable(false);
                retryButton.setDisable(false);
                rebuildSpecs(specPanel, specFields, categoryBox.getValue(), load, categorySpecs);
                baseline[0] = snapshot.get();
                assetCodeField.requestFocus();
            });
            task.setOnFailed(event -> {
                if (activeTask.get() != task || !dialog.isShowing()) {
                    return;
                }
                Throwable exception = task.getException();
                showLoadFailure.accept(exception == null
                        ? "未知错误" : EquipmentDetailView.describeSpecError(exception));
            });
            Thread thread = new Thread(task, "equipment-editor-spec-loader");
            thread.setDaemon(true);
            thread.start();
        };
        retryButton.setOnAction(event -> startLoad.run());

        dialog.setResultConverter(button -> {
            if (button != saveType || !loadedOk[0]) {
                return null;
            }
            return readForm.get();
        });

        saveButton.addEventFilter(ActionEvent.ACTION, event -> {
            if (!loadedOk[0]) {
                errorLabel.setText("参数仍在加载中，请稍候。");
                event.consume();
                return;
            }
            EquipmentStatus targetStatus = statusBox.getValue() == null ? null : statusBox.getValue().status();
            String error = validate(
                    assetCodeField.getText(), nameField.getText(),
                    categoryBox.getValue(), modelCodeField.getText(),
                    statusBox.getValue(), notesArea.getText(), brandField.getText(),
                    faultReasonArea.getText(), needsFaultReason.test(targetStatus),
                    editing, specFields, loaded[0].definitions());
            if (error != null) {
                errorLabel.setText(error);
                event.consume();
            }
        });

        discardDraftButton.setOnAction(event -> {
            discarding[0] = true;
            EquipmentDraftStore.remove(entityKey);
            dialog.close();
        });

        dialog.setOnHidden(event -> {
            Task<SpecLoad> task = activeTask.get();
            if (task != null) {
                task.cancel();
            }
            if (discarding[0] || !loadedOk[0]) {
                return;
            }
            EquipmentDraftStore.Draft current = snapshot.get();
            if (current == null) {
                return;
            }
            if (saved.isPresent() || baseline[0] == null || !current.equals(baseline[0])) {
                EquipmentDraftStore.put(entityKey, current);
            }
        });
        dialog.setOnShown(event -> {
            assetCodeField.requestFocus();
            startLoad.run();
        });
        return dialog.showAndWait();
    }

    private static void addCategoryCode(LinkedHashSet<String> codes, String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                codes.add(value);
            }
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static SpecLoad loadSpecs(EquipmentService service, Equipment equipment) {
        try {
            List<SpecDefinition> definitions = service.specDefinitions();
            Map<String, String> values = Map.of();
            if (equipment != null) {
                Map<String, String> loaded = new LinkedHashMap<>();
                for (EquipmentSpec spec : service.loadSpecs(equipment.id())) {
                    loaded.put(spec.key(), spec.value());
                }
                values = loaded;
            }
            return new SpecLoad(definitions, values, null);
        } catch (Exception exception) {
            return new SpecLoad(List.of(), Map.of(), EquipmentDetailView.describeSpecError(exception));
        }
    }

    /** 把当前类别输入框写回内存，切类别时用它恢复本轮输入。 */
    private static void captureSpecs(CategoryOption category, Map<String, TextField> fields,
                                     Map<String, Map<String, String>> specsByCategory) {
        if (category == null) {
            return;
        }
        Map<String, String> values = new LinkedHashMap<>();
        fields.forEach((key, field) -> values.put(key, nullToEmpty(field.getText())));
        specsByCategory.put(category.code(), values);
    }

    private static void rebuildSpecs(GridPane panel, Map<String, TextField> fields,
                                     CategoryOption category, SpecLoad load,
                                     Map<String, Map<String, String>> specsByCategory) {
        panel.getChildren().clear();
        fields.clear();
        if (load == null) {
            Label loading = new Label("正在读取技术参数…");
            loading.setStyle("-fx-text-fill: #60758a;");
            panel.add(loading, 0, 0, 2, 1);
            return;
        }
        if (load.error() != null) {
            Label message = new Label("参数定义读取失败：" + load.error());
            message.setStyle("-fx-text-fill: #b91c1c;");
            message.setWrapText(true);
            panel.add(message, 0, 0, 2, 1);
            return;
        }
        String code = category == null ? "" : category.code();
        List<SpecDefinition> applicable = load.definitions().stream()
                .filter(definition -> definition.category().equalsIgnoreCase(code))
                .toList();
        if (applicable.isEmpty()) {
            Label message = new Label("该类别暂无参数定义，可先保存基础信息。");
            message.setStyle("-fx-text-fill: #60758a;");
            panel.add(message, 0, 0, 2, 1);
            return;
        }
        Map<String, String> values = specsByCategory.getOrDefault(code, Map.of());
        int row = 0;
        for (SpecDefinition definition : applicable) {
            TextField field = new TextField(values.getOrDefault(definition.key(), ""));
            field.setPromptText(definition.unit() == null || definition.unit().isBlank()
                    ? "选填" : "选填，单位 " + definition.unit());
            fields.put(definition.key(), field);
            panel.addRow(row++, new Label(definition.labelWithUnit()), field);
            GridPane.setHgrow(field, Priority.ALWAYS);
        }
    }

    private static Map<String, String> collectSpecs(Map<String, TextField> fields) {
        Map<String, String> specs = new LinkedHashMap<>();
        fields.forEach((key, field) -> specs.put(key, field.getText()));
        return specs;
    }

    /** 返回第一个错误提示；全部合法时返回 null。 */
    private static String validate(String assetCode, String name, CategoryOption category,
                                   String modelCode, StatusOption status, String notes, String brand,
                                   String faultReason, boolean faultReasonRequired, boolean editing,
                                   Map<String, TextField> specFields, List<SpecDefinition> definitions) {
        try {
            EquipmentService.requireText(assetCode, "器材编号", EquipmentService.MAX_ASSET_CODE_LENGTH);
            EquipmentService.requireText(name, "名称", EquipmentService.MAX_NAME_LENGTH);
            if (category == null || category.code().isBlank()) {
                return "请选择类别。";
            }
            EquipmentService.requireText(modelCode, "型号", EquipmentService.MAX_MODEL_CODE_LENGTH);
            if (status == null) {
                return "请选择状态。";
            }
            if (!editing && status.status() == EquipmentStatus.MAINTENANCE) {
                return "新增器材不能直接设为“维修中”。请先以“正常”状态新增，再编辑填写故障原因送修。";
            }
            EquipmentService.optionalText(brand, "品牌", 64);
            EquipmentService.optionalText(notes, "备注", EquipmentService.MAX_NOTES_LENGTH);
            if (faultReasonRequired) {
                String reason = EquipmentService.optionalText(
                        faultReason, "故障原因", EquipmentService.MAX_FAULT_REASON_LENGTH);
                if (reason.isBlank()) {
                    return "转为“维修中”必须填写具体的故障原因。";
                }
            }
            for (Map.Entry<String, TextField> entry : specFields.entrySet()) {
                SpecDefinition definition = definitions.stream()
                        .filter(item -> item.category().equalsIgnoreCase(category.code())
                                && item.key().equals(entry.getKey()))
                        .findFirst()
                        .orElse(null);
                if (definition != null) {
                    EquipmentService.optionalText(entry.getValue().getText(), definition.label(),
                            EquipmentService.MAX_SPEC_VALUE_LENGTH);
                }
            }
            return null;
        } catch (IllegalArgumentException exception) {
            return exception.getMessage();
        }
    }

    /** 对话框提交的表单数据，字段仍可能带首尾空白，由 Service 统一清洗。 */
    record EquipmentFormData(String assetCode, String name, String category,
                             String modelCode, EquipmentStatus status, String notes, String brand,
                             Map<String, String> specs, String faultReason) {
        EquipmentFormData {
            specs = specs == null ? null : Map.copyOf(specs);
            faultReason = faultReason == null ? "" : faultReason;
        }

        /** 兼容旧调用：没有故障原因时按空字符串处理。 */
        EquipmentFormData(String assetCode, String name, String category,
                          String modelCode, EquipmentStatus status, String notes, String brand,
                          Map<String, String> specs) {
            this(assetCode, name, category, modelCode, status, notes, brand, specs, "");
        }
    }

    private record SpecLoad(List<SpecDefinition> definitions, Map<String, String> values, String error) {
    }

    private record CategoryOption(String code, String label) {
        @Override
        public String toString() {
            return label + "（" + code + "）";
        }
    }

    private record StatusOption(EquipmentStatus status) {
        @Override
        public String toString() {
            return EquipmentService.statusLabel(status);
        }
    }
}
