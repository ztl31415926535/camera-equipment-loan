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

    private final GridPane grid = new GridPane();
    private final ScrollPane scroll = new ScrollPane(grid);
    private final List<BusySlot> busySlots = new ArrayList<>();
    private final ObjectProperty<TimeWindow> selectedWindow = new SimpleObjectProperty<>();
    private Consumer<TimeWindow> onSelection = window -> {};
    private LocalDate startDate = LocalDate.now();
    private int days = 7;
    private boolean selectionEnabled = true;
    private LocalDateTime pressedStart;
    private LocalDateTime pressedEnd;

    public ReservationCalendar() {
        setSpacing(8);
        getStyleClass().addAll("card", "reservation-calendar");
        grid.setHgap(2);
        grid.setVgap(2);
        scroll.setFitToWidth(true);
        scroll.setPrefHeight(360);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setStyle("-fx-background-color: transparent;");
        scroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        getChildren().addAll(scroll, legend());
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
        selectedWindow.set(null);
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
        if (days < 1) return;

        ColumnConstraints timeColumn = new ColumnConstraints(52);
        grid.getColumnConstraints().add(timeColumn);
        for (int day = 0; day < days; day++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setHgrow(Priority.ALWAYS);
            column.setMinWidth(58);
            grid.getColumnConstraints().add(column);
        }
        grid.getRowConstraints().add(new RowConstraints(26));
        for (int row = 0; row < CalendarGrid.rows(); row++) {
            grid.getRowConstraints().add(new RowConstraints(20));
        }

        Label corner = new Label("时间");
        corner.getStyleClass().add("calendar-header");
        grid.add(corner, 0, 0);
        for (int day = 0; day < days; day++) {
            Label header = new Label(startDate.plusDays(day).format(DAY_FORMAT));
            header.getStyleClass().add("calendar-header");
            grid.add(header, day + 1, 0);
        }

        for (int row = 0; row < CalendarGrid.rows(); row++) {
            LocalDateTime rowStart = CalendarGrid.cellStart(startDate, row);
            Label time = new Label(rowStart.format(TIME_FORMAT));
            time.getStyleClass().add("calendar-time");
            grid.add(time, 0, row + 1);
            for (int day = 0; day < days; day++) {
                LocalDate date = startDate.plusDays(day);
                grid.add(cell(date, row), day + 1, row + 1);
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
        BusySlot busy = findBusy(start, end);
        if (busy != null) {
            cell.getStyleClass().add("busy");
            Tooltip.install(cell, new Tooltip(busy.label() + " " + busy.start().format(TIME_FORMAT)
                    + "–" + busy.end().format(TIME_FORMAT)));
            return cell;
        }
        if (!selectionEnabled) {
            cell.getStyleClass().add("disabled");
            return cell;
        }
        if (selectedWindow.get() != null && CalendarGrid.overlaps(start, end,
                selectedWindow.get().start(), selectedWindow.get().end())) {
            cell.getStyleClass().add("selected");
        }
        cell.setOnMousePressed(event -> {
            if (isBusy(start, end)) return;
            pressedStart = start;
            pressedEnd = end;
            selectedWindow.set(null);
            refreshSelectionStyles();
            event.consume();
        });
        cell.setOnMouseDragEntered(event -> {
            if (pressedStart == null || !CalendarGrid.sameDay(pressedStart, start)) return;
            LocalDateTime low = start.isBefore(pressedStart) ? start : pressedStart;
            LocalDateTime high = end.isAfter(pressedEnd) ? end : pressedEnd;
            if (rangeBusy(low, high)) return;
            pressedStart = low;
            pressedEnd = high;
            refreshSelectionStyles();
        });
        cell.setOnMouseReleased(event -> {
            if (pressedStart == null) return;
            TimeWindow window = CalendarGrid.window(pressedStart, pressedEnd);
            pressedStart = null;
            pressedEnd = null;
            if (!rangeBusy(window.start(), window.end())) {
                selectedWindow.set(window);
                onSelection.accept(window);
            }
            rebuild();
        });
        return cell;
    }

    private void refreshSelectionStyles() {
        if (pressedStart == null) return;
        for (var node : grid.getChildren()) {
            if (!(node instanceof Region cell) || !cell.getStyleClass().contains("calendar-slot")) continue;
            if (cell.getStyleClass().contains("busy")) continue;
            Integer column = GridPane.getColumnIndex(cell);
            Integer row = GridPane.getRowIndex(cell);
            if (column == null || row == null || column < 1 || row < 1) continue;
            LocalDateTime start = CalendarGrid.cellStart(startDate.plusDays(column - 1), row - 1);
            LocalDateTime end = start.plusMinutes(CalendarGrid.SLOT_MINUTES);
            cell.getStyleClass().remove("selected");
            if (CalendarGrid.overlaps(start, end, pressedStart, pressedEnd)) {
                cell.getStyleClass().add("selected");
            }
        }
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
                swatch("calendar-slot selected", "已选择"));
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
