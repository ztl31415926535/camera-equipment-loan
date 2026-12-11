package cn.edu.camera.booking;

import cn.edu.camera.booking.integration.StudentFeatureProvider;
import cn.edu.camera.booking.integration.StudentFeatures;
import cn.edu.camera.common.TimeWindow;
import cn.edu.camera.equipment.EquipmentService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/** Member 2: equipment discovery and single-item applications. */
public class BookingController extends StudentPageController {
    @FXML private ComboBox<String> category, model;
    @FXML private TextField keyword, startTime, endTime;
    @FXML private DatePicker startDate, endDate;
    @FXML private TextArea purpose;
    @FXML private TableView<EquipmentOption> equipmentTable;
    @FXML private TableColumn<EquipmentOption, String> assetColumn, nameColumn, categoryColumn, modelColumn;
    @FXML private Label catalogCount, selectedName, selectedCode, purposeCount;
    @FXML private Button submitButton, checkButton, detailButton;
    @FXML private VBox calendarSlot, rankingSlot, kitSlot;
    private List<EquipmentOption> catalog = List.of();
    private boolean filtering;
    private final ReadOnlyObjectWrapper<EquipmentOption> selection = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyObjectWrapper<TimeWindow> window = new ReadOnlyObjectWrapper<>();
    private StudentFeatures features;

    @FXML private void initialize() {
        startDate.setValue(LocalDate.now().plusDays(1));
        endDate.setValue(LocalDate.now().plusDays(1));
        category.setConverter(new StringConverter<>() {
            @Override public String toString(String code) { return code == null ? "全部类别" : EquipmentService.categoryLabel(code); }
            @Override public String fromString(String text) { return text; }
        });
        assetColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().assetCode()));
        nameColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().name()));
        categoryColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(EquipmentService.categoryLabel(c.getValue().category())));
        modelColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().model()));
        equipmentTable.setPlaceholder(new Label("暂无符合条件的器材，请调整筛选或刷新。"));
        equipmentTable.setRowFactory(table -> {
            var row = new TableRow<EquipmentOption>();
            row.setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2 && !row.isEmpty()) showDetails();
            });
            return row;
        });
        equipmentTable.getSelectionModel().selectedItemProperty().addListener((o, old, item) -> {
            selection.set(item);
            selectedName.setText(item == null ? "先从左侧选择一件器材" : item.name());
            selectedCode.setText(item == null ? "每条申请对应一件具体器材" : item.assetCode() + " · " + item.model());
            updateActions();
        });
        category.valueProperty().addListener((o, old, value) -> {
            if (filtering) return;
            rebuildModels(null);
            filter();
        });
        model.valueProperty().addListener((o, old, value) -> { if (!filtering) filter(); });
        keyword.textProperty().addListener((o, old, value) -> filter());
        purpose.textProperty().addListener((o, old, value) -> purposeCount.setText(value.codePointCount(0, value.length()) + " / 500 字"));
        startDate.valueProperty().addListener((o, old, value) -> updateWindow());
        endDate.valueProperty().addListener((o, old, value) -> updateWindow());
        startTime.textProperty().addListener((o, old, value) -> updateWindow());
        endTime.textProperty().addListener((o, old, value) -> updateWindow());
        updateWindow();
        updateActions();
        features = StudentFeatures.discover(text -> message(text, true));
        var context = context();
        features.mount(StudentFeatureProvider.Kind.CALENDAR, calendarSlot, context);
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

    @FXML private void refresh() {
        var previous = selection.get();
        String oldCategory = category.getValue(), oldModel = model.getValue();
        execute(service::loadCatalog, data -> {
            catalog = List.copyOf(data);
            filtering = true;
            category.getItems().setAll(catalog.stream().map(EquipmentOption::category).distinct().sorted().toList());
            category.getItems().addFirst(null);
            category.setValue(category.getItems().contains(oldCategory) ? oldCategory : null);
            filtering = false;
            rebuildModels(oldModel);
            filter();
            if (previous != null) equipmentTable.getItems().stream().filter(e -> e.id() == previous.id())
                    .findFirst().ifPresent(e -> equipmentTable.getSelectionModel().select(e));
            message("器材已更新。设备状态正常不代表所选时段空闲，请先检查时段。", false);
        }, "器材列表读取失败。");
    }

    private void rebuildModels(String preferred) {
        filtering = true;
        model.getItems().setAll(StudentFilters.catalog(catalog, category.getValue(), null, "")
                .stream().map(EquipmentOption::model).distinct().sorted().toList());
        model.getItems().addFirst(null);
        model.setValue(model.getItems().contains(preferred) ? preferred : null);
        filtering = false;
    }

    private void filter() {
        if (filtering) return;
        var previous = selection.get();
        equipmentTable.getItems().setAll(StudentFilters.catalog(catalog, category.getValue(), model.getValue(), keyword.getText()));
        equipmentTable.getSelectionModel().clearSelection();
        if (previous != null) equipmentTable.getItems().stream().filter(e -> e.id() == previous.id())
                .findFirst().ifPresent(e -> equipmentTable.getSelectionModel().select(e));
        catalogCount.setText("共 " + equipmentTable.getItems().size() + " 件器材 · 双击查看详情");
    }

    @FXML private void resetFilters() {
        category.setValue(null);
        model.setValue(null);
        keyword.clear();
        filter();
    }

    /** Ranking/kit callbacks locate the exact asset, without losing the student's form. */
    private void selectEquipment(long id) {
        if (disposed || busy) return;
        var item = catalog.stream().filter(e -> e.id() == id).findFirst();
        if (item.isEmpty()) {
            message("该器材目前不在可申请列表中，请刷新或选择同型号器材。", true);
            return;
        }
        keyword.clear();
        category.setValue(item.get().category());
        model.setValue(item.get().model());
        equipmentTable.getSelectionModel().select(item.get());
        equipmentTable.scrollTo(item.get());
    }

    private void selectTime(TimeWindow time) {
        if (disposed || busy || time == null) return;
        startDate.setValue(time.start().toLocalDate());
        endDate.setValue(time.end().toLocalDate());
        startTime.setText(time.start().toLocalTime().toString());
        endTime.setText(time.end().toLocalTime().toString());
        updateWindow();
    }

    @FXML private void showDetails() {
        var item = selection.get();
        if (item == null || busy || disposed) return;
        StudentFeatureProvider.Feature feature = null;
        try {
            feature = features.create(StudentFeatureProvider.Kind.DETAILS, context()).orElse(null);
            var dialog = new Dialog<Void>();
            dialog.setTitle("器材详情");
            dialog.initOwner(equipmentTable.getScene().getWindow());
            dialog.setHeaderText(item.name());
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.getDialogPane().getStylesheets().add(getClass().getResource("/styles/student.css").toExternalForm());
            if (feature != null) dialog.getDialogPane().setContent(feature.view());
            else {
                // Real existing fields only; category-specific parameters belong to member 1.
                var note = new Label(item.notes() == null || item.notes().isBlank() ? "暂无补充说明。" : item.notes());
                note.setWrapText(true);
                var info = new VBox(12, new Label("资产编号：" + item.assetCode()),
                        new Label("类别：" + EquipmentService.categoryLabel(item.category())),
                        new Label("型号：" + item.model()), new Label("设备状态：正常（借用时段以审批为准）"), note);
                info.setPrefWidth(440);
                dialog.getDialogPane().setContent(info);
            }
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
                    ? "此时段存在占用或逾期未还记录。可调整时段；提交申请后仍需管理员审批。"
                    : "此时段暂未发现冲突。检查不会锁定器材，最终以审批为准。", conflict), "时段检查失败。");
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
                purpose.clear();
                message("申请 #" + id + " 已提交，等待审批。请进入“我的预约”查看进度。", false);
            }, "提交结果未确认，请先到“我的预约”刷新核实，避免重复提交。");
        } catch (IllegalArgumentException ex) { message(ex.getMessage(), true); }
    }

    private EquipmentOption selectedEquipment() {
        if (selection.get() == null) throw new IllegalArgumentException("请先选择具体器材。");
        return selection.get();
    }

    private TimeWindow readTime() {
        try {
            startDate.commitValue();
            endDate.commitValue();
            var time = parseWindow();
            if (!time.end().isAfter(LocalDateTime.now())) throw new IllegalArgumentException("借用时段已结束，请重新选择。");
            window.set(time);
            return time;
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("请输入有效日期和时间，例如 2026-12-20、14:30。");
        }
    }

    private TimeWindow parseWindow() {
        if (startDate.getValue() == null || endDate.getValue() == null)
            throw new IllegalArgumentException("请选择借出和归还日期。");
        return new TimeWindow(startDate.getValue().atTime(LocalTime.parse(startTime.getText().strip())),
                endDate.getValue().atTime(LocalTime.parse(endTime.getText().strip())));
    }

    private void updateWindow() {
        try { window.set(parseWindow()); } catch (RuntimeException ex) { window.set(null); }
    }

    private void updateActions() {
        boolean unavailable = selection.get() == null;
        submitButton.setDisable(unavailable);
        checkButton.setDisable(unavailable);
        detailButton.setDisable(unavailable);
    }

    @Override public void close() {
        super.close();
        if (features != null) features.close();
    }
}
