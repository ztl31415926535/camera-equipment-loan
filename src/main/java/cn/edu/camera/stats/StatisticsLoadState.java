package cn.edu.camera.stats;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 统计页加载状态机（不依赖 JavaFX，可直接单测）：
 * 首次加载失败时没有可展示数据，只显示错误与重试；有数据后的刷新/范围切换失败保留上次成功数据并明确提示，
 * 同时把切换失败的按钮选择还原到已展示的范围，避免旧口径数据配新范围标题。
 */
public final class StatisticsLoadState {
    public enum Phase { INITIAL_LOADING, INITIAL_FAILED, READY, REFRESHING, REFRESH_FAILED, RANGE_LOADING, RANGE_FAILED }

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Phase phase = Phase.INITIAL_LOADING;
    private StatisticsRange requested = StatisticsRange.ALL_TIME;
    private StatisticsRange displayed;
    private StatisticsRange failedRange;
    private LocalDateTime lastSuccessAt;
    private String failureReason = "";

    public Phase phase() { return phase; }
    public StatisticsRange requestedRange() { return requested; }
    public StatisticsRange displayedRange() { return displayed; }
    public LocalDateTime lastSuccessAt() { return lastSuccessAt; }
    public boolean hasDisplayedData() { return displayed != null; }

    public boolean contentVisible() {
        return displayed != null && switch (phase) {
            case READY, REFRESHING, REFRESH_FAILED, RANGE_FAILED -> true;
            default -> false;
        };
    }

    public boolean loadingVisible() {
        return phase == Phase.INITIAL_LOADING || phase == Phase.RANGE_LOADING || phase == Phase.REFRESHING;
    }

    public boolean errorVisible() { return phase == Phase.INITIAL_FAILED; }
    public boolean staleVisible() { return phase == Phase.REFRESH_FAILED || phase == Phase.RANGE_FAILED; }

    public boolean controlsDisabled() {
        return phase == Phase.INITIAL_LOADING || phase == Phase.RANGE_LOADING || phase == Phase.REFRESHING;
    }

    public void beginInitial(StatisticsRange target) {
        requested = target == null ? StatisticsRange.ALL_TIME : target;
        failedRange = null;
        failureReason = "";
        phase = Phase.INITIAL_LOADING;
    }

    public void beginRefresh() {
        if (displayed == null) {
            beginInitial(requested);
            return;
        }
        requested = displayed;
        failedRange = null;
        failureReason = "";
        phase = Phase.REFRESHING;
    }

    public void beginRangeSwitch(StatisticsRange target) {
        StatisticsRange next = target == null ? StatisticsRange.ALL_TIME : target;
        if (displayed == null) {
            beginInitial(next);
            return;
        }
        requested = next;
        failedRange = null;
        failureReason = "";
        phase = Phase.RANGE_LOADING;
    }

    public void succeeded(LocalDateTime now) {
        displayed = requested == null ? StatisticsRange.ALL_TIME : requested;
        lastSuccessAt = now == null ? LocalDateTime.now() : now;
        failedRange = null;
        failureReason = "";
        phase = Phase.READY;
    }

    public void failed(String reason) {
        failureReason = reason == null || reason.isBlank() ? "未知错误" : reason.trim();
        if (phase == Phase.INITIAL_LOADING || displayed == null) {
            phase = Phase.INITIAL_FAILED;
            failedRange = null;
        } else if (phase == Phase.RANGE_LOADING) {
            failedRange = requested;
            requested = displayed;
            phase = Phase.RANGE_FAILED;
        } else {
            failedRange = displayed;
            requested = displayed;
            phase = Phase.REFRESH_FAILED;
        }
    }

    public String loadingText() {
        return switch (phase) {
            case INITIAL_LOADING, RANGE_LOADING -> "正在加载「" + requested.shortLabel() + "」统计数据…";
            case REFRESHING -> "正在刷新「" + displayed.shortLabel() + "」统计数据…";
            default -> "";
        };
    }

    public String feedbackText() {
        if (loadingVisible()) return loadingText();
        if (errorVisible()) return "统计加载失败";
        if (phase == Phase.RANGE_FAILED) return "范围切换失败，仍显示上次成功数据";
        if (phase == Phase.REFRESH_FAILED) return "刷新失败，仍显示上次成功数据";
        return "";
    }

    public boolean feedbackIsError() { return errorVisible() || staleVisible(); }

    public String errorTitle() { return "统计数据加载失败"; }

    public String errorMessage() {
        String reason = failureReason.isEmpty() ? "未返回具体原因" : failureReason;
        return "原因：" + reason + "。页面未显示任何指标、占比图或排行榜（未知不代表数据为 0）；"
                + "请检查数据库连接后点击“重新加载”。";
    }

    public String staleMessage() {
        String stamp = lastSuccessAt == null ? "" : "（上次成功加载：" + STAMP.format(lastSuccessAt) + "）";
        return switch (phase) {
            case RANGE_FAILED -> "切换到「" + label(failedRange) + "」加载失败：" + failureReason
                    + "。为避免口径混淆，当前仍显示上次成功加载的「" + label(displayed) + "」数据" + stamp + "。";
            case REFRESH_FAILED -> "刷新「" + label(displayed) + "」数据失败：" + failureReason
                    + "。当前保留上次成功加载的数据" + stamp + "，可能已过期；请稍后重试。";
            default -> "";
        };
    }

    public String staleRetryLabel() {
        if (phase == Phase.RANGE_FAILED) return "重试「" + label(failedRange) + "」";
        return "重试刷新";
    }

    /** 重试按钮作用的目标范围：范围切换失败时重试当时失败的新范围，否则重试已展示范围。 */
    public StatisticsRange retryRange() {
        if (phase == Phase.RANGE_FAILED && failedRange != null) return failedRange;
        return displayed != null ? displayed : requested;
    }

    private static String label(StatisticsRange range) {
        return range == null ? StatisticsRange.ALL_TIME.shortLabel() : range.shortLabel();
    }
}
