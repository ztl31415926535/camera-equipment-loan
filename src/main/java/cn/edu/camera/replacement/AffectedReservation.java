package cn.edu.camera.replacement;

import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;

/** Approved reservation that is waiting for a replacement device. */
public record AffectedReservation(long id, long studentId, String studentName,
                                  long oldEquipmentId, String oldAssetCode,
                                  String oldEquipmentName, String oldModelCode,
                                  LocalDateTime start, LocalDateTime end,
                                  String purpose, ReservationStatus status) {
}
