package cn.edu.camera.model;

public enum EquipmentStatus {
    AVAILABLE, MAINTENANCE, RETIRED;

    public String label() {
        return switch (this) {
            case AVAILABLE -> "正常";
            case MAINTENANCE -> "维修中";
            case RETIRED -> "已退役";
        };
    }
}
