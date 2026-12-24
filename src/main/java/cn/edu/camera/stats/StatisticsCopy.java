package cn.edu.camera.stats;

import cn.edu.camera.equipment.EquipmentService;
import java.util.Locale;

/**
 * 统计页对外文案的唯一来源：指标口径、范围说明、排行类别与数字格式都在此处生成，
 * 便于无 JavaFX/无数据库的单测锁定诚实口径。
 */
public final class StatisticsCopy {
    public static final String SNAPSHOT_CAPTION = "当前库存快照";
    public static final String DEFAULT_RANKING_SCOPE = "按实际借用次数";
    public static final String EMPTY_INVENTORY = "暂无器材数据。";
    public static final String EMPTY_BORROWS = "暂无借用记录。";

    private StatisticsCopy() {}

    /** 页面说明：近30天只影响借用、故障与排行；库存指标与两张占比图始终是当前快照。 */
    public static String scopeNote(StatisticsRange range) {
        if (range == StatisticsRange.RECENT_30_DAYS) {
            return "当前口径：近30天。近30天只影响借用次数、故障次数和热门器材榜"
                    + "（借用按实际领用时间、故障按上报时间筛选）；"
                    + "器材总数、维修中数量及下方两张占比图为当前库存快照，不随范围变化。";
        }
        return "当前口径：全部时间。借用次数、故障次数和热门器材榜按全部历史记录统计；"
                + "器材总数、维修中数量及下方两张占比图为当前库存快照，不随范围变化。";
    }

    public static String metricEquipmentCaption(StatisticsRange range) {
        return "器材总数（" + SNAPSHOT_CAPTION + "）";
    }

    public static String metricBorrowsCaption(StatisticsRange range) {
        return range == StatisticsRange.RECENT_30_DAYS ? "近30天借用次数" : "累计借用次数（全部时间）";
    }

    public static String metricFaultsCaption(StatisticsRange range) {
        return range == StatisticsRange.RECENT_30_DAYS ? "近30天故障次数" : "累计故障次数（全部时间）";
    }

    public static String metricMaintenanceCaption(StatisticsRange range) {
        return "维修中数量（" + SNAPSHOT_CAPTION + "）";
    }

    public static String rankingScope(StatisticsRange range) {
        String rangeLabel = range == null ? StatisticsRange.ALL_TIME.shortLabel() : range.shortLabel();
        return rangeLabel + " · " + DEFAULT_RANKING_SCOPE;
    }

    public static String categoryTitle() {
        return "器材类别占比（" + SNAPSHOT_CAPTION + "）";
    }

    public static String statusTitle() {
        return "器材状态占比（" + SNAPSHOT_CAPTION + "）";
    }

    /** 千分位数字；演示数据的 3 次也原样显示，不夸大、不补造。 */
    public static String countText(long count) {
        return String.format(Locale.ROOT, "%,d", count);
    }

    public static String borrowTimesText(long count) {
        return countText(count) + " 次";
    }

    public static String categoryLabel(String category) {
        return EquipmentService.categoryLabel(category);
    }

    /** 型号已出现在名称中（如“神牛 AD400Pro”与“AD400Pro”）时不再重复括注。 */
    public static String distinctModel(String name, String model) {
        String n = clean(name).toLowerCase(Locale.ROOT);
        String m = clean(model);
        if (m.isEmpty()) return "";
        return n.contains(m.toLowerCase(Locale.ROOT)) ? "" : m;
    }

    public static String equipmentTitle(String name, String model) {
        String n = clean(name);
        String m = clean(model);
        if (n.isEmpty()) return m.isEmpty() ? "未命名器材" : m;
        String extra = distinctModel(n, m);
        return extra.isEmpty() ? n : n + "（" + extra + "）";
    }

    /** 排行副标题：类别必显；仅在型号不与名称重复时附型号。 */
    public static String equipmentMeta(String category, String name, String model) {
        String label = categoryLabel(category);
        String extra = distinctModel(name, model);
        return extra.isEmpty() ? label : label + " · " + extra;
    }

    /** 柱条副标题：类别 + 不重复的型号，并在无可借实体时明确标注。 */
    public static String rankingMeta(String category, String name, String model, boolean available) {
        String meta = equipmentMeta(category, name, model);
        return available ? meta : meta + " · 暂无可借";
    }

    /** 柱条 tooltip / 无障碍文本共用的详情，和明细弹窗展示的类别、次数一致。 */
    public static String rankingDetail(String category, String name, String model, long count, boolean available) {
        return equipmentTitle(name, model) + " · " + rankingMeta(category, name, model, available)
                + " · 借用 " + borrowTimesText(count);
    }

    /** 表格单元格：名称 + 去重后的型号 + 无可借提示。 */
    public static String leaderboardEquipment(String name, String model, boolean available) {
        String title = equipmentTitle(name, model);
        return available ? title : title + " · 暂无可借";
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
