-- Run after 001 and 002. Repeatable; preserves existing passwords and data.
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
-- Classroom-only demo accounts. Application login passwords, not MySQL passwords.
UPDATE app_user SET password_hash='pbkdf2-sha256:600000:X1Ua/DlhkMhHA8wqAAOrow==:NftqOx+zqrKo00GflgpLMiXN7McVrDrsoHnnG8JjlP8=' WHERE username='student_demo' AND password_hash IS NULL;
UPDATE app_user SET password_hash='pbkdf2-sha256:600000:CImbu2imu8wC6py4yBz0Yg==:GsJpCVICHVWnnJsNkxOvJ2OIHXBgmd+awr9dSc6yQqA=' WHERE username='admin_demo' AND password_hash IS NULL;
