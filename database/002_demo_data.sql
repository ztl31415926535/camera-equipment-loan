-- Run after 001_schema.sql. Safe to repeat; existing rows remain untouched.
USE camera_loan;
INSERT INTO app_user (username, display_name, role)
SELECT 'student_demo', '学生', 'STUDENT'
WHERE NOT EXISTS (SELECT 1 FROM app_user WHERE username = 'student_demo');
INSERT INTO app_user (username, display_name, role)
SELECT 'admin_demo', '器材管理员', 'ADMIN'
WHERE NOT EXISTS (SELECT 1 FROM app_user WHERE username = 'admin_demo');

INSERT INTO equipment (asset_code, name, category, model_code, notes)
SELECT 'CAM-01', '相机一', 'CAMERA', 'CAMERA', '使用后妥善收纳，归还时核对配件。'
WHERE NOT EXISTS (SELECT 1 FROM equipment WHERE asset_code = 'CAM-01');
INSERT INTO equipment (asset_code, name, category, model_code, notes)
SELECT 'CAM-02', '相机二', 'CAMERA', 'CAMERA', '同型号备用器材。'
WHERE NOT EXISTS (SELECT 1 FROM equipment WHERE asset_code = 'CAM-02');
INSERT INTO equipment (asset_code, name, category, model_code, notes)
SELECT 'TRI-01', '三脚架', 'TRIPOD', 'TRIPOD', '使用后妥善收纳，归还时核对配件。'
WHERE NOT EXISTS (SELECT 1 FROM equipment WHERE asset_code = 'TRI-01');
