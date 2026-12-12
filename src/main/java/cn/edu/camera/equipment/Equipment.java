package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 1 号模块的器材只读视图对象，字段与 equipment 表一一对应。
 * 改动本文件只影响器材管理页面，其他模块通过各自 Repository 读取数据库。
 */
public record Equipment(
        long id,
        String assetCode,
        String name,
        String category,
        String modelCode,
        EquipmentStatus status,
        String notes,
        LocalDateTime createdAt, String brand) {

    public Equipment(long id,String assetCode,String name,String category,String modelCode,EquipmentStatus status,String notes,LocalDateTime createdAt) { this(id,assetCode,name,category,modelCode,status,notes,createdAt,""); }
    public Equipment {
        Objects.requireNonNull(assetCode, "assetCode");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(modelCode, "modelCode");
        Objects.requireNonNull(status, "status");
        notes = notes == null ? "" : notes;
    }
}
