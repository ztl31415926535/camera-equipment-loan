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

    boolean expiredAt(LocalDateTime now) {
        return status == ReservationStatus.APPROVED && !end.isAfter(now);
    }

    public boolean expired() {
        return expiredAt(LocalDateTime.now());
    }

    public boolean awaitingPickup() {
        return status == ReservationStatus.APPROVED && !expired();
    }

    public String statusText() {
        return switch (status) {
            case APPROVED -> expired() ? "已过期 · 未领用" : "已批准 · 待领用";
            case CHECKED_OUT -> "已领用 · 待归还";
            default -> status.label();
        };
    }

    public String equipmentStatusText() {
        return equipmentStatus.label();
    }

    /** True when the checkout is still open but its slot already ended. */
    public boolean overdue() {
        return status == ReservationStatus.CHECKED_OUT && end.isBefore(LocalDateTime.now());
    }
}
