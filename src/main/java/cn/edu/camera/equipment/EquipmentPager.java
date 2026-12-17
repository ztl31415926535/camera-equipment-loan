package cn.edu.camera.equipment;

import java.util.List;

/** 纯内存分页计算，方便对边界条件做单元测试。 */
final class EquipmentPager {
    private EquipmentPager() {
    }

    static int pageCount(int itemCount, int pageSize) {
        requirePageSize(pageSize);
        if (itemCount <= 0) {
            return 0;
        }
        return (itemCount + pageSize - 1) / pageSize;
    }

    static int visibleRowCount(double tableHeight, double headerHeight, double rowHeight, double frameHeight) {
        if (rowHeight <= 0) {
            throw new IllegalArgumentException("rowHeight must be positive");
        }
        return Math.max(1, (int) Math.floor(
                (tableHeight - headerHeight - frameHeight) / rowHeight));
    }

    static int clampPage(int page, int pageCount) {
        if (pageCount <= 0) {
            return 0;
        }
        return Math.max(1, Math.min(page, pageCount));
    }

    static int pageOfIndex(int index, int pageSize) {
        requirePageSize(pageSize);
        if (index < 0) {
            return 0;
        }
        return index / pageSize + 1;
    }

    static <T> List<T> slice(List<T> items, int page, int pageSize) {
        requirePageSize(pageSize);
        int pages = pageCount(items.size(), pageSize);
        if (pages == 0) {
            return List.of();
        }
        int safePage = clampPage(page, pages);
        int from = (safePage - 1) * pageSize;
        int to = Math.min(from + pageSize, items.size());
        return List.copyOf(items.subList(from, to));
    }

    private static void requirePageSize(int pageSize) {
        if (pageSize <= 0) {
            throw new IllegalArgumentException("pageSize 必须大于 0");
        }
    }
}
