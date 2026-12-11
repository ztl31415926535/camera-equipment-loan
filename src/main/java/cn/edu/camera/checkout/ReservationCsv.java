package cn.edu.camera.checkout;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** CSV export for the currently filtered approval / checkout rows (UTF-8 with BOM). */
public final class ReservationCsv {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String BOM = "\uFEFF";
    private static final List<String> HEADER = List.of(
            "预约编号", "学生", "器材编号", "器材名称", "型号", "借出时间", "归还时间",
            "用途", "预约状态", "器材状态", "是否逾期", "审批时间", "审批备注",
            "领用时间", "实际归还时间", "归还验收");

    private ReservationCsv() {}

    public static String toCsv(List<CheckoutReservation> rows) {
        var out = new StringBuilder();
        appendRow(out, HEADER);
        for (CheckoutReservation row : rows) {
            var values = new ArrayList<String>(HEADER.size());
            values.add(Long.toString(row.id()));
            values.add(row.studentName());
            values.add(row.assetCode());
            values.add(row.equipmentName());
            values.add(row.modelCode());
            values.add(time(row.start()));
            values.add(time(row.end()));
            values.add(row.purpose());
            values.add(row.statusText());
            values.add(row.equipmentStatusText());
            values.add(row.overdue() ? "是" : "否");
            values.add(time(row.reviewedAt()));
            values.add(row.reviewNote());
            values.add(time(row.checkedOutAt()));
            values.add(time(row.returnedAt()));
            values.add(row.returnNote());
            appendRow(out, values);
        }
        return out.toString();
    }

    /** Writes the file with a BOM so Excel opens Chinese text correctly. */
    public static void write(Path file, List<CheckoutReservation> rows) throws IOException {
        Files.writeString(file, BOM + toCsv(rows), StandardCharsets.UTF_8);
    }

    private static void appendRow(StringBuilder out, List<String> values) {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) out.append(',');
            out.append(escape(values.get(i)));
        }
        out.append("\r\n");
    }

    /** RFC 4180: quote when the value contains comma, quote or line break. */
    static String escape(String value) {
        if (value == null) return "";
        boolean quote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
        String text = value.replace("\"", "\"\"");
        return quote ? '"' + text + '"' : text;
    }

    private static String time(LocalDateTime value) {
        return value == null ? "" : value.format(TIME);
    }
}
