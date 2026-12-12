package cn.edu.camera.booking;

public record EquipmentOption(long id, String assetCode, String name, String model,
                              String category, String notes, String brand) {
    // Preserve callers of the original booking DTO during team integration.
    public EquipmentOption(long id, String assetCode, String name, String model) {
        this(id, assetCode, name, model, "", "", "");
    }
    public EquipmentOption(long id, String assetCode, String name, String model, String category, String notes) { this(id,assetCode,name,model,category,notes,""); }
    public String brandLabel() { return brand == null || brand.isBlank() ? "未登记" : brand; }
    @Override public String toString() {
        return assetCode + " · " + name + " · " + model;
    }
}
