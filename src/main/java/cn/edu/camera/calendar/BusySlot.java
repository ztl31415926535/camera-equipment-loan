package cn.edu.camera.calendar;

import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;

/** 已占用时段；只统计 APPROVED 与 CHECKED_OUT（含逾期未还）。 */
public record BusySlot(LocalDateTime start, LocalDateTime end, ReservationStatus status) {
    public BusySlot {
        if (start == null || end == null || !start.isBefore(end)) {
            throw new IllegalArgumentException("占用时段必须满足 start < end");
        }
    }

    public String label() {
        return status().label();
    }
}
