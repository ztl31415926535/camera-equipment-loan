-- Run once on a new MySQL 8.0.16+ database.
-- Future schema changes belong in new numbered scripts.
CREATE DATABASE IF NOT EXISTS camera_loan CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE camera_loan;

CREATE TABLE app_user (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL UNIQUE,
    display_name VARCHAR(100) NOT NULL,
    role ENUM('STUDENT', 'ADMIN') NOT NULL,
    password_hash VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE TABLE equipment (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    asset_code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    category VARCHAR(32) NOT NULL,
    model_code VARCHAR(64) NOT NULL,
    status ENUM('AVAILABLE', 'MAINTENANCE', 'RETIRED') NOT NULL DEFAULT 'AVAILABLE',
    notes VARCHAR(1000),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_equipment_model (model_code, status)
) ENGINE=InnoDB;

CREATE TABLE reservation (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    student_id BIGINT NOT NULL,
    equipment_id BIGINT NOT NULL,
    start_at DATETIME NOT NULL,
    end_at DATETIME NOT NULL,
    purpose VARCHAR(500) NOT NULL,
    status ENUM('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED',
                'CHECKED_OUT', 'RETURNED', 'REPLACEMENT_REQUIRED') NOT NULL DEFAULT 'PENDING',
    reviewed_by BIGINT NULL,
    reviewed_at DATETIME NULL,
    review_note VARCHAR(500),
    checked_out_at DATETIME NULL,
    returned_at DATETIME NULL,
    return_note VARCHAR(1000),
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_reservation_student FOREIGN KEY (student_id) REFERENCES app_user(id),
    CONSTRAINT fk_reservation_equipment FOREIGN KEY (equipment_id) REFERENCES equipment(id),
    CONSTRAINT fk_reservation_reviewer FOREIGN KEY (reviewed_by) REFERENCES app_user(id),
    CONSTRAINT ck_reservation_time CHECK (start_at < end_at),
    INDEX idx_reservation_conflict (equipment_id, status, start_at, end_at),
    INDEX idx_reservation_student (student_id, created_at)
) ENGINE=InnoDB;

CREATE TABLE replacement_history (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    reservation_id BIGINT NOT NULL,
    old_equipment_id BIGINT NOT NULL,
    new_equipment_id BIGINT NOT NULL,
    operator_id BIGINT NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_replacement_reservation FOREIGN KEY (reservation_id) REFERENCES reservation(id),
    CONSTRAINT fk_replacement_old FOREIGN KEY (old_equipment_id) REFERENCES equipment(id),
    CONSTRAINT fk_replacement_new FOREIGN KEY (new_equipment_id) REFERENCES equipment(id),
    CONSTRAINT fk_replacement_operator FOREIGN KEY (operator_id) REFERENCES app_user(id),
    CONSTRAINT ck_replacement_different CHECK (old_equipment_id <> new_equipment_id)
) ENGINE=InnoDB;
