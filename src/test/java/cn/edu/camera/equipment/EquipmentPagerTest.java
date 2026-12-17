package cn.edu.camera.equipment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class EquipmentPagerTest {
    private final List<Integer> items = IntStream.rangeClosed(1, 15).boxed().toList();

    @Test
    void pageCountHandlesEmptyAndExactMultiples() {
        assertEquals(0, EquipmentPager.pageCount(0, 7));
        assertEquals(1, EquipmentPager.pageCount(7, 7));
        assertEquals(3, EquipmentPager.pageCount(15, 7));
    }

    @Test
    void clampKeepsPageInsideRange() {
        assertEquals(0, EquipmentPager.clampPage(1, 0));
        assertEquals(1, EquipmentPager.clampPage(-3, 3));
        assertEquals(3, EquipmentPager.clampPage(99, 3));
    }

    @Test
    void sliceReturnsSevenItemsAndLastPageRemainder() {
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7), EquipmentPager.slice(items, 1, 7));
        assertEquals(List.of(8, 9, 10, 11, 12, 13, 14), EquipmentPager.slice(items, 2, 7));
        assertEquals(List.of(15), EquipmentPager.slice(items, 3, 7));
        assertTrue(EquipmentPager.slice(List.of(), 1, 7).isEmpty());
    }

    @Test
    void pageOfIndexMapsFirstAndSeventhItem() {
        assertEquals(1, EquipmentPager.pageOfIndex(0, 7));
        assertEquals(1, EquipmentPager.pageOfIndex(6, 7));
        assertEquals(2, EquipmentPager.pageOfIndex(7, 7));
        assertEquals(0, EquipmentPager.pageOfIndex(-1, 7));
    }

    @Test
    void visibleRowCountFollowsAvailableTableHeight() {
        assertEquals(7, EquipmentPager.visibleRowCount(36 + 7 * 34 + 2, 36, 34, 2));
        assertEquals(20, EquipmentPager.visibleRowCount(36 + 20 * 34 + 2, 36, 34, 2));
        assertEquals(1, EquipmentPager.visibleRowCount(24, 36, 34, 2));
    }

    @Test
    void rejectsInvalidPageSize() {
        assertThrows(IllegalArgumentException.class, () -> EquipmentPager.pageCount(1, 0));
        assertThrows(IllegalArgumentException.class, () -> EquipmentPager.slice(items, 1, 0));
    }
}
