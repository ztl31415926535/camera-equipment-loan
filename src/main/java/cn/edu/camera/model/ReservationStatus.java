package cn.edu.camera.model;

public enum ReservationStatus {
    PENDING, APPROVED, REJECTED, CANCELLED, CHECKED_OUT, RETURNED, REPLACEMENT_REQUIRED;

    public boolean occupiesTimeSlot() {
        return this == APPROVED || this == CHECKED_OUT;
    }

    /** Single source of user facing status text for every table and label. */
    public String label() {
        return switch (this) {
            case PENDING -> "待审批";
            case APPROVED -> "已批准";
            case REJECTED -> "已拒绝";
            case CANCELLED -> "已取消";
            case CHECKED_OUT -> "已领用";
            case RETURNED -> "已归还";
            case REPLACEMENT_REQUIRED -> "待换机";
        };
    }
}
