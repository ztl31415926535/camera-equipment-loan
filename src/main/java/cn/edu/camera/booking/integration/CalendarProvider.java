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
        private final VBox view = new VBox(8, new javafx.scene.layout.HBox(12, new Label("预约日期"), from), message, calendar);
        private final Context context;
        private int version;
        private boolean closed;
        private final ChangeListener<cn.edu.camera.booking.EquipmentOption> listener;
        CalendarFeature(Context context) {
            VBox.setVgrow(calendar, javafx.scene.layout.Priority.ALWAYS);
            from.setId("calendarDate");
            message.visibleProperty().bind(message.textProperty().isNotEmpty()); message.managedProperty().bind(message.visibleProperty());
            this.context=context;
            view.getStylesheets().add(getClass().getResource("/styles/upgrade.css").toExternalForm());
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
            var item=context.equipment().getValue();
            LocalDate date=from.getValue();
            calendar.setStartDate(date);
            if(item==null || date==null) { message.setText("选择器材后查看日历"); return; }
            calendar.setStartDate(date);
            message.setText("加载中…");
            BackgroundTasks.run("student-calendar",()->new CalendarService().busySlots(item.id(),date,7),slots->{
                if(closed || request!=version)return;
                calendar.setBusySlots(slots); calendar.setSelectionEnabled(true);
                message.setText("");
            },error->{if(!closed && request==version)message.setText("日历加载失败，请重新选择日期重试。");});
        }
        public void reset(){ from.setValue(LocalDate.now()); reload(); }
        public Node view(){return view;}
        public void close(){closed=true;version++;context.equipment().removeListener(listener);calendar.setOnSelection(null);}
    }
}
