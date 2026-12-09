package cn.edu.camera.calendar;

import cn.edu.camera.common.TimeWindow;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** 日历网格的纯计算：08:00–22:00，半小时一格，时段左闭右开 [start, end)。 */
public final class CalendarGrid {
    public static final LocalTime DAY_START = LocalTime.of(8, 0);
    public static final LocalTime DAY_END = LocalTime.of(22, 0);
    public static final int SLOT_MINUTES = 30;

    private CalendarGrid() {}

    public static int rows() {
        return (int) (Duration.between(DAY_START, DAY_END).toMinutes() / SLOT_MINUTES);
    }

    public static LocalDateTime cellStart(LocalDate day, int row) {
        if (row < 0 || row >= rows()) throw new IllegalArgumentException("行号超出日历范围");
        return LocalDateTime.of(day, DAY_START.plusMinutes((long) row * SLOT_MINUTES));
    }

    public static LocalDateTime cellEnd(LocalDate day, int row) {
        return cellStart(day, row).plusMinutes(SLOT_MINUTES);
    }

    public static List<LocalDateTime> rowStarts(LocalDate day) {
        List<LocalDateTime> starts = new ArrayList<>(rows());
        for (int row = 0; row < rows(); row++) starts.add(cellStart(day, row));
        return starts;
    }

    /** 左闭右开重叠：14:00–16:00 与 16:00–18:00 不算重叠，首尾相接可预约。 */
    public static boolean overlaps(LocalDateTime aStart, LocalDateTime aEnd,
                                   LocalDateTime bStart, LocalDateTime bEnd) {
        return aStart.isBefore(bEnd) && bStart.isBefore(aEnd);
    }

    public static TimeWindow window(LocalDateTime first, LocalDateTime second) {
        return first.isBefore(second) ? new TimeWindow(first, second) : new TimeWindow(second, first);
    }

    public static boolean sameDay(LocalDateTime a, LocalDateTime b) {
        return a.toLocalDate().equals(b.toLocalDate());
    }
}
