package cn.edu.camera.booking;

import cn.edu.camera.booking.integration.StudentFeatureProvider;
import cn.edu.camera.booking.integration.StudentFeatures;
import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.equipment.DetailDialogLayout;
import cn.edu.camera.equipment.EquipmentService;
import cn.edu.camera.ui.UiMotion;
import java.time.LocalDateTime;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.stage.Modality;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;
import java.util.List;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/** Member 2: equipment discovery and single-item applications. */
public class BookingController extends StudentPageController {
    @FXML private ComboBox<String> category, brand, model;
    @FXML private TextField keyword;

    @FXML private TextArea purpose;
    @FXML private TableView<EquipmentOption> equipmentTable;
    @FXML private TableColumn<EquipmentOption, String> brandColumn, nameColumn, categoryColumn, modelColumn;
    @FXML private TableColumn<EquipmentOption, Void> actionColumn;
    @FXML private Label catalogCount, selectedName, timeSummary, purposeCount, purposeHint;
    @FXML private Button submitButton, checkButton;
    @FXML private VBox bookingForm;
    @FXML private Label formResult;
    private Stage popup;
    private final javafx.animation.Timeline noticeTimer = new javafx.animation.Timeline();
    @FXML private HBox maintenanceBanner;
    @FXML private Label maintenanceSummary, maintenanceBreakdown;
    private Runnable openAffectedBookings;
    private boolean checkingNotices;
    private StudentFeatureProvider.Feature calendar;
    @FXML private VBox calendarSlot, rankingSlot, kitSlot;
    private List<EquipmentOption> catalog = List.of();
    private boolean filtering;
    private final ReadOnlyObjectWrapper<EquipmentOption> selection = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<TimeWindow> window = new ReadOnlyObjectWrapper<>();
    private StudentFeatures features;

    @FXML private void initialize() {
        category.setConverter(new StringConverter<>() {
            @Override public String toString(String code) { return code == null ? "全部类别" : EquipmentService.categoryLabel(code); }
            @Override public String fromString(String text) { return text; }
        });
        model.setConverter(new StringConverter<>() {
            public String toString(String value) { return value == null ? "全部型号" : value; }
            public String fromString(String value) { return value; }
        });
        brand.setConverter(new StringConverter<>() {
            public String toString(String value) { return value == null ? "全部品牌" : value; }
            public String fromString(String value) { return value; }
        });
        for (var filter : List.of(category, brand, model)) {
            filter.setButtonCell(new ListCell<>() {
                @Override protected void updateItem(String value, boolean empty) {
                    super.updateItem(value, empty);
                    setText(filter.getConverter().toString(value));
                }
            });
        }
        brandColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().brandLabel()));
        nameColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().name()));
        categoryColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(EquipmentService.categoryLabel(c.getValue().category())));
        modelColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().model()));
        actionColumn.setSortable(false);
        actionColumn.setReorderable(false);
        actionColumn.setCellFactory(column -> new TableCell<>() {
            private final Button bookButton = new Button("预约");
            private final Button detailsButton = new Button("详情");
            private final HBox actions = new HBox(6, bookButton, detailsButton);
            {
                actions.setAlignment(javafx.geometry.Pos.CENTER);
                bookButton.getStyleClass().add("student-primary");
                bookButton.getStyleClass().add("row-action");
                detailsButton.getStyleClass().add("row-action");
                // 文字不能先于列宽被压缩成“...”；操作列至少有足够空间放下两个按钮。
                bookButton.setMinWidth(Region.USE_PREF_SIZE);
                detailsButton.setMinWidth(Region.USE_PREF_SIZE);
                bookButton.setOnAction(event -> selectRowThen(getIndex(), BookingController.this::openBooking));
                detailsButton.setOnAction(event -> selectRowThen(getIndex(), BookingController.this::showDetails));
            }
            @Override protected void updateItem(Void value, boolean empty) {
                super.updateItem(value, empty);
                boolean hasRow = !empty && getTableRow() != null && getTableRow().getItem() != null;
                setGraphic(hasRow ? actions : null);
            }
        });
        equipmentTable.setPlaceholder(new Label("暂无符合条件的器材"));
        equipmentTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        equipmentTable.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) openBooking();
        });
        equipmentTable.setRowFactory(table -> {
            var row = new TableRow<EquipmentOption>();
            var preview = new Tooltip();
            preview.setShowDelay(Duration.millis(360));
            preview.setWrapText(true);
            preview.setMaxWidth(390);
            row.itemProperty().addListener((observable, old, item) -> {
                if (item == null) { row.setTooltip(null); return; }
                preview.setText(item.name() + "\n" + EquipmentService.categoryLabel(item.category())
                        + " · " + item.brandLabel() + " · " + item.model()
                        + (item.notes() == null || item.notes().isBlank() ? "" : "\n" + item.notes()));
                row.setTooltip(preview);
            });
            row.setOnMouseClicked(event -> {
                if (event.getButton() != MouseButton.PRIMARY || row.isEmpty()) return;
                preview.hide();
                table.getSelectionModel().select(row.getIndex());
                if (event.getClickCount() == 2) {
                    showDetails();
                }
            });
            return row;
        });
        equipmentTable.getSelectionModel().selectedItemProperty().addListener((o, old, item) -> {
            selection.set(item);
            selectTime(null);
        });
        category.valueProperty().addListener((o, old, value) -> {
            if (filtering) return;
            rebuildBrands(null); rebuildModels(null);
            filter();
        });
        brand.valueProperty().addListener((o, old, value) -> { if (!filtering) { rebuildModels(null); filter(); } });
        model.valueProperty().addListener((o, old, value) -> { if (!filtering) filter(); });
        keyword.textProperty().addListener((o, old, value) -> filter());
        purpose.textProperty().addListener((o, old, value) -> {
            updatePurposeFeedback(value);
            updateActions();
        });
        updatePurposeFeedback(purpose.getText());
        updateActions();
        features = StudentFeatures.discover(text -> message(text, true));
        var context = context();
        features.mount(StudentFeatureProvider.Kind.RANKING, rankingSlot, context);
        features.mount(StudentFeatureProvider.Kind.KIT, kitSlot, context);
        refresh();
    }

    private StudentFeatureProvider.Context context() {
        return new StudentFeatureProvider.Context(user, selection.getReadOnlyProperty(), window.getReadOnlyProperty(),
                this::selectEquipment, this::selectTime, text -> {
                    if (!disposed) message(text + " 可进入“我的预约”查看。", false);
                });
    }

    public void watchMaintenance(Runnable openAffectedBookings) {
        this.openAffectedBookings = openAffectedBookings;
        noticeTimer.getKeyFrames().setAll(new javafx.animation.KeyFrame(Duration.seconds(15), e -> checkMaintenance()));
        noticeTimer.setCycleCount(javafx.animation.Animation.INDEFINITE);
        noticeTimer.play();
        checkMaintenance();
    }

    private void checkMaintenance() {
        if (disposed || openAffectedBookings == null || checkingNotices) return;
        checkingNotices = true;
        cn.edu.camera.common.BackgroundTasks.run("maintenance-impact", service::maintenanceImpact, impact -> {
            checkingNotices = false;
            if (!disposed) showMaintenanceImpact(impact);
        }, error -> {
            checkingNotices = false;
            if (!disposed && maintenanceBanner.isVisible()) {
                maintenanceBreakdown.setText("提醒暂未更新，可进入我的预约核对。");
            }
        });
    }

    private void showMaintenanceImpact(BookingService.MaintenanceImpact impact) {
        boolean show = impact.total() > 0;
        maintenanceBanner.setVisible(show);
        maintenanceBanner.setManaged(show);
        maintenanceSummary.setText("你有 " + impact.total() + " 条预约受器材故障影响");
        maintenanceBreakdown.setText("待审批 " + impact.pending() + " 条 · 待换机 " + impact.waiting() + " 条");
    }

    @FXML private void openMaintenanceBanner(javafx.scene.input.MouseEvent event) {
        if (event.getButton() == MouseButton.PRIMARY) showAffectedBookings();
    }

    @FXML private void showAffectedBookings() {
        if (disposed || openAffectedBookings == null) return;
        openAffectedBookings.run();
    }

    @FXML private void refresh() { refreshCatalog(""); }
    private void refreshCatalog(String successMessage) {
        var previous = selection.get();
        String oldCategory = category.getValue(), oldBrand = brand.getValue(), oldModel = model.getValue();
        execute(service::loadCatalog, data -> {
            catalog = List.copyOf(data);
            filtering = true;
            category.getItems().setAll(catalog.stream().map(EquipmentOption::category).distinct().sorted().toList());
            category.getItems().addFirst(null);
            category.setValue(category.getItems().contains(oldCategory) ? oldCategory : null);
            filtering = false;
            rebuildBrands(oldBrand); rebuildModels(oldModel);
            filter();
            if (previous != null) equipmentTable.getItems().stream().filter(e -> e.id() == previous.id())
                    .findFirst().ifPresent(e -> equipmentTable.getSelectionModel().select(e));
            message(successMessage, false);
            if (!successMessage.isBlank()) UiMotion.playSuccessFocus(result);
            checkMaintenance();
        }, "器材列表读取失败。");
    }

    private void rebuildModels(String preferred) {
        filtering = true;
        model.getItems().setAll(StudentFilters.catalog(catalog, category.getValue(), brand.getValue(), null, "")
                .stream().map(EquipmentOption::model).distinct().sorted().toList());
        model.getItems().addFirst(null);
        model.setValue(model.getItems().contains(preferred) ? preferred : null);
        filtering = false;
    }

    private void filter() {
        if (filtering) return;
        var previous = selection.get();
        equipmentTable.getItems().setAll(StudentFilters.catalog(catalog, category.getValue(), brand.getValue(), model.getValue(), keyword.getText()));
        equipmentTable.getSelectionModel().clearSelection();
        if (previous != null) equipmentTable.getItems().stream().filter(e -> e.id() == previous.id())
                .findFirst().ifPresent(e -> equipmentTable.getSelectionModel().select(e));
        catalogCount.setText("共 " + equipmentTable.getItems().size() + " 件器材");
    }

    @FXML private void resetFilters() {
        category.setValue(null);
        brand.setValue(null);
        model.setValue(null);
        keyword.clear();
        filter();
    }

    /** Open the ranked asset without changing the current search or filters. */
    private void selectEquipment(long id) {
        if (disposed || busy || (popup != null && popup.isShowing())) return;
        var item = catalog.stream().filter(e -> e.id() == id).findFirst();
        if (item.isEmpty()) {
            message("该器材目前不在可申请列表中，请刷新或选择同型号器材。", true);
            return;
        }
        selection.set(item.get());
        openBooking();
    }

    private void rebuildBrands(String preferred) {
        filtering=true;
        brand.getItems().setAll(StudentFilters.catalog(catalog,category.getValue(),null,"").stream().map(EquipmentOption::brandLabel).distinct().sorted().toList());
        brand.getItems().addFirst(null);
        brand.setValue(brand.getItems().contains(preferred) ? preferred : null);
        filtering=false;
    }

    private void selectTime(TimeWindow time) {
        if (disposed) return;
        showNotice(formResult, "", false);
        window.set(time);
        if(time == null) timeSummary.setText("未选择时段");
        else {
            var format=java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm");
            long minutes=java.time.Duration.between(time.start(),time.end()).toMinutes();
            timeSummary.setText(time.start().format(format)+" → "+time.end().format(format)+"  ·  "+minutes/60+"小时"+(minutes%60==0?"":minutes%60+"分钟"));
        }
        updateActions();
    }

    private void openBooking() {
        if (busy || disposed || selection.get() == null || (popup != null && popup.isShowing())) return;
        if (popup == null) {
            var owner = equipmentTable.getScene().getWindow();
            popup = new Stage();
            popup.initOwner(owner);
            popup.initModality(Modality.WINDOW_MODAL);
            popup.setTitle("器材预约");
            var screen = Screen.getScreensForRectangle(owner.getX(), owner.getY(), owner.getWidth(), owner.getHeight())
                    .stream().findFirst().orElse(Screen.getPrimary()).getVisualBounds();
            var scene = new Scene(bookingForm, Math.min(880, screen.getWidth() - 60),
                    Math.min(760, screen.getHeight() - 90));
            scene.getStylesheets().addAll(equipmentTable.getScene().getStylesheets());
            scene.getStylesheets().add(getClass().getResource("/styles/student.css").toExternalForm());
            popup.setScene(scene);
            popup.setMinWidth(650);
            popup.setMinHeight(540);
            popup.setOnCloseRequest(event -> {
                if (busy) { event.consume(); return; }
                if (hasBookingDraft() && !confirmDiscard()) event.consume();
            });
            popup.setOnHidden(event -> {
                calendar.close();
                calendar = null;
                calendarSlot.getChildren().clear();
                selection.set(equipmentTable.getSelectionModel().getSelectedItem());
                purpose.clear();
                selectTime(null);
            });
        }
        selectedName.setText(selection.get().name());
        calendar = features.create(StudentFeatureProvider.Kind.CALENDAR, context()).orElse(null);
        if (calendar == null) {
            message("预约日历暂不可用。", true);
            return;
        }
        var view = calendar.view();
        VBox.setVgrow(view, javafx.scene.layout.Priority.ALWAYS);
        calendarSlot.getChildren().setAll(view);
        UiMotion.installButtonFeedback(bookingForm);
        showNotice(formResult, "", false);
        popup.show();
    }

    @FXML private void cancelBooking() {
        if (!busy && (!hasBookingDraft() || confirmDiscard())) popup.hide();
    }

    @Override protected void setBusy(boolean value) {
        super.setBusy(value);
        bookingForm.setDisable(value);
    }

    @Override protected void message(String text, boolean error) {
        if (popup != null && popup.isShowing()) showNotice(formResult, text, error);
        else super.message(text, error);
    }

    @FXML private void showDetails() {
        var item = selection.get();
        if (item == null || busy || disposed) return;
        StudentFeatureProvider.Feature feature = null;
        try {
            feature = features.create(StudentFeatureProvider.Kind.DETAILS, context()).orElse(null);
            var dialog = new Dialog<Void>();
            dialog.setTitle("器材详情");
            var owner = popup != null && popup.isShowing() ? popup : equipmentTable.getScene().getWindow();
            dialog.initOwner(owner);
            dialog.setHeaderText(item.name());
            var dialogPane = dialog.getDialogPane();
            dialogPane.getButtonTypes().add(ButtonType.CLOSE);
            dialogPane.getStylesheets().add(getClass().getResource("/styles/student.css").toExternalForm());
            javafx.scene.Node content;
            if (feature != null) content = feature.view();
            else {
                // Real existing fields only; category-specific parameters belong to member 1.
                var note = new Label(item.notes() == null || item.notes().isBlank() ? "暂无补充说明。" : item.notes());
                note.setWrapText(true);
                content = new VBox(12, new Label("资产编号：" + item.assetCode()),
                        new Label("类别：" + EquipmentService.categoryLabel(item.category())),
                        new Label("品牌：" + item.brandLabel()), new Label("型号：" + item.model()), new Label("设备状态：正常"), note);
                ((VBox) content).setPrefWidth(440);
            }
            dialogPane.setContent(content);
            DetailDialogLayout.prepare(dialog, owner, 600);
            if (content instanceof javafx.scene.Parent root) {
                // 详情在后台读取；正文从加载占位替换成完整资料后，要再次按真实宽高调整窗口。
                root.getChildrenUnmodifiable().addListener((javafx.collections.ListChangeListener<javafx.scene.Node>) change -> {
                    if (dialog.isShowing()) DetailDialogLayout.fit(dialog, owner);
                });
            }
            dialog.setOnShown(event -> DetailDialogLayout.fit(dialog, owner));
            dialog.showAndWait();
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            message("暂时无法打开器材详情，请稍后重试。", true);
        } finally { if (feature != null) feature.close(); }
    }

    @FXML private void checkTime() {
        try {
            var item = selectedEquipment();
            var time = readTime();
            execute(() -> service.hasConflict(item.id(), time), conflict -> message(conflict
                    ? "该时段已有已批准或已领用记录。仍可提交待审批申请，管理员会再次核查。"
                    : "时段可申请：暂未发现已批准或已领用记录。", false), "时段检查失败。");
        } catch (IllegalArgumentException ex) { message(ex.getMessage(), true); }
    }

    @FXML private void submit() {
        try {
            var item = selectedEquipment();
            var time = readTime();
            String text = purpose.getText();
            if (text == null || text.isBlank()) throw new IllegalArgumentException("请填写借用用途。");
            if (text.strip().codePointCount(0, text.strip().length()) > 500)
                throw new IllegalArgumentException("用途最多填写 500 个字。");
            execute(() -> service.submit(item.id(), time, text), id -> {
                popup.hide();
                resetFilters();
                equipmentTable.getSelectionModel().clearSelection();
                features.reset();
                var page=(ScrollPane)controls.getScene().lookup("#bookingPage");
                if(page!=null) page.setVvalue(0);
                refreshCatalog("预约 #" + id + " 已提交");
            }, "提交结果未确认，请先到“我的预约”刷新核实，避免重复提交。");
        } catch (IllegalArgumentException ex) { message(ex.getMessage(), true); }
    }

    private EquipmentOption selectedEquipment() {
        if (selection.get() == null) throw new IllegalArgumentException("请先选择具体器材。");
        return selection.get();
    }

    private TimeWindow readTime() {
        var time=window.get();
        if(time==null)throw new IllegalArgumentException("请选择预约时段。");
        if(time.start().isBefore(LocalDateTime.now()))throw new IllegalArgumentException("请选择未来时段。");
        return time;
    }
    private void updateActions() {
        boolean unavailable = selection.get() == null || window.get() == null;
        submitButton.setDisable(unavailable || !hasValidPurpose());
        checkButton.setDisable(unavailable);
    }

    private void selectRowThen(int index, Runnable action) {
        if (index < 0 || index >= equipmentTable.getItems().size()) return;
        equipmentTable.getSelectionModel().select(index);
        action.run();
    }

    private boolean hasValidPurpose() {
        String text = purpose.getText();
        if (text == null || text.isBlank()) return false;
        String normalized = text.strip();
        return normalized.codePointCount(0, normalized.length()) <= 500;
    }

    private void updatePurposeFeedback(String text) {
        String normalized = text == null ? "" : text.strip();
        int count = normalized.codePointCount(0, normalized.length());
        purposeCount.setText(count + " / 500 字");
        boolean tooLong = count > 500;
        purposeHint.setText(tooLong ? "已超过 500 字，请删减后再提交。"
                : count == 0 ? "请填写借用用途，最多 500 字。" : "将用于管理员审核。");
        purposeHint.getStyleClass().remove("student-invalid");
        if (tooLong) purposeHint.getStyleClass().add("student-invalid");
    }

    private boolean hasBookingDraft() {
        String text = purpose.getText();
        return (text != null && !text.isEmpty()) || window.get() != null;
    }

    private boolean confirmDiscard() {
        var dialog = new Alert(Alert.AlertType.CONFIRMATION,
                "关闭后，已填写的用途和已选时段不会保存。", ButtonType.OK, ButtonType.CANCEL);
        dialog.initOwner(popup);
        dialog.setTitle("器材预约");
        dialog.setHeaderText("确认放弃本次预约？");
        return dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    @Override public void close() {
        if (popup != null) popup.hide();
        super.close();
        noticeTimer.stop();
        if (features != null) features.close();
    }
}
