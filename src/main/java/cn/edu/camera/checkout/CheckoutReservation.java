package cn.edu.camera.checkout;

import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;

/** A reservation row joined with student and equipment data for the checkout screen. */
public record CheckoutReservation(
        long id,
        long studentId,
        String studentName,
        long equipmentId,
        String assetCode,
        String equipmentName,
        String modelCode,
        EquipmentStatus equipmentStatus,
        LocalDateTime start,
        LocalDateTime end,
        String purpose,
        ReservationStatus status,
        LocalDateTime reviewedAt,
        LocalDateTime checkedOutAt,
        LocalDateTime returnedAt,
        String reviewNote,
        String returnNote) {

    public String equipmentLabel() {
        return assetCode + " · " + equipmentName;
    }

    public String statusText() {
        return switch (status) {
            case PENDING -> "待审批";
            case APPROVED -> "已批准 · 待领用";
            case REJECTED -> "已拒绝";
            case CANCELLED -> "已取消";
            case CHECKED_OUT -> "已领用 · 待归还";
            case RETURNED -> "已归还";
            case REPLACEMENT_REQUIRED -> "待换机";
        };
    }

    public String equipmentStatusText() {
        return switch (equipmentStatus) {
            case AVAILABLE -> "正常";
            case MAINTENANCE -> "维修中";
            case RETIRED -> "已退役";
        };
    }
}
