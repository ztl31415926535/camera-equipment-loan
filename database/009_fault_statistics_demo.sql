-- 009：可选的统计演示数据，在 001、002、004、005、006、007 之后执行；有 008 时也放在 008 之后。
-- 目的：给数据统计页补 5 条故障记录，其中 3 条在近 30 天、2 条更早，用来核对两个时间口径。
-- 这里只补 fault_report，不修改器材状态，也不会生成预约、换机记录或改变借还流程。
-- 按器材编号、管理员和原因文字去重，可重复执行；已存在的演示记录不会被改日期。
USE camera_loan;
START TRANSACTION;
INSERT INTO fault_report (equipment_id, operator_id, reason, created_at)
SELECT e.id, u.id, '演示故障：镜头对焦环卡滞', DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 45 DAY)
FROM equipment e JOIN app_user u ON u.username='admin_demo' AND u.role='ADMIN'
WHERE e.asset_code='LENS-201' AND NOT EXISTS (
    SELECT 1 FROM fault_report f WHERE f.equipment_id=e.id AND f.reason='演示故障：镜头对焦环卡滞'
);
INSERT INTO fault_report (equipment_id, operator_id, reason, created_at)
SELECT e.id, u.id, '演示故障：三脚架中轴锁扣松动', DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 60 DAY)
FROM equipment e JOIN app_user u ON u.username='admin_demo' AND u.role='ADMIN'
WHERE e.asset_code='TRI-301' AND NOT EXISTS (
    SELECT 1 FROM fault_report f WHERE f.equipment_id=e.id AND f.reason='演示故障：三脚架中轴锁扣松动'
);
INSERT INTO fault_report (equipment_id, operator_id, reason, created_at)
SELECT e.id, u.id, '演示故障：电池仓卡扣松动', DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 2 DAY)
FROM equipment e JOIN app_user u ON u.username='admin_demo' AND u.role='ADMIN'
WHERE e.asset_code='CAM-101' AND NOT EXISTS (
    SELECT 1 FROM fault_report f WHERE f.equipment_id=e.id AND f.reason='演示故障：电池仓卡扣松动'
);
INSERT INTO fault_report (equipment_id, operator_id, reason, created_at)
SELECT e.id, u.id, '演示故障：灯珠偶发闪烁', DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 10 DAY)
FROM equipment e JOIN app_user u ON u.username='admin_demo' AND u.role='ADMIN'
WHERE e.asset_code='LGT-401' AND NOT EXISTS (
    SELECT 1 FROM fault_report f WHERE f.equipment_id=e.id AND f.reason='演示故障：灯珠偶发闪烁'
);
INSERT INTO fault_report (equipment_id, operator_id, reason, created_at)
SELECT e.id, u.id, '演示故障：快装板锁紧螺丝滑牙', DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 20 DAY)
FROM equipment e JOIN app_user u ON u.username='admin_demo' AND u.role='ADMIN'
WHERE e.asset_code='ACC-601' AND NOT EXISTS (
    SELECT 1 FROM fault_report f WHERE f.equipment_id=e.id AND f.reason='演示故障：快装板锁紧螺丝滑牙'
);
COMMIT;
