package cn.edu.camera.equipment;

/** 一台器材的一条参数值，已按类别定义补齐中文名、单位和排序。 */
public record EquipmentSpec(String key, String label, String unit, String value, int sortOrder) {

    /** 详情窗口显示值；未登记的参数明确标注，避免空白让人误以为页面出错。 */
    public String displayValue() {
        if (value == null || value.isBlank()) {
            return "未登记";
        }
        return unit == null || unit.isBlank() ? value : value + " " + unit;
    }
}
