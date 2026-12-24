package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cn.edu.camera.model.EquipmentStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EquipmentFilterTest {
    private final List<Equipment> items = List.of(
            equipment(1, "CAM-101", "Sony A7M4", "CAMERA", "A7M4", EquipmentStatus.AVAILABLE, "", "Sony"),
            equipment(2, "CAM-102", "Canon R6", "CAMERA", "R6", EquipmentStatus.MAINTENANCE, "报修", "Canon"),
            equipment(3, "LENS-201", "Sony 24-70", "LENS", "24-70GM", EquipmentStatus.AVAILABLE, "", "Sony"),
            equipment(4, "ACC-601", "快门线", "ACCESSORY", "RC-1", EquipmentStatus.AVAILABLE, "", ""));

    @Test
    void combinesCategoryBrandAndModel() {
        List<Equipment> result = EquipmentFilter.apply(items, null, null, "CAMERA", "Sony", "A7M4");

        assertEquals(1, result.size());
        assertEquals("CAM-101", result.get(0).assetCode());
    }

    @Test
    void blankBrandIsShownAsUnregistered() {
        assertEquals(List.of("未登记"), EquipmentFilter.brands(items, "ACCESSORY"));
        assertEquals(1, EquipmentFilter.apply(items, null, null, "ACCESSORY", "未登记", null).size());
    }

    @Test
    void keywordMatchesChineseCategoryAndNotes() {
        assertEquals(2, EquipmentFilter.apply(items, "相机", null, null, null, null).size());
        assertEquals(1, EquipmentFilter.apply(items, "报修", null, null, null, null).size());
    }

    @Test
    void optionsFollowSelectedCategory() {
        assertEquals(List.of("Canon", "Sony", "未登记"), EquipmentFilter.brands(items, null));
        assertEquals(List.of("24-70GM"), EquipmentFilter.models(items, "LENS", "Sony"));
    }

    @Test
    void combinesCategoryWithSpecValues() {
        Map<Long, Map<String, String>> specs = Map.of(
                1L, Map.of("mount", "E", "focal_min", "24"),
                2L, Map.of("mount", "RF"),
                3L, Map.of("mount", "E", "focal_min", "24"));

        List<Equipment> result = EquipmentFilter.apply(items, null, null, "LENS", null, null,
                specs, Map.of("mount", "E", "focal_min", "24"));

        assertEquals(1, result.size());
        assertEquals("LENS-201", result.get(0).assetCode());
    }

    @Test
    void specFilterExcludesItemsWithoutRegisteredValue() {
        Map<Long, Map<String, String>> specs = Map.of(1L, Map.of("mount", "E"));

        assertEquals(0, EquipmentFilter.apply(items, null, null, "CAMERA", null, null,
                specs, Map.of("mount", "RF")).size());
        assertEquals(1, EquipmentFilter.apply(items, null, null, "CAMERA", null, null,
                specs, Map.of("mount", "E")).size());
    }

    @Test
    void specValuesAreDistinctAndNumericSorted() {
        Map<Long, Map<String, String>> specs = Map.of(
                1L, Map.of("focal_min", "105"),
                3L, Map.of("focal_min", "24"));

        assertEquals(List.of("24", "105"), EquipmentFilter.specValues(items, null, "focal_min", specs));
    }

    @Test
    void filtersByStatusAndCombinesWithOtherFilters() {
        assertEquals(List.of("CAM-102"), codes(EquipmentFilter.apply(
                items, null, EquipmentStatus.MAINTENANCE, null, null, null)));
        assertEquals(List.of("LENS-201"), codes(EquipmentFilter.apply(
                items, null, EquipmentStatus.AVAILABLE, "LENS", "Sony", "24-70GM")));
        assertEquals(List.of(), codes(EquipmentFilter.apply(
                items, null, EquipmentStatus.AVAILABLE, "CAMERA", "Canon", null)));
        assertEquals(List.of("CAM-101"), codes(EquipmentFilter.apply(
                items, null, EquipmentStatus.AVAILABLE, "CAMERA", "Sony", null)));
    }

    @Test
    void keywordMatchesStatusLabelAndSpecificationValue() {
        assertEquals(List.of("CAM-102"), codes(EquipmentFilter.apply(
                items, "维修中", null, null, null, null)));
        Map<Long, Map<String, String>> specs = Map.of(1L, Map.of("sensor", "全画幅"));
        assertEquals(List.of("CAM-101"), codes(EquipmentFilter.apply(
                items, "全画幅", null, null, null, null, specs, Map.of())));
    }

    private static List<String> codes(List<Equipment> result) {
        return result.stream().map(Equipment::assetCode).toList();
    }

    private static Equipment equipment(long id, String code, String name, String category,
                                       String model, EquipmentStatus status, String notes, String brand) {
        return new Equipment(id, code, name, category, model, status, notes, null, brand);
    }
}
