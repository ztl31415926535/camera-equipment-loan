-- Run after 001 and 002. Repeatable; resets the two demo passwords.
USE camera_loan;
CREATE TABLE IF NOT EXISTS fault_report (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 equipment_id BIGINT NOT NULL,
 operator_id BIGINT NOT NULL,
 reason VARCHAR(1000) NOT NULL,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY (equipment_id) REFERENCES equipment(id),
 FOREIGN KEY (operator_id) REFERENCES app_user(id)
) ENGINE=InnoDB;
-- Classroom-only demo accounts；作业演示直接保存明文密码。
UPDATE app_user SET password_hash='Student@123' WHERE username='student_demo';
UPDATE app_user SET password_hash='Admin@123' WHERE username='admin_demo';
