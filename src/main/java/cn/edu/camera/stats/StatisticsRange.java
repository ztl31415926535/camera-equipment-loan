package cn.edu.camera.stats;

/** 统计页的两种时间范围：按钮文案与正文口径分开，避免 UI 简写与说明不一致。 */
public enum StatisticsRange {
    ALL_TIME("全部时间", "全部时间"),
    RECENT_30_DAYS("近 30 天", "近30天");

    private final String buttonLabel;
    private final String shortLabel;

    StatisticsRange(String buttonLabel, String shortLabel) {
        this.buttonLabel = buttonLabel;
        this.shortLabel = shortLabel;
    }

    public String buttonLabel() { return buttonLabel; }
    public String shortLabel() { return shortLabel; }
    public boolean recent() { return this == RECENT_30_DAYS; }

    public static StatisticsRange ofRecent(boolean recent) {
        return recent ? RECENT_30_DAYS : ALL_TIME;
    }
}
