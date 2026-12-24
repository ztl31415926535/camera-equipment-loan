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
        String returnNote,
        String studentUsername,
        boolean slotConflict,
        boolean otherCheckedOut) {

    /** Source-compatible constructor for callers that only know the joined columns. */
    public CheckoutReservation(long id, long studentId, String studentName, long equipmentId,
            String assetCode, String equipmentName, String modelCode,
            EquipmentStatus equipmentStatus, LocalDateTime start, LocalDateTime end,
            String purpose, ReservationStatus status, LocalDateTime reviewedAt,
            LocalDateTime checkedOutAt, LocalDateTime returnedAt, String reviewNote,
            String returnNote) {
        this(id, studentId, studentName, equipmentId, assetCode, equipmentName, modelCode,
                equipmentStatus, start, end, purpose, status, reviewedAt, checkedOutAt,
                returnedAt, reviewNote, returnNote, null, false, false);
    }

    public String equipmentLabel() {
        return assetCode + " · " + equipmentName;
    }

    /** Student display name with the login name, without repeating an identical value. */
    public String studentDetail() {
        String display = isBlank(studentName) ? "未命名学生" : studentName.strip();
        String username = isBlank(studentUsername) ? "" : studentUsername.strip();
        if (username.isEmpty() || username.equalsIgnoreCase(display)) return display;
        return display + "（账号：" + username + "）";
    }

    /** Asset number, equipment name and model; an identical name/model is shown only once. */
    public String equipmentDetail() {
        String code = isBlank(assetCode) ? "未登记编号" : assetCode.strip();
        String name = isBlank(equipmentName) ? "未命名器材" : equipmentName.strip();
        String model = isBlank(modelCode) ? "" : modelCode.strip();
        StringBuilder text = new StringBuilder(code).append(" · ").append(name);
        if (!model.isEmpty() && !model.equalsIgnoreCase(name)) {
            text.append("（型号 ").append(model).append("）");
        }
        return text.toString();
    }

    /** Expired means an unprocessed application or an unpicked approval whose slot has ended. */
    public boolean expiredAt(LocalDateTime now) {
        return (status == ReservationStatus.PENDING || status == ReservationStatus.APPROVED)
                && !end.isAfter(now);
    }

    public boolean expired() {
        return expiredAt(LocalDateTime.now());
    }

    public boolean awaitingPickupAt(LocalDateTime now) {
        return status == ReservationStatus.APPROVED && !expiredAt(now);
    }

    public boolean awaitingPickup() {
        return awaitingPickupAt(LocalDateTime.now());
    }

    /** A checked-out item is overdue once its slot has ended, until it is returned. */
    public boolean overdueAt(LocalDateTime now) {
        return status == ReservationStatus.CHECKED_OUT && !end.isAfter(now);
    }

    public boolean overdue() {
        return overdueAt(LocalDateTime.now());
    }

    public String statusText() {
        return statusTextAt(LocalDateTime.now());
    }

    public String statusTextAt(LocalDateTime now) {
        return switch (status) {
            case PENDING -> expiredAt(now) ? "已过期 · 未审批" : "待审批";
            case APPROVED -> expiredAt(now) ? "已过期 · 未领用" : "已批准 · 待领用";
            case CHECKED_OUT -> overdueAt(now) ? "已逾期未还" : "已领用 · 待归还";
            default -> status.label();
        };
    }

    public String equipmentStatusText() {
        return equipmentStatus.label();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
