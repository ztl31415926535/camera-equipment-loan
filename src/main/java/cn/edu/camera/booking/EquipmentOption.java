package cn.edu.camera.booking;

public record EquipmentOption(long id, String assetCode, String name, String model) {
    @Override public String toString() {
        return assetCode + " · " + name + " · " + model;
    }
}
