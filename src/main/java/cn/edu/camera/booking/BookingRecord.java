package cn.edu.camera.booking;

import java.time.LocalDateTime;
import cn.edu.camera.model.ReservationStatus;

public record BookingRecord(long id, String assetCode, String equipmentName,
                            LocalDateTime start, LocalDateTime end,
                            String purpose, ReservationStatus status, String reviewNote, String returnNote,
                            boolean maintenanceAffected, boolean faultReported) {
    public BookingRecord(long id, String assetCode, String equipmentName, LocalDateTime start,
                         LocalDateTime end, String purpose, ReservationStatus status,
                         String reviewNote, String returnNote) {
        this(id, assetCode, equipmentName, start, end, purpose, status, reviewNote, returnNote, false);
    }

    public BookingRecord(long id, String assetCode, String equipmentName, LocalDateTime start,
                         LocalDateTime end, String purpose, ReservationStatus status,
                         String reviewNote, String returnNote, boolean maintenanceAffected) {
        this(id, assetCode, equipmentName, start, end, purpose, status, reviewNote, returnNote,
                maintenanceAffected, false);
    }

    public String returnedLabel() {
        return switch (status) {
            case RETURNED -> "是";
            case CHECKED_OUT -> "否";
            default -> "—";
        };
    }

    public String statusText() {
        return status.label();
    }
}
