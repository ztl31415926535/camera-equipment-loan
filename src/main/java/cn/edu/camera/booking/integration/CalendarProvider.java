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
        private final Label message = new Label("请选择器材查看占用。");
        private final VBox view = new VBox(10, new Label("预约日历"), from, message, calendar);
        private final Context context;
        private int version;
        private boolean closed;
        private final ChangeListener<cn.edu.camera.booking.EquipmentOption> listener;
        CalendarFeature(Context context) {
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
            calendar.setSelectionEnabled(false);
            calendar.setBusySlots(java.util.List.of());
            var item=context.equipment().getValue();
            LocalDate date=from.getValue();
            if(item==null || date==null) { message.setText("请选择器材和日历日期。"); return; }
            calendar.setStartDate(date);
            message.setText("正在查询占用…");
            BackgroundTasks.run("student-calendar",()->new CalendarService().busySlots(item.id(),date,7),slots->{
                if(closed || request!=version)return;
                calendar.setBusySlots(slots); calendar.setSelectionEnabled(true);
                message.setText("拖选空闲时段可填写预约时间；最终以审批为准。");
            },error->{if(!closed && request==version)message.setText("日历加载失败，请重新选择日期重试。");});
        }
        public Node view(){return view;}
        public void close(){closed=true;version++;context.equipment().removeListener(listener);calendar.setOnSelection(null);}
    }
}
