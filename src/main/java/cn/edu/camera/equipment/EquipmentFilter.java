package cn.edu.camera.equipment;

import cn.edu.camera.model.EquipmentStatus;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 器材管理的筛选规则。纯内存函数，便于单元测试，也让下拉联动和表格过滤共用同一套条件。
 * 类别、品牌、型号为 null 表示“全部”，关键词为空表示不限制。
 */
public final class EquipmentFilter {

    private EquipmentFilter() {
    }

    public static List<Equipment> apply(List<Equipment> source, String keyword, EquipmentStatus status,
                                        String category, String brand, String model) {
        return apply(source, keyword, status, category, brand, model, Map.of(), Map.of());
    }

    /**
     * 在基础条件上叠加分类参数，例如镜头卡口、焦段，三脚架承重。
     * 参数为空或为 null 表示不限制；选择了参数但器材没有登记该参数时视为不匹配。
     */
    public static List<Equipment> apply(List<Equipment> source, String keyword, EquipmentStatus status,
                                        String category, String brand, String model,
                                        Map<Long, Map<String, String>> specsByEquipment,
                                        Map<String, String> specFilters) {
        String normalizedKeyword = keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
        Map<Long, Map<String, String>> values = specsByEquipment == null ? Map.of() : specsByEquipment;
        Map<String, String> selectedSpecs = specFilters == null ? Map.of() : specFilters;
        return source.stream()
                .filter(item -> status == null || item.status() == status)
                .filter(item -> category == null || Objects.equals(category, item.category()))
                .filter(item -> brand == null || Objects.equals(brand, EquipmentService.brandLabel(item.brand())))
                .filter(item -> model == null || Objects.equals(model, item.modelCode()))
                .filter(item -> matchesSpecs(values.get(item.id()), selectedSpecs))
                .filter(item -> normalizedKeyword.isEmpty() || searchText(item, values.get(item.id())).contains(normalizedKeyword))
                .toList();
    }

    /** 某类别下某个参数的候选取值；空值不进入下拉，按数值优先排序。 */
    public static List<String> specValues(List<Equipment> source, String category, String key,
                                          Map<Long, Map<String, String>> specsByEquipment) {
        Map<Long, Map<String, String>> values = specsByEquipment == null ? Map.of() : specsByEquipment;
        return source.stream()
                .filter(item -> category == null || Objects.equals(category, item.category()))
                .map(item -> values.getOrDefault(item.id(), Map.of()).get(key))
                .filter(value -> value != null && !value.isBlank())
                .distinct()
                .sorted(EquipmentFilter::compareSpecValues)
                .toList();
    }

    private static boolean matchesSpecs(Map<String, String> values, Map<String, String> filters) {
        if (filters.isEmpty()) {
            return true;
        }
        if (values == null) {
            return false;
        }
        for (Map.Entry<String, String> filter : filters.entrySet()) {
            String selected = filter.getValue();
            if (selected == null || selected.isBlank()) {
                continue;
            }
            if (!Objects.equals(selected, values.get(filter.getKey()))) {
                return false;
            }
        }
        return true;
    }

    private static int compareSpecValues(String left, String right) {
        try {
            return new BigDecimal(left).compareTo(new BigDecimal(right));
        } catch (NumberFormatException ignored) {
            return left.compareTo(right);
        }
    }

    /** 类别下拉：已知类别按业务顺序，未知类别排在后面。 */
    public static List<String> categories(List<Equipment> source) {
        List<String> known = new ArrayList<>(EquipmentService.categoryCodes());
        return source.stream()
                .map(Equipment::category)
                .filter(Objects::nonNull)
                .distinct()
                .sorted(Comparator.comparingInt((String code) -> {
                    int index = known.indexOf(code);
                    return index < 0 ? Integer.MAX_VALUE : index;
                }).thenComparing(Comparator.naturalOrder()))
                .toList();
    }

    /** 品牌下拉随类别联动；空白品牌统一显示为“未登记”。 */
    public static List<String> brands(List<Equipment> source, String category) {
        return source.stream()
                .filter(item -> category == null || Objects.equals(category, item.category()))
                .map(item -> EquipmentService.brandLabel(item.brand()))
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    /** 型号下拉随类别、品牌联动。 */
    public static List<String> models(List<Equipment> source, String category, String brand) {
        return source.stream()
                .filter(item -> category == null || Objects.equals(category, item.category()))
                .filter(item -> brand == null
                        || Objects.equals(brand, EquipmentService.brandLabel(item.brand())))
                .map(Equipment::modelCode)
                .filter(Objects::nonNull)
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    /**
     * 关键字检索覆盖基础字段、状态中文标签和该器材已登记的技术参数值。
     * 状态筛选下拉与关键字使用同一套中文标签，所以输入“维修中”也能找到维修中的器材。
     */
    private static String searchText(Equipment item, Map<String, String> specs) {
        StringBuilder text = new StringBuilder()
                .append(item.assetCode()).append(' ')
                .append(item.name()).append(' ')
                .append(EquipmentService.brandLabel(item.brand())).append(' ')
                .append(EquipmentService.categoryLabel(item.category())).append(' ')
                .append(item.modelCode()).append(' ')
                .append(EquipmentService.statusLabel(item.status())).append(' ')
                .append(item.notes());
        if (specs != null) {
            for (String value : specs.values()) {
                if (value != null && !value.isBlank()) {
                    text.append(' ').append(value);
                }
            }
        }
        return text.toString().toLowerCase(Locale.ROOT);
    }
}
