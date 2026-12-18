package cn.edu.camera.replacement;

import java.time.LocalDateTime;

/** One student report waiting for an administrator to confirm it. */
public record StudentFaultReport(long id, long reservationId, EquipmentItem equipment,
                                 String studentName, String reason, LocalDateTime createdAt) {}
