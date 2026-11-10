package cn.edu.camera.booking;

import cn.edu.camera.common.TimeWindow;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import javafx.fxml.FXML;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

public class BookingController {
    @FXML private DatePicker startDate;
    @FXML private DatePicker endDate;
    @FXML private TextField startTime;
    @FXML private TextField endTime;
    @FXML private Label result;

    @FXML
    private void initialize() {
        startDate.setValue(LocalDate.now().plusDays(1));
        endDate.setValue(LocalDate.now().plusDays(1));
    }

    @FXML
    private void checkTime() {
        if (startDate.getValue() == null || endDate.getValue() == null) {
            result.setText("请先选择借出日期和归还日期。");
            return;
        }
        try {
            var requested = new TimeWindow(
                    startDate.getValue().atTime(LocalTime.parse(startTime.getText().trim())),
                    endDate.getValue().atTime(LocalTime.parse(endTime.getText().trim())));
            var example = new TimeWindow(startDate.getValue().atTime(14, 0),
                    startDate.getValue().atTime(16, 0));
            result.setText(requested.overlaps(example)
                    ? "与开始日期当天的示例时段 14:00–16:00 重叠。"
                    : "与示例时段不重叠。此按钮仅演示时间检查。");
        } catch (DateTimeParseException ex) {
            result.setText("时间请填写 HH:mm，例如 14:30。");
        } catch (IllegalArgumentException ex) {
            result.setText(ex.getMessage());
        }
    }
}
