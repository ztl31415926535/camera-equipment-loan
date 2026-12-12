-- Repeatable upgrade; preserves IDs, reservations, passwords and asset numbers.
USE camera_loan;
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='equipment' AND COLUMN_NAME='brand')=0, 'ALTER TABLE equipment ADD COLUMN brand VARCHAR(64) NOT NULL DEFAULT '''' AFTER category', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
UPDATE app_user SET display_name='学生' WHERE username='student_demo' AND display_name='演示学生';
UPDATE app_user SET display_name='器材管理员' WHERE username='admin_demo' AND display_name='演示管理员';
UPDATE equipment SET name=REPLACE(name,'示例',''), model_code=REPLACE(REPLACE(model_code,'DEMO-',''),'TEST-','') WHERE model_code LIKE 'DEMO-%' OR model_code LIKE 'TEST-%';
UPDATE equipment SET notes='领用与归还时核对配件，使用后妥善收纳。' WHERE notes LIKE '%演示%' OR notes LIKE '%测试%' OR notes LIKE '%模拟%';
UPDATE reservation SET purpose='学院活动拍摄' WHERE purpose='演示：待 3 号审批的申请';
UPDATE reservation SET purpose='课程影像制作' WHERE purpose='演示：已批准待领用的申请';
UPDATE reservation SET purpose='学院活动记录' WHERE purpose='演示：已领用待归还的申请';
UPDATE equipment e LEFT JOIN equipment existing ON existing.asset_code=SUBSTRING(e.asset_code,6)
SET e.asset_code=SUBSTRING(e.asset_code,6)
WHERE e.asset_code LIKE 'TEST-%' AND existing.id IS NULL;
