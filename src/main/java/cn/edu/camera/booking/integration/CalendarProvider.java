package cn.edu.camera.booking.integration;

import cn.edu.camera.calendar.*;
import cn.edu.camera.stats.*;
import cn.edu.camera.common.BackgroundTasks;
import java.time.LocalDate;
import javafx.beans.value.ChangeListener;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

/** Connects member 3's real components to member 2's lifecycle. */
public final class CalendarProvider implements StudentFeatureProvider {
    public Kind kind() { return Kind.CALENDAR; }
    public Feature create(Context context) { return new CalendarFeature(context); }
    private static final class CalendarFeature implements Feature {
        private final ReservationCalendar calendar = new ReservationCalendar();
        private final DatePicker from = new DatePicker(LocalDate.now());
        private final Label message = new Label("");
        private final Label overdueWarning = new Label("");
        private final VBox view = new VBox(8, new javafx.scene.layout.HBox(12, new Label("预约日期"), from), message, overdueWarning, calendar);
        private final Context context;
        private int version;
        private boolean closed;
        private final ChangeListener<cn.edu.camera.booking.EquipmentOption> listener;
        CalendarFeature(Context context) {
            VBox.setVgrow(calendar, javafx.scene.layout.Priority.ALWAYS);
            from.setId("calendarDate");
            from.setEditable(false);
            from.setDayCellFactory(picker -> new DateCell() {
                @Override public void updateItem(LocalDate item, boolean empty) {
                    super.updateItem(item, empty);
                    if (!empty && item != null) setDisable(item.isBefore(LocalDate.now()));
                }
            });
            message.visibleProperty().bind(message.textProperty().isNotEmpty()); message.managedProperty().bind(message.visibleProperty());
            message.setWrapText(true);
            message.setMaxWidth(Double.MAX_VALUE);
            overdueWarning.setId("calendarOverdueWarning");
            overdueWarning.getStyleClass().add("calendar-overdue-warning");
            overdueWarning.setWrapText(true);
            overdueWarning.setMaxWidth(Double.MAX_VALUE);
            overdueWarning.visibleProperty().bind(overdueWarning.textProperty().isNotEmpty());
            overdueWarning.managedProperty().bind(overdueWarning.visibleProperty());
            this.context=context;
            view.getStylesheets().add(getClass().getResource("/styles/upgrade.css").toExternalForm());
            view.getStylesheets().add(getClass().getResource("/styles/student.css").toExternalForm());
            listener=(o,a,b)->reload();
            context.equipment().addListener(listener);
            from.valueProperty().addListener((o,a,b)->reload());
            calendar.setOnSelection(context.selectTime());
            reload();
        }
        private void reload() {
            int request=++version;
            calendar.clearSelection();
            calendar.setSelectionEnabled(false);
            calendar.setBusySlots(java.util.List.of());
            overdueWarning.setText("");
            var item=context.equipment().getValue();
            LocalDate date=from.getValue();
            calendar.setStartDate(date);
            if(item==null) { message.setText("请先从器材列表选择器材，再查看可预约时段。"); return; }
            if(date==null) { message.setText("请选择预约日期。"); return; }
            if(date.isBefore(LocalDate.now())) { message.setText("预约日期不能早于今天，请选择今天或之后的日期。"); return; }
            calendar.setStartDate(date);
            message.setText("加载中…");
            BackgroundTasks.run("student-calendar",()->new CalendarService().availability(item.id(),date,7),availability->{
                if(closed || request!=version)return;
                calendar.setBusySlots(availability.slots());
                if (availability.overdue().isEmpty()) {
                    calendar.setSelectionEnabled(true);
                } else {
                    var first = availability.overdue().stream().min(java.util.Comparator.comparing(BusySlot::start)).orElseThrow();
                    var format = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
                    var period = "原借用时段 " + first.start().format(format) + " 至 " + first.end().format(format)
                            + "，当前暂不可预约，请等待归还。";
                    overdueWarning.setText(availability.overdue().size() == 1 ? period
                            : "存在 " + availability.overdue().size() + " 条逾期未还记录，最早为：" + period);
                    calendar.setSelectionEnabled(false);
                }
                message.setText("");
            },error->{if(!closed && request==version)message.setText("日历加载失败，请重新选择日期重试。");});
        }
        public void reset(){ from.setValue(LocalDate.now()); reload(); }
        public Node view(){return view;}
        public void close(){closed=true;version++;context.equipment().removeListener(listener);calendar.setOnSelection(null);}
    }
}
