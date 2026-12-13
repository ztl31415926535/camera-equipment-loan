package cn.edu.camera.equipment;

/**
 * 007 的 equipment_spec_definition 行：某类别有哪些参数、如何显示。
 * 参数按类别存键值对，新增类别时只加数据，不改 equipment 表结构。
 */
public record SpecDefinition(String category, String key, String label, String unit, int sortOrder) {

    /** 编辑表单里的字段标题，例如“机身重量（g）”。 */
    public String labelWithUnit() {
        return unit == null || unit.isBlank() ? label : label + "（" + unit + "）";
    }
}
