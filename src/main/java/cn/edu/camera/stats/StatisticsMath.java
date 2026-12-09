package cn.edu.camera.stats;

import java.util.Locale;

/** 占比计算，便于图表图例与测试复用。 */
public final class StatisticsMath {
    private StatisticsMath() {}

    public static double percent(long part, long total) {
        if (total <= 0 || part <= 0) return 0;
        return Math.min(1.0, part / (double) total);
    }

    public static String shareText(long part, long total) {
        return String.format(Locale.ROOT, "%.1f%%", percent(part, total) * 100);
    }
}
