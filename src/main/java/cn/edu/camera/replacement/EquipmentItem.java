package cn.edu.camera.replacement;

import cn.edu.camera.model.EquipmentStatus;

/** Small equipment view used by the replacement module without depending on member 1's branch. */
public record EquipmentItem(long id, String assetCode, String name, String modelCode,
                            EquipmentStatus status) {
    public String statusText() {
        return switch (status) {
            case AVAILABLE -> "正常";
            case MAINTENANCE -> "维修中";
            case RETIRED -> "已退役";
        };
    }

    @Override
    public String toString() {
        return assetCode + " · " + name + " · " + modelCode + " · " + statusText();
    }
}
