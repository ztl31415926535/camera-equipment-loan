package cn.edu.camera.calendar;

import cn.edu.camera.common.TimeWindow;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.VBox;

/**
 * 可复用预约日历：连续 days 天 × 08:00–22:00 半小时格。
 * 占用时段红色且不可选；可预约格支持按住拖选连续时段，松开后通过
 * setOnSelection 回调左闭右开 TimeWindow。
 */
public class ReservationCalendar extends VBox {
    private static final DateTimeFormatter DAY_FORMAT =
            DateTimeFormatter.ofPattern("MM-dd E", Locale.CHINA);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter WINDOW_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final GridPane grid = new GridPane();
    private final GridPane header = new GridPane();
    private final ScrollPane scroll = new ScrollPane(grid);
    private final Label dragHint = new Label("按住鼠标左键拖动选择连续时段，松开确认；红色时段已占用。");
    private final Label selectionSummary = new Label("尚未选择时段");
    private final List<BusySlot> busySlots = new ArrayList<>();
    private final ObjectProperty<TimeWindow> selectedWindow = new SimpleObjectProperty<>();
    private Consumer<TimeWindow> onSelection = window -> {};
    private LocalDate startDate = LocalDate.now();
    private int days = 7;
    private boolean selectionEnabled = true;
    private LocalDateTime pressedStart;
    private LocalDateTime pressedEnd;
    private LocalDateTime anchor;
    private boolean validDrag;

    public ReservationCalendar() {
        setSpacing(8);
        getStyleClass().addAll("card", "reservation-calendar");
        grid.setHgap(2);
        grid.setVgap(2);
        header.setHgap(2);
        header.setVgap(2);
        header.setId("calendarHeader");
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(420);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        scroll.setId("calendarScroll");
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background-color: transparent;");
        scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        setId("reservationCalendar");
        dragHint.setId("calendarDragHint");
        dragHint.getStyleClass().add("calendar-hint");
        dragHint.setWrapText(true);
        dragHint.setMaxWidth(Double.MAX_VALUE);
        selectionSummary.setId("calendarSelectionSummary");
        selectionSummary.getStyleClass().add("calendar-selection-summary");
        selectionSummary.setWrapText(true);
        selectionSummary.setMaxWidth(Double.MAX_VALUE);
        header.prefWidthProperty().bind(grid.widthProperty());
        header.minWidthProperty().bind(grid.widthProperty());
        header.maxWidthProperty().bind(grid.widthProperty());
        selectedWindow.addListener((o, old, value) -> updateSelectionSummary());
        updateSelectionSummary();
        grid.setOnMousePressed(e -> {
            if (e.getButton() != javafx.scene.input.MouseButton.PRIMARY) return;
            var start = at(e.getSceneX(), e.getSceneY());
            if (start == null || !selectionEnabled || start.isBefore(LocalDateTime.now()) || isBusy(start,start.plusMinutes(30))) return;
            anchor=start; selectedWindow.set(null); onSelection.accept(null);
            dragTo(start); e.consume();
        });
        grid.setOnMouseDragged(e -> {
            if (anchor == null) return;
            dragTo(at(e.getSceneX(), e.getSceneY())); e.consume();
        });
        grid.setOnMouseReleased(e -> {
            if (anchor == null) return;
            dragTo(at(e.getSceneX(), e.getSceneY()));
            var chosen = validDrag ? new TimeWindow(pressedStart, pressedEnd) : null;
            anchor=null; pressedStart=null; pressedEnd=null;
            selectedWindow.set(chosen); onSelection.accept(chosen); rebuild(); e.consume();
        });
        getChildren().addAll(dragHint, selectionSummary, header, scroll, legend());
        rebuild();
    }

    public void setStartDate(LocalDate date) {
        startDate = date == null ? LocalDate.now() : date;
        rebuild();
    }

    public void setDays(int value) {
        if (value <= 0 || value > 31) throw new IllegalArgumentException("展示天数需在 1–31 之间");
        days = value;
        rebuild();
    }

    public void setBusySlots(List<BusySlot> slots) {
        busySlots.clear();
        if (slots != null) busySlots.addAll(slots);
        rebuild();
    }

    public List<BusySlot> busySlots() {
        return List.copyOf(busySlots);
    }

    public void setSelectionEnabled(boolean value) {
        selectionEnabled = value;
        rebuild();
    }

    public ObjectProperty<TimeWindow> selectedWindowProperty() {
        return selectedWindow;
    }

    public TimeWindow selectedWindow() {
        return selectedWindow.get();
    }

    public void clearSelection() {
        anchor=null; pressedStart=null; pressedEnd=null; validDrag=false;
        selectedWindow.set(null);
        onSelection.accept(null);
        rebuild();
    }

    /** 2 号接入：选择完成（鼠标松开）时回调，参数为左闭右开时段。 */
    public void setOnSelection(Consumer<TimeWindow> handler) {
        onSelection = handler == null ? window -> {} : handler;
    }

    private void rebuild() {
        grid.getChildren().clear();
        grid.getColumnConstraints().clear();
        grid.getRowConstraints().clear();
        header.getChildren().clear();
        header.getColumnConstraints().clear();
        header.getRowConstraints().clear();
        if (days < 1) return;

        ColumnConstraints timeColumn = new ColumnConstraints(52);
        grid.getColumnConstraints().add(timeColumn);
        header.getColumnConstraints().add(new ColumnConstraints(52));
        for (int day = 0; day < days; day++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setHgrow(Priority.ALWAYS);
            column.setMinWidth(58);
            grid.getColumnConstraints().add(column);
            ColumnConstraints headerColumn = new ColumnConstraints();
            headerColumn.setHgrow(Priority.ALWAYS);
            headerColumn.setMinWidth(58);
            header.getColumnConstraints().add(headerColumn);
        }
        header.getRowConstraints().add(new RowConstraints(26));
        for (int row = 0; row < CalendarGrid.rows(); row++) {
            grid.getRowConstraints().add(new RowConstraints(20));
        }

        Label corner = new Label("时间");
        corner.getStyleClass().add("calendar-header");
        header.add(corner, 0, 0);
        for (int day = 0; day < days; day++) {
            Label header = new Label(startDate.plusDays(day).format(DAY_FORMAT));
            header.getStyleClass().add("calendar-header");
            this.header.add(header, day + 1, 0);
        }

        for (int row = 0; row < CalendarGrid.rows(); row++) {
            LocalDateTime rowStart = CalendarGrid.cellStart(startDate, row);
            Label time = new Label(rowStart.format(TIME_FORMAT));
            time.getStyleClass().add("calendar-time");
            grid.add(time, 0, row);
            for (int day = 0; day < days; day++) {
                LocalDate date = startDate.plusDays(day);
                grid.add(cell(date, row), day + 1, row);
            }
        }
    }

    private Region cell(LocalDate date, int row) {
        LocalDateTime start = CalendarGrid.cellStart(date, row);
        LocalDateTime end = CalendarGrid.cellEnd(date, row);
        Region cell = new Region();
        cell.getStyleClass().add("calendar-slot");
        cell.setMaxWidth(Double.MAX_VALUE);
        cell.setMinHeight(18);
        cell.setUserData(start);
        cell.setId("slot-" + date + "-" + row);
        BusySlot busy = findBusy(start, end);
        if (busy != null) {
            cell.getStyleClass().add("busy");
            Tooltip.install(cell, new Tooltip(busy.label() + " " + busy.start().format(TIME_FORMAT)
                    + "–" + busy.end().format(TIME_FORMAT)));
            return cell;
        }
        if (!selectionEnabled || start.isBefore(LocalDateTime.now())) {
            cell.getStyleClass().add("disabled");
            return cell;
        }
        if (selectedWindow.get() != null && CalendarGrid.overlaps(start, end,
                selectedWindow.get().start(), selectedWindow.get().end())) {
            cell.getStyleClass().add("selected");
        }
        return cell;
    }

    private void refreshSelectionStyles() {
        // Clear old preview even when the current pointer is invalid.
        for (var node : grid.getChildren()) {
            if (!(node instanceof Region cell) || !cell.getStyleClass().contains("calendar-slot")) continue;
            if (cell.getStyleClass().contains("busy")) continue;
            Integer column = GridPane.getColumnIndex(cell);
            Integer row = GridPane.getRowIndex(cell);
            if (column == null || row == null || column < 1 || row < 0) continue;
            LocalDateTime start = CalendarGrid.cellStart(startDate.plusDays(column - 1), row);
            LocalDateTime end = start.plusMinutes(CalendarGrid.SLOT_MINUTES);
            cell.getStyleClass().remove("selected");
            if (validDrag && pressedStart != null && CalendarGrid.overlaps(start, end, pressedStart, pressedEnd)) {
                cell.getStyleClass().add("selected");
            }
        }
    }

    private LocalDateTime at(double sceneX, double sceneY) {
        for (var node : grid.getChildren()) {
            if (node.getUserData() instanceof LocalDateTime time && node.contains(node.sceneToLocal(sceneX, sceneY))) return time;
        }
        return null;
    }

    private void updateSelectionSummary() {
        TimeWindow window = selectedWindow.get();
        if (window == null) {
            selectionSummary.setText("尚未选择时段");
            return;
        }
        long minutes = java.time.Duration.between(window.start(), window.end()).toMinutes();
        selectionSummary.setText("已选择：" + window.start().format(WINDOW_FORMAT) + " 至 "
                + window.end().format(WINDOW_FORMAT) + "（" + minutes + " 分钟）");
    }

    private void dragTo(LocalDateTime target) {
        validDrag=false;
        if (target != null && anchor != null) {
            pressedStart=anchor.isBefore(target) ? anchor : target;
            pressedEnd=(anchor.isAfter(target) ? anchor : target).plusMinutes(CalendarGrid.SLOT_MINUTES);
            validDrag=!pressedStart.isBefore(LocalDateTime.now()) && !rangeBusy(pressedStart,pressedEnd);
        }
        refreshSelectionStyles();
    }

    private boolean rangeBusy(LocalDateTime start, LocalDateTime end) {
        for (BusySlot slot : busySlots) {
            if (CalendarGrid.overlaps(start, end, slot.start(), slot.end())) return true;
        }
        return false;
    }

    private boolean isBusy(LocalDateTime start, LocalDateTime end) {
        return findBusy(start, end) != null;
    }

    private BusySlot findBusy(LocalDateTime start, LocalDateTime end) {
        for (BusySlot slot : busySlots) {
            if (CalendarGrid.overlaps(start, end, slot.start(), slot.end())) return slot;
        }
        return null;
    }

    private static HBox legend() {
        HBox legend = new HBox(14);
        legend.getStyleClass().add("calendar-legend");
        legend.getChildren().addAll(
                swatch("calendar-slot", "可预约"),
                swatch("calendar-slot busy", "已占用"),
                swatch("calendar-slot selected", "已选择"),
                swatch("calendar-slot disabled", "不可选"));
        return legend;
    }

    private static HBox swatch(String style, String text) {
        Region dot = new Region();
        dot.getStyleClass().addAll(style.split(" "));
        dot.setMinSize(12, 12);
        dot.setMaxSize(12, 12);
        Label label = new Label(text);
        label.getStyleClass().add("form-hint");
        HBox box = new HBox(6, dot, label);
        box.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        return box;
    }
}
