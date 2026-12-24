package cn.edu.camera.stats;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatisticsCopyTest {
    @Test
    void capturesHonestScopeForBothRanges() {
        assertEquals("器材总数（当前库存快照）", StatisticsCopy.metricEquipmentCaption(StatisticsRange.ALL_TIME));
        assertEquals("器材总数（当前库存快照）", StatisticsCopy.metricEquipmentCaption(StatisticsRange.RECENT_30_DAYS));
        assertEquals("维修中数量（当前库存快照）", StatisticsCopy.metricMaintenanceCaption(StatisticsRange.ALL_TIME));
        assertEquals("维修中数量（当前库存快照）", StatisticsCopy.metricMaintenanceCaption(StatisticsRange.RECENT_30_DAYS));
        assertEquals("累计借用次数（全部时间）", StatisticsCopy.metricBorrowsCaption(StatisticsRange.ALL_TIME));
        assertEquals("近30天借用次数", StatisticsCopy.metricBorrowsCaption(StatisticsRange.RECENT_30_DAYS));
        assertEquals("累计故障次数（全部时间）", StatisticsCopy.metricFaultsCaption(StatisticsRange.ALL_TIME));
        assertEquals("近30天故障次数", StatisticsCopy.metricFaultsCaption(StatisticsRange.RECENT_30_DAYS));
        assertFalse(StatisticsCopy.metricBorrowsCaption(StatisticsRange.RECENT_30_DAYS).contains("累计"));
        assertFalse(StatisticsCopy.metricFaultsCaption(StatisticsRange.RECENT_30_DAYS).contains("累计"));
    }

    @Test
    void scopeNoteSpellsOutAffectedNumbersAndCurrentSnapshots() {
        String recent = StatisticsCopy.scopeNote(StatisticsRange.RECENT_30_DAYS);
        assertTrue(recent.contains("近30天只影响借用次数、故障次数和热门器材榜"));
        assertTrue(recent.contains("实际领用时间"));
        assertTrue(recent.contains("故障按上报时间筛选"));
        assertTrue(recent.contains("器材总数、维修中数量及下方两张占比图为当前库存快照，不随范围变化"));
        assertFalse(recent.contains("累计"));

        String all = StatisticsCopy.scopeNote(StatisticsRange.ALL_TIME);
        assertTrue(all.contains("全部时间"));
        assertTrue(all.contains("全部历史记录"));
        assertTrue(all.contains("当前库存快照"));
        assertTrue(all.contains("不随范围变化"));
        assertFalse(all.contains("近30天只影响"));
    }

    @Test
    void chartsAndRankingLabelsExposeTheirScope() {
        assertEquals("器材类别占比（当前库存快照）", StatisticsCopy.categoryTitle());
        assertEquals("器材状态占比（当前库存快照）", StatisticsCopy.statusTitle());
        assertEquals("全部时间 · 按实际借用次数", StatisticsCopy.rankingScope(StatisticsRange.ALL_TIME));
        assertEquals("近30天 · 按实际借用次数", StatisticsCopy.rankingScope(StatisticsRange.RECENT_30_DAYS));
        assertEquals("按实际借用次数", StatisticsCopy.DEFAULT_RANKING_SCOPE);
        assertEquals("当前库存快照", StatisticsCopy.SNAPSHOT_CAPTION);
    }

    @Test
    void formatsCountsWithoutChangingSmallDemoValues() {
        assertEquals("0", StatisticsCopy.countText(0));
        assertEquals("3", StatisticsCopy.countText(3));
        assertEquals("1,234", StatisticsCopy.countText(1234));
        assertEquals("3 次", StatisticsCopy.borrowTimesText(3));
        assertEquals("1,234 次", StatisticsCopy.borrowTimesText(1234));
    }

    @Test
    void deduplicatesNamesAndModelsWithoutHidingDistinctModels() {
        assertEquals("神牛 AD400Pro", StatisticsCopy.equipmentTitle("神牛 AD400Pro", "AD400Pro"));
        assertEquals("EOS R6", StatisticsCopy.equipmentTitle("EOS R6", "eos r6"));
        assertEquals("A7M4", StatisticsCopy.equipmentTitle("A7M4", "A7M4"));
        assertEquals("测试相机（TEST-SAME）", StatisticsCopy.equipmentTitle("测试相机", "TEST-SAME"));
        assertEquals("测试相机", StatisticsCopy.equipmentTitle("测试相机", "  "));
        assertEquals("A7M4", StatisticsCopy.equipmentTitle(null, "A7M4"));
        assertEquals("未命名器材", StatisticsCopy.equipmentTitle(null, null));
        assertEquals("", StatisticsCopy.distinctModel("神牛 AD400Pro", "AD400Pro"));
        assertEquals("TEST-SAME", StatisticsCopy.distinctModel("测试相机", "TEST-SAME"));
    }

    @Test
    void rankingCopyUsesTranslatedCategoryAndClearAvailability() {
        assertEquals("相机", StatisticsCopy.categoryLabel("CAMERA"));
        assertEquals("镜头", StatisticsCopy.categoryLabel("lens"));
        assertEquals("未分类", StatisticsCopy.categoryLabel(null));
        assertEquals("自定义类别", StatisticsCopy.categoryLabel(" 自定义类别 "));
        assertEquals("相机 · TEST-SAME", StatisticsCopy.equipmentMeta("CAMERA", "测试相机", "TEST-SAME"));
        assertEquals("灯光", StatisticsCopy.equipmentMeta("LIGHT", "神牛 AD400Pro", "AD400Pro"));
        assertEquals("未分类 · TEST-SAME", StatisticsCopy.equipmentMeta(null, "测试相机", "TEST-SAME"));
        assertEquals("相机 · TEST-SAME", StatisticsCopy.rankingMeta("CAMERA", "测试相机", "TEST-SAME", true));
        assertEquals("相机 · TEST-SAME · 暂无可借",
                StatisticsCopy.rankingMeta("CAMERA", "测试相机", "TEST-SAME", false));
        assertEquals("灯光 · 暂无可借", StatisticsCopy.rankingMeta("LIGHT", "神牛 AD400Pro", "AD400Pro", false));
        String detail = StatisticsCopy.rankingDetail("CAMERA", "测试相机", "TEST-SAME", 1234, true);
        assertEquals("测试相机（TEST-SAME） · 相机 · TEST-SAME · 借用 1,234 次", detail);
        String deduped = StatisticsCopy.rankingDetail("LIGHT", "神牛 AD400Pro", "AD400Pro", 3, false);
        assertTrue(deduped.contains("灯光 · 暂无可借 · 借用 3 次"));
        assertFalse(deduped.contains("（AD400Pro）"));
        assertEquals(1, occurrences(deduped, "AD400Pro"));
        assertEquals("测试相机（TEST-SAME）", StatisticsCopy.leaderboardEquipment("测试相机", "TEST-SAME", true));
        assertEquals("测试相机（TEST-SAME） · 暂无可借",
                StatisticsCopy.leaderboardEquipment("测试相机", "TEST-SAME", false));
    }

    private static int occurrences(String text, String token) {
        int count = 0;
        for (int at = text.indexOf(token); at >= 0; at = text.indexOf(token, at + token.length())) count++;
        return count;
    }
}
