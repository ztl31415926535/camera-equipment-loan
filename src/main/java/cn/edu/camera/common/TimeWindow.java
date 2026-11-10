package cn.edu.camera.common;

import java.time.LocalDateTime;
import java.util.Objects;

/** Half-open interval [start, end). Adjacent reservations do not overlap. */
public record TimeWindow(LocalDateTime start, LocalDateTime end) {
    public TimeWindow {
        Objects.requireNonNull(start, "开始时间不能为空");
        Objects.requireNonNull(end, "结束时间不能为空");
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("结束时间必须晚于开始时间");
        }
    }

    public boolean overlaps(TimeWindow other) {
        Objects.requireNonNull(other, "待比较时段不能为空");
        return start.isBefore(other.end) && other.start.isBefore(end);
    }
}
