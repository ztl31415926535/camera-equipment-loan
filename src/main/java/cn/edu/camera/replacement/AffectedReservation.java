package cn.edu.camera.replacement;

import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;

/** An active reservation for the selected equipment, with its current status. */
public record AffectedReservation(long id, long studentId, String studentName,
                                  long oldEquipmentId, String oldAssetCode,
                                  String oldEquipmentName, String oldModelCode,
                                  LocalDateTime start, LocalDateTime end,
                                  String purpose, ReservationStatus status) {
}
