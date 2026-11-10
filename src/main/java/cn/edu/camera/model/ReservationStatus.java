package cn.edu.camera.model;

public enum ReservationStatus {
    PENDING, APPROVED, REJECTED, CANCELLED, CHECKED_OUT, RETURNED, REPLACEMENT_REQUIRED;

    public boolean occupiesTimeSlot() {
        return this == APPROVED || this == CHECKED_OUT;
    }
}
