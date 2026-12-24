package cn.edu.camera.booking;

import java.time.LocalDateTime;
import cn.edu.camera.model.ReservationStatus;

public record BookingRecord(long id, String assetCode, String equipmentName,
                            LocalDateTime start, LocalDateTime end,
                            String purpose, ReservationStatus status, String reviewNote, String returnNote,
                            boolean maintenanceAffected, boolean faultReported, boolean faultPending) {
    public BookingRecord(long id, String assetCode, String equipmentName, LocalDateTime start,
                         LocalDateTime end, String purpose, ReservationStatus status,
                         String reviewNote, String returnNote, boolean maintenanceAffected,
                         boolean faultReported) {
        this(id, assetCode, equipmentName, start, end, purpose, status, reviewNote, returnNote,
                maintenanceAffected, faultReported, faultReported);
    }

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

    /** PENDING/APPROVED reservations whose end has passed no longer await action by staff. */
    public boolean expiredAt(LocalDateTime now) {
        return (status == ReservationStatus.PENDING || status == ReservationStatus.APPROVED)
                && end != null && !end.isAfter(now);
    }

    /** CHECKED_OUT stays a current obligation, but must be called out once its end has passed. */
    public boolean overdueAt(LocalDateTime now) {
        return status == ReservationStatus.CHECKED_OUT && end != null && !end.isAfter(now);
    }

    public boolean currentAt(LocalDateTime now) {
        return switch (status) {
            case PENDING, APPROVED -> !expiredAt(now);
            case CHECKED_OUT, REPLACEMENT_REQUIRED -> true;
            case CANCELLED, REJECTED, RETURNED -> false;
        };
    }

    /** An unapproved request can always be withdrawn; an old approval only after its end time. */
    public boolean cancellableAt(LocalDateTime now) {
        return switch (status) {
            case PENDING, REPLACEMENT_REQUIRED -> true;
            case APPROVED -> expiredAt(now);
            default -> false;
        };
    }

    public boolean replaceableAt(LocalDateTime now) {
        return status == ReservationStatus.REPLACEMENT_REQUIRED && end != null && end.isAfter(now);
    }

    public String statusText(LocalDateTime now) {
        if (expiredAt(now)) return status == ReservationStatus.PENDING ? "已过期 · 未审批" : "已过期 · 未领用";
        if (overdueAt(now)) return "已领用 · 已逾期未还";
        return status.label();
    }

    /** Report state is a separate fact from the reservation status; never hide a duplicate behind a generic label. */
    public String faultStatusText() {
        if (!faultReported) return "";
        return faultPending ? "已报障 · 待管理员确认" : "已报障 · 已处理";
    }

    public boolean canReportFault() {
        return status == ReservationStatus.CHECKED_OUT && !faultReported;
    }
}
