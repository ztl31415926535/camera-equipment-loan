-- Run after 001_schema.sql. Safe to repeat; existing rows remain untouched.
USE camera_loan;
INSERT INTO app_user (username, display_name, role)
SELECT 'student_demo', '演示学生', 'STUDENT'
WHERE NOT EXISTS (SELECT 1 FROM app_user WHERE username = 'student_demo');
INSERT INTO app_user (username, display_name, role)
SELECT 'admin_demo', '演示管理员', 'ADMIN'
WHERE NOT EXISTS (SELECT 1 FROM app_user WHERE username = 'admin_demo');

INSERT INTO equipment (asset_code, name, category, model_code, notes)
SELECT 'CAM-01', '示例相机一', 'CAMERA', 'DEMO-CAMERA', '课程演示器材'
WHERE NOT EXISTS (SELECT 1 FROM equipment WHERE asset_code = 'CAM-01');
INSERT INTO equipment (asset_code, name, category, model_code, notes)
SELECT 'CAM-02', '示例相机二', 'CAMERA', 'DEMO-CAMERA', '与 CAM-01 同型号，用于换机演示'
WHERE NOT EXISTS (SELECT 1 FROM equipment WHERE asset_code = 'CAM-02');
INSERT INTO equipment (asset_code, name, category, model_code, notes)
SELECT 'TRI-01', '示例三脚架', 'TRIPOD', 'DEMO-TRIPOD', '课程演示器材'
WHERE NOT EXISTS (SELECT 1 FROM equipment WHERE asset_code = 'TRI-01');
