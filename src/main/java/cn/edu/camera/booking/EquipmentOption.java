package cn.edu.camera.booking;

public record EquipmentOption(long id, String assetCode, String name, String model,
                              String category, String notes) {
    // Preserve callers of the original booking DTO during team integration.
    public EquipmentOption(long id, String assetCode, String name, String model) {
        this(id, assetCode, name, model, "", "");
    }
    @Override public String toString() {
        return assetCode + " · " + name + " · " + model;
    }
}
