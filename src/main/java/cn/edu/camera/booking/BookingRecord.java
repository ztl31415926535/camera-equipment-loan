package cn.edu.camera.booking;

import java.time.LocalDateTime;
import cn.edu.camera.model.ReservationStatus;

public record BookingRecord(long id, String assetCode, String equipmentName,
                            LocalDateTime start, LocalDateTime end,
                            String purpose, ReservationStatus status, String reviewNote, String returnNote,
                            boolean maintenanceAffected) {
    public BookingRecord(long id, String assetCode, String equipmentName, LocalDateTime start,
                         LocalDateTime end, String purpose, ReservationStatus status,
                         String reviewNote, String returnNote) {
        this(id, assetCode, equipmentName, start, end, purpose, status, reviewNote, returnNote, false);
    }

    public String returnedLabel() {
        return switch (status) {
            case RETURNED -> "是";
            case CHECKED_OUT -> "否";
            default -> "—";
        };
    }

    public String statusText() {
        return switch (status) {
            case PENDING -> "待审批";
            case APPROVED -> "已批准";
            case REJECTED -> "已拒绝";
            case CANCELLED -> "已取消";
            case CHECKED_OUT -> "已领用";
            case RETURNED -> "已归还";
            case REPLACEMENT_REQUIRED -> "待换机";
        };
    }
}
