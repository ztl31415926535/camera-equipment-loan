package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.stats.StatisticsService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 把当前筛选结果转成 3 号饼图组件使用的统计切片。 */
public final class EquipmentStatistics {

    private EquipmentStatistics() {
    }

    public static List<StatisticsService.CategorySlice> categorySlices(List<Equipment> items) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Equipment item : items) {
            counts.merge(EquipmentService.categoryLabel(item.category()), 1L, Long::sum);
        }
        return counts.entrySet().stream()
                .map(entry -> new StatisticsService.CategorySlice(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingLong(StatisticsService.CategorySlice::count).reversed()
                        .thenComparing(StatisticsService.CategorySlice::label))
                .toList();
    }

    public static List<StatisticsService.StatusSlice> statusSlices(List<Equipment> items) {
        Map<EquipmentStatus, Long> counts = new EnumMap<>(EquipmentStatus.class);
        for (Equipment item : items) {
            counts.merge(item.status(), 1L, Long::sum);
        }
        List<StatisticsService.StatusSlice> slices = new ArrayList<>();
        for (EquipmentStatus status : EquipmentStatus.values()) {
            Long count = counts.get(status);
            if (count != null && count > 0) {
                slices.add(new StatisticsService.StatusSlice(status, count));
            }
        }
        return slices;
    }
}
