-- 007: 器材目录扩充（约 200 件）与分类参数
-- 交付人：1 号。在 001、002、004、005、006 之后执行。
-- 约定：
--   1. 只新增、不删除。重复执行不会制造重复资产（按 asset_code 去重）。
--   2. 器材编号可追溯：类别前缀 + 序号，例如 CAM-101、LENS-201。
--   3. 同一型号 10 台，便于演示“型号 → 具体资产”和同型号备用器材。
--   4. 详细参数放在 equipment_spec（键值对，每类器材参数不同），
--      参数含义与单位放在 equipment_spec_definition，界面按后者渲染。
--   5. 参数结构如与 2/3/4 号约定不一致，以本文件为准调整，不修改已执行脚本。
USE camera_loan;

-- ---------------------------------------------------------------- 参数结构
CREATE TABLE IF NOT EXISTS equipment_spec_definition (
    category   VARCHAR(32) NOT NULL,
    spec_key   VARCHAR(32) NOT NULL,
    label      VARCHAR(32) NOT NULL,
    unit       VARCHAR(16) NULL,
    sort_order INT NOT NULL DEFAULT 0,
    PRIMARY KEY (category, spec_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS equipment_spec (
    equipment_id BIGINT NOT NULL,
    spec_key     VARCHAR(32) NOT NULL,
    spec_value   VARCHAR(128) NOT NULL,
    PRIMARY KEY (equipment_id, spec_key),
    CONSTRAINT fk_spec_equipment FOREIGN KEY (equipment_id)
        REFERENCES equipment(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 与 001 建立的库保持同一排序规则，避免与 equipment 关联时 collation 冲突。
ALTER TABLE equipment_spec_definition CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
ALTER TABLE equipment_spec CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

INSERT INTO equipment_spec_definition (category, spec_key, label, unit, sort_order) VALUES
 ('CAMERA', 'mount',       '卡口',      NULL, 1),
 ('CAMERA', 'sensor',      '传感器',    NULL, 2),
 ('CAMERA', 'megapixels',  '有效像素',  '万', 3),
 ('CAMERA', 'weight_g',    '机身重量',  'g',  4),
 ('CAMERA', 'battery',     '电池型号',  NULL, 5),
 ('LENS',   'mount',       '卡口',      NULL, 1),
 ('LENS',   'focal_min',   '最短焦段',  'mm', 2),
 ('LENS',   'focal_max',   '最长焦段',  'mm', 3),
 ('LENS',   'aperture',    '最大光圈',  NULL, 4),
 ('LENS',   'weight_g',    '重量',      'g',  5),
 ('LENS',   'filter_thread','滤镜口径', 'mm', 6),
 ('TRIPOD', 'max_load_kg', '最大承重',  'kg', 1),
 ('TRIPOD', 'weight_kg',   '自重',      'kg', 2),
 ('TRIPOD', 'material',    '材质',      NULL, 3),
 ('TRIPOD', 'head_type',   '云台类型',  NULL, 4),
 ('LIGHT',  'power_w',     '功率',      'W',  1),
 ('LIGHT',  'color_temp_k','色温',      'K',  2),
 ('LIGHT',  'cri',         '显色指数',  NULL, 3),
 ('LIGHT',  'weight_g',    '重量',      'g',  4),
 ('LIGHT',  'power_type',  '供电方式',  NULL, 5),
 ('AUDIO',  'device_type', '类型',      NULL, 1),
 ('AUDIO',  'interface',   '接口',      NULL, 2),
 ('AUDIO',  'weight_g',    '重量',      'g',  3),
 ('AUDIO',  'battery_life','续航/供电', NULL, 4),
 ('ACCESSORY','device_type','类型',     NULL, 1),
 ('ACCESSORY','max_load_kg','最大承重', 'kg', 2),
 ('ACCESSORY','weight_kg', '自重',      'kg', 3),
 ('ACCESSORY','axis',      '轴数',      NULL, 4)
ON DUPLICATE KEY UPDATE label = VALUES(label), unit = VALUES(unit), sort_order = VALUES(sort_order);

-- ---------------------------------------------------------------- 器材目录
-- 20 个型号 × 每型号 10 台 = 200 台；已有资产编号不重复插入。
INSERT INTO equipment (asset_code, name, brand, category, model_code, status, notes)
SELECT CONCAT(m.pfx, '-', m.base + k.n),
       CONCAT(m.nm, ' #', LPAD(k.n, 2, '0')),
       m.brand, m.category, m.model_code, 'AVAILABLE', m.notes
FROM (
    SELECT 'CAM'  AS pfx, 100 AS base, '佳能 EOS R6 Mark II' AS nm, 'CANON-EOSR6M2'  AS model_code, '佳能'  AS brand, 'CAMERA' AS category, '含机身、电池、肩带；借还时核对配件。' AS notes
    UNION ALL SELECT 'CAM', 110, '索尼 A7 IV',            'SONY-A7M4',       '索尼',   'CAMERA', '含机身、电池、肩带；借还时核对配件。'
    UNION ALL SELECT 'CAM', 120, '尼康 Z6 III',           'NIKON-Z6III',     '尼康',   'CAMERA', '含机身、电池、肩带；借还时核对配件。'
    UNION ALL SELECT 'CAM', 130, '佳能 EOS R5',           'CANON-EOSR5',     '佳能',   'CAMERA', '含机身、电池、肩带；借还时核对配件。'
    UNION ALL SELECT 'CAM', 140, '松下 Lumix S5 II',      'PANASONIC-S5M2',  '松下',   'CAMERA', '含机身、电池、肩带；借还时核对配件。'
    UNION ALL SELECT 'LENS', 200, '佳能 RF 24-70mm F2.8 L','CANON-RF2470',   '佳能',   'LENS',   '含前后盖与遮光罩；归还前请清洁镜片。'
    UNION ALL SELECT 'LENS', 210, '佳能 RF 50mm F1.8',     'CANON-RF50',     '佳能',   'LENS',   '含前后盖；定焦镜头请避免磕碰。'
    UNION ALL SELECT 'LENS', 220, '索尼 FE 24-105mm F4 G', 'SONY-FE24105',   '索尼',   'LENS',   '含前后盖与遮光罩；归还前请清洁镜片。'
    UNION ALL SELECT 'LENS', 230, '索尼 FE 85mm F1.8',     'SONY-FE85',      '索尼',   'LENS',   '含前后盖；人像定焦，请使用遮光罩。'
    UNION ALL SELECT 'LENS', 240, '尼康 Z 24-70mm F4 S',   'NIKON-Z2470',    '尼康',   'LENS',   '含前后盖与遮光罩；归还前请清洁镜片。'
    UNION ALL SELECT 'LENS', 250, '松下 20-60mm F3.5-5.6', 'PANASONIC-2060', '松下',   'LENS',   '含前后盖；广角变焦，注意防尘。'
    UNION ALL SELECT 'TRI',  300, '曼富图 MT055 碳纤维三脚架','MANFROTTO-MT055','曼富图','TRIPOD', '含云台与快装板；展开后请锁紧中轴。'
    UNION ALL SELECT 'TRI',  310, '百诺 IF28 铝合金三脚架',  'BENRO-IF28',     '百诺',   'TRIPOD', '含云台与快装板；展开后请锁紧中轴。'
    UNION ALL SELECT 'TRI',  320, '思锐 A1005 旅行三脚架',   'SIRUI-A1005',    '思锐',   'TRIPOD', '含云台与收纳袋；轻量款，不建议架设重型设备。'
    UNION ALL SELECT 'LGT',  400, '神牛 SL60W 常亮灯',       'GODEX-SL60W',    '神牛',   'LIGHT',  '含灯架、电源与柔光罩；使用后请断电收纳。'
    UNION ALL SELECT 'LGT',  410, '南冠 P60C 全彩灯',        'NANLITE-P60C',   '南冠',   'LIGHT',  '含灯架、电源与柔光罩；全彩模式请勿长时间满功率运行。'
    UNION ALL SELECT 'LGT',  420, '爱图仕 120D 常亮灯',      'APUTURE-120D',   '爱图仕', 'LIGHT',  '含灯架、电源与柔光罩；高功率灯具请使用原装电源。'
    UNION ALL SELECT 'AUD',  500, 'Rode Wireless GO II 无线麦','RODE-WIGO2',    'Rode',   'AUDIO',  '含发射器、接收器与收纳盒；归还时核对配件数量。'
    UNION ALL SELECT 'AUD',  510, '森海塞尔 MKE 600 枪麦',   'SENNHEISER-MKE600','森海塞尔','AUDIO','含防风罩与支架夹；需自备 5 号电池。'
    UNION ALL SELECT 'ACC',  600, 'DJI RS 3 稳定器',         'DJI-RS3',        'DJI',    'ACCESSORY','含快装板与三脚架底座；使用前请校准。'
) m
CROSS JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
            UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8
            UNION ALL SELECT 9 UNION ALL SELECT 10) k
WHERE NOT EXISTS (
    SELECT 1 FROM equipment e WHERE e.asset_code = CONCAT(m.pfx, '-', m.base + k.n)
);

-- 状态抽样：约 10% 维修中、5% 已退役，用于演示筛选与统计。
UPDATE equipment SET status = 'MAINTENANCE'
WHERE status = 'AVAILABLE' AND asset_code IN (
    'CAM-103','CAM-112','CAM-127','CAM-141','CAM-148',
    'LENS-205','LENS-214','LENS-233','LENS-247','LENS-256','LENS-260',
    'TRI-304','TRI-317','TRI-329',
    'LGT-406','LGT-422',
    'AUD-505','AUD-513',
    'ACC-604','ACC-609');

UPDATE equipment SET status = 'RETIRED'
WHERE status IN ('AVAILABLE','MAINTENANCE') AND asset_code IN (
    'CAM-135','CAM-150',
    'LENS-219','LENS-241',
    'TRI-310','TRI-322',
    'LGT-415','LGT-430',
    'AUD-520',
    'ACC-610');

-- ---------------------------------------------------------------- 参数值
-- 同一型号的所有资产共享参数；重复执行按 (equipment_id, spec_key) 覆盖为同一值。
INSERT INTO equipment_spec (equipment_id, spec_key, spec_value)
SELECT e.id, s.spec_key, s.spec_value
FROM equipment e
JOIN (
    SELECT 'CANON-EOSR6M2' AS model_code, 'mount' AS spec_key, 'RF' AS spec_value
    UNION ALL SELECT 'CANON-EOSR6M2','sensor','全画幅 CMOS'
    UNION ALL SELECT 'CANON-EOSR6M2','megapixels','2420'
    UNION ALL SELECT 'CANON-EOSR6M2','weight_g','670'
    UNION ALL SELECT 'CANON-EOSR6M2','battery','LP-E6NH'
    UNION ALL SELECT 'SONY-A7M4','mount','E'
    UNION ALL SELECT 'SONY-A7M4','sensor','全画幅 CMOS'
    UNION ALL SELECT 'SONY-A7M4','megapixels','3300'
    UNION ALL SELECT 'SONY-A7M4','weight_g','658'
    UNION ALL SELECT 'SONY-A7M4','battery','NP-FZ100'
    UNION ALL SELECT 'NIKON-Z6III','mount','Z'
    UNION ALL SELECT 'NIKON-Z6III','sensor','全画幅 CMOS'
    UNION ALL SELECT 'NIKON-Z6III','megapixels','2450'
    UNION ALL SELECT 'NIKON-Z6III','weight_g','705'
    UNION ALL SELECT 'NIKON-Z6III','battery','EN-EL15c'
    UNION ALL SELECT 'CANON-EOSR5','mount','RF'
    UNION ALL SELECT 'CANON-EOSR5','sensor','全画幅 CMOS'
    UNION ALL SELECT 'CANON-EOSR5','megapixels','4500'
    UNION ALL SELECT 'CANON-EOSR5','weight_g','738'
    UNION ALL SELECT 'CANON-EOSR5','battery','LP-E6NH'
    UNION ALL SELECT 'PANASONIC-S5M2','mount','L'
    UNION ALL SELECT 'PANASONIC-S5M2','sensor','全画幅 CMOS'
    UNION ALL SELECT 'PANASONIC-S5M2','megapixels','2420'
    UNION ALL SELECT 'PANASONIC-S5M2','weight_g','740'
    UNION ALL SELECT 'PANASONIC-S5M2','battery','DMW-BLK22'
    UNION ALL SELECT 'CANON-RF2470','mount','RF'
    UNION ALL SELECT 'CANON-RF2470','focal_min','24'
    UNION ALL SELECT 'CANON-RF2470','focal_max','70'
    UNION ALL SELECT 'CANON-RF2470','aperture','f/2.8'
    UNION ALL SELECT 'CANON-RF2470','weight_g','900'
    UNION ALL SELECT 'CANON-RF2470','filter_thread','82'
    UNION ALL SELECT 'CANON-RF50','mount','RF'
    UNION ALL SELECT 'CANON-RF50','focal_min','50'
    UNION ALL SELECT 'CANON-RF50','focal_max','50'
    UNION ALL SELECT 'CANON-RF50','aperture','f/1.8'
    UNION ALL SELECT 'CANON-RF50','weight_g','160'
    UNION ALL SELECT 'CANON-RF50','filter_thread','43'
    UNION ALL SELECT 'SONY-FE24105','mount','E'
    UNION ALL SELECT 'SONY-FE24105','focal_min','24'
    UNION ALL SELECT 'SONY-FE24105','focal_max','105'
    UNION ALL SELECT 'SONY-FE24105','aperture','f/4'
    UNION ALL SELECT 'SONY-FE24105','weight_g','663'
    UNION ALL SELECT 'SONY-FE24105','filter_thread','77'
    UNION ALL SELECT 'SONY-FE85','mount','E'
    UNION ALL SELECT 'SONY-FE85','focal_min','85'
    UNION ALL SELECT 'SONY-FE85','focal_max','85'
    UNION ALL SELECT 'SONY-FE85','aperture','f/1.8'
    UNION ALL SELECT 'SONY-FE85','weight_g','371'
    UNION ALL SELECT 'SONY-FE85','filter_thread','67'
    UNION ALL SELECT 'NIKON-Z2470','mount','Z'
    UNION ALL SELECT 'NIKON-Z2470','focal_min','24'
    UNION ALL SELECT 'NIKON-Z2470','focal_max','70'
    UNION ALL SELECT 'NIKON-Z2470','aperture','f/4'
    UNION ALL SELECT 'NIKON-Z2470','weight_g','500'
    UNION ALL SELECT 'NIKON-Z2470','filter_thread','72'
    UNION ALL SELECT 'PANASONIC-2060','mount','L'
    UNION ALL SELECT 'PANASONIC-2060','focal_min','20'
    UNION ALL SELECT 'PANASONIC-2060','focal_max','60'
    UNION ALL SELECT 'PANASONIC-2060','aperture','f/3.5-5.6'
    UNION ALL SELECT 'PANASONIC-2060','weight_g','350'
    UNION ALL SELECT 'PANASONIC-2060','filter_thread','67'
    UNION ALL SELECT 'MANFROTTO-MT055','max_load_kg','9'
    UNION ALL SELECT 'MANFROTTO-MT055','weight_kg','2.5'
    UNION ALL SELECT 'MANFROTTO-MT055','material','碳纤维'
    UNION ALL SELECT 'MANFROTTO-MT055','head_type','球型云台'
    UNION ALL SELECT 'BENRO-IF28','max_load_kg','6'
    UNION ALL SELECT 'BENRO-IF28','weight_kg','1.8'
    UNION ALL SELECT 'BENRO-IF28','material','铝合金'
    UNION ALL SELECT 'BENRO-IF28','head_type','球型云台'
    UNION ALL SELECT 'SIRUI-A1005','max_load_kg','4'
    UNION ALL SELECT 'SIRUI-A1005','weight_kg','1.3'
    UNION ALL SELECT 'SIRUI-A1005','material','铝合金'
    UNION ALL SELECT 'SIRUI-A1005','head_type','球型云台'
    UNION ALL SELECT 'GODEX-SL60W','power_w','60'
    UNION ALL SELECT 'GODEX-SL60W','color_temp_k','5600'
    UNION ALL SELECT 'GODEX-SL60W','cri','96'
    UNION ALL SELECT 'GODEX-SL60W','weight_g','1500'
    UNION ALL SELECT 'GODEX-SL60W','power_type','电源适配器'
    UNION ALL SELECT 'NANLITE-P60C','power_w','60'
    UNION ALL SELECT 'NANLITE-P60C','color_temp_k','2700-7500'
    UNION ALL SELECT 'NANLITE-P60C','cri','95'
    UNION ALL SELECT 'NANLITE-P60C','weight_g','1200'
    UNION ALL SELECT 'NANLITE-P60C','power_type','电源适配器 / NP-F 电池'
    UNION ALL SELECT 'APUTURE-120D','power_w','120'
    UNION ALL SELECT 'APUTURE-120D','color_temp_k','5600'
    UNION ALL SELECT 'APUTURE-120D','cri','96'
    UNION ALL SELECT 'APUTURE-120D','weight_g','1600'
    UNION ALL SELECT 'APUTURE-120D','power_type','电源适配器'
    UNION ALL SELECT 'RODE-WIGO2','device_type','无线领夹麦克风'
    UNION ALL SELECT 'RODE-WIGO2','interface','USB-C / 3.5mm'
    UNION ALL SELECT 'RODE-WIGO2','weight_g','32'
    UNION ALL SELECT 'RODE-WIGO2','battery_life','约 7 小时'
    UNION ALL SELECT 'SENNHEISER-MKE600','device_type','枪式指向麦克风'
    UNION ALL SELECT 'SENNHEISER-MKE600','interface','XLR / 3.5mm'
    UNION ALL SELECT 'SENNHEISER-MKE600','weight_g','128'
    UNION ALL SELECT 'SENNHEISER-MKE600','battery_life','5 号电池供电'
    UNION ALL SELECT 'DJI-RS3','device_type','三轴稳定器'
    UNION ALL SELECT 'DJI-RS3','max_load_kg','3'
    UNION ALL SELECT 'DJI-RS3','weight_kg','1.3'
    UNION ALL SELECT 'DJI-RS3','axis','3'
) s ON s.model_code = e.model_code
ON DUPLICATE KEY UPDATE spec_value = VALUES(spec_value);
