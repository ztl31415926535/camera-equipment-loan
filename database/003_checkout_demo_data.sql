-- Optional demo rows for the 3号 approval/checkout/return screen.
-- Run after 001_schema.sql and 002_demo_data.sql. Safe to repeat.

USE camera_loan;

-- One pending request: approve it from the 3号 screen.
INSERT INTO reservation (student_id, equipment_id, start_at, end_at, purpose, status)
SELECT u.id, e.id,
       DATE_ADD(DATE_ADD(CURRENT_DATE, INTERVAL 1 DAY), INTERVAL 14 HOUR),
       DATE_ADD(DATE_ADD(CURRENT_DATE, INTERVAL 1 DAY), INTERVAL 16 HOUR),
       '演示：待 3 号审批的申请', 'PENDING'
FROM app_user u
JOIN equipment e ON e.asset_code = 'CAM-01'
WHERE u.username = 'student_demo'
  AND NOT EXISTS (SELECT 1 FROM reservation WHERE purpose = '演示：待 3 号审批的申请');

-- One approved request: demonstrate checkout, then return and acceptance.
INSERT INTO reservation (student_id, equipment_id, start_at, end_at, purpose, status,
                         reviewed_by, reviewed_at)
SELECT u.id, e.id,
       DATE_ADD(DATE_ADD(CURRENT_DATE, INTERVAL 2 DAY), INTERVAL 9 HOUR),
       DATE_ADD(DATE_ADD(CURRENT_DATE, INTERVAL 2 DAY), INTERVAL 11 HOUR),
       '演示：已批准待领用的申请', 'APPROVED',
       (SELECT id FROM app_user WHERE username = 'admin_demo'), CURRENT_TIMESTAMP
FROM app_user u
JOIN equipment e ON e.asset_code = 'CAM-02'
WHERE u.username = 'student_demo'
  AND NOT EXISTS (SELECT 1 FROM reservation WHERE purpose = '演示：已批准待领用的申请');

-- One checked-out request: demonstrate return and acceptance.
INSERT INTO reservation (student_id, equipment_id, start_at, end_at, purpose, status,
                         reviewed_by, reviewed_at, checked_out_at)
SELECT u.id, e.id,
       DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 1 DAY),
       '演示：已领用待归还的申请', 'CHECKED_OUT',
       (SELECT id FROM app_user WHERE username = 'admin_demo'), DATE_SUB(NOW(), INTERVAL 1 DAY),
       DATE_SUB(NOW(), INTERVAL 1 DAY)
FROM app_user u
JOIN equipment e ON e.asset_code = 'TRI-01'
WHERE u.username = 'student_demo'
  AND NOT EXISTS (SELECT 1 FROM reservation WHERE purpose = '演示：已领用待归还的申请');
