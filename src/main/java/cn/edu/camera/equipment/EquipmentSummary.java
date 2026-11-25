package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.util.List;
import java.util.Objects;

/** 当前列表的器材数量统计，用于页面底部的汇总行。 */
public record EquipmentSummary(int total, int available, int maintenance, int retired) {

    public static EquipmentSummary of(List<Equipment> items) {
        Objects.requireNonNull(items, "items");
        int available = 0;
        int maintenance = 0;
        int retired = 0;
        for (Equipment item : items) {
            EquipmentStatus status = item.status();
            switch (status) {
                case AVAILABLE -> available++;
                case MAINTENANCE -> maintenance++;
                case RETIRED -> retired++;
            }
        }
        return new EquipmentSummary(items.size(), available, maintenance, retired);
    }

    public String description() {
        return "共 " + total + " 件 · 正常 " + available
                + " · 维修中 " + maintenance + " · 已退役 " + retired;
    }
}
