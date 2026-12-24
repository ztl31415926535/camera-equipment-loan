package cn.edu.camera.replacement;

import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;

/** An active reservation for the selected equipment, with its current status. */
public record AffectedReservation(long id, long studentId, String studentName,
                                  long oldEquipmentId, String oldAssetCode,
                                  String oldEquipmentName, String oldModelCode,
                                  LocalDateTime start, LocalDateTime end,
                                  String purpose, ReservationStatus status) {

    /** CHECKED_OUT is still owed to the lab; being past its end means overdue, not expired. */
    public boolean overdueAt(LocalDateTime now) {
        return status == ReservationStatus.CHECKED_OUT && end != null && now != null && end.isBefore(now);
    }

    public String statusText(LocalDateTime now) {
        if (status == ReservationStatus.CHECKED_OUT) {
            return overdueAt(now) ? "已领用 · 已逾期" : "已领用 · 待归还";
        }
        return status.label();
    }
}
