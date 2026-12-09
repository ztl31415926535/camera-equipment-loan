-- 005: 套装预约结构（3 号牵头）。在 001/002/004 之后执行，可重复运行。
-- 约定：reservation.group_id 为 NULL 表示单件预约；非空时同一组的所有申请
-- 共享 group_id，整组统一审批：全部通过才批准，任一冲突时整组回滚。
USE camera_loan;

SET @has_group := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'reservation' AND COLUMN_NAME = 'group_id'
);
SET @ddl := IF(@has_group = 0,
  'ALTER TABLE reservation ADD COLUMN group_id BIGINT NULL AFTER student_id',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_index := (
  SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'reservation' AND INDEX_NAME = 'idx_reservation_group'
);
SET @ddl := IF(@has_index = 0,
  'CREATE INDEX idx_reservation_group ON reservation(group_id, status)',
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
