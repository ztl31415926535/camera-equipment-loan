-- Run after 004. This upgrade adds a queue and preserves existing reservations and reports.
USE camera_loan;

CREATE TABLE IF NOT EXISTS student_fault_report (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    reservation_id BIGINT NOT NULL,
    equipment_id BIGINT NOT NULL,
    reporter_id BIGINT NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_by BIGINT NULL,
    handled_at DATETIME NULL,
    fault_report_id BIGINT NULL,
    FOREIGN KEY (reservation_id) REFERENCES reservation(id),
    FOREIGN KEY (equipment_id) REFERENCES equipment(id),
    FOREIGN KEY (reporter_id) REFERENCES app_user(id),
    FOREIGN KEY (handled_by) REFERENCES app_user(id),
    FOREIGN KEY (fault_report_id) REFERENCES fault_report(id),
    INDEX idx_student_fault_pending (reservation_id, handled_at),
    INDEX idx_equipment_fault_pending (handled_at, equipment_id)
) ENGINE=InnoDB;
