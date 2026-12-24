package cn.edu.camera.stats;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatisticsLoadStateTest {
    private static final LocalDateTime T1 = LocalDateTime.of(2026, 1, 2, 10, 0, 0);
    private static final LocalDateTime T2 = LocalDateTime.of(2026, 1, 2, 11, 30, 5);
    private static final LocalDateTime T3 = LocalDateTime.of(2026, 1, 2, 12, 0, 0);

    @Test
    void initialLoadingHidesUnknownMetricsAndDisablesControls() {
        var state = new StatisticsLoadState();
        assertEquals(StatisticsLoadState.Phase.INITIAL_LOADING, state.phase());
        assertFalse(state.contentVisible());
        assertTrue(state.loadingVisible());
        assertFalse(state.errorVisible());
        assertFalse(state.staleVisible());
        assertTrue(state.controlsDisabled());
        assertFalse(state.hasDisplayedData());
        assertNull(state.displayedRange());
        assertEquals(StatisticsRange.ALL_TIME, state.requestedRange());
        assertTrue(state.loadingText().contains("全部时间"));
        assertTrue(state.loadingText().contains("正在加载"));
        assertEquals(state.loadingText(), state.feedbackText());
        assertFalse(state.feedbackIsError());
        assertEquals("", state.staleMessage());
    }

    @Test
    void initialFailureShowsErrorOnlyInsteadOfZeroMetrics() {
        var state = new StatisticsLoadState();
        state.beginInitial(StatisticsRange.RECENT_30_DAYS);
        state.failed("Communications link failure");

        assertEquals(StatisticsLoadState.Phase.INITIAL_FAILED, state.phase());
        assertNull(state.displayedRange());
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.requestedRange());
        assertFalse(state.contentVisible());
        assertFalse(state.loadingVisible());
        assertTrue(state.errorVisible());
        assertFalse(state.staleVisible());
        assertFalse(state.controlsDisabled());
        assertFalse(state.hasDisplayedData());
        assertEquals("统计加载失败", state.feedbackText());
        assertTrue(state.feedbackIsError());
        assertEquals("统计数据加载失败", state.errorTitle());
        String message = state.errorMessage();
        assertTrue(message.contains("Communications link failure"));
        assertTrue(message.contains("未知不代表数据为 0"));
        assertTrue(message.contains("重新加载"));
        assertEquals("", state.staleMessage());
    }

    @Test
    void retryAfterInitialFailureShowsLoadedContentAndClearsError() {
        var state = new StatisticsLoadState();
        state.beginInitial(StatisticsRange.ALL_TIME);
        state.failed("boom");
        state.beginInitial(state.requestedRange());
        assertTrue(state.loadingVisible());
        assertFalse(state.errorVisible());
        assertTrue(state.controlsDisabled());

        state.succeeded(T1);
        assertEquals(StatisticsLoadState.Phase.READY, state.phase());
        assertTrue(state.contentVisible());
        assertFalse(state.loadingVisible());
        assertFalse(state.errorVisible());
        assertFalse(state.staleVisible());
        assertFalse(state.controlsDisabled());
        assertEquals(StatisticsRange.ALL_TIME, state.displayedRange());
        assertEquals(T1, state.lastSuccessAt());
        assertEquals("", state.feedbackText());
        assertFalse(state.feedbackIsError());
    }

    @Test
    void refreshFailureKeepsLastSuccessfulDataWithExpiredNotice() {
        var state = readyState(StatisticsRange.ALL_TIME, T1);
        state.beginRefresh();
        assertEquals(StatisticsLoadState.Phase.REFRESHING, state.phase());
        assertTrue(state.contentVisible());
        assertTrue(state.loadingVisible());
        assertTrue(state.controlsDisabled());
        assertEquals(StatisticsRange.ALL_TIME, state.displayedRange());
        assertEquals(StatisticsRange.ALL_TIME, state.requestedRange());
        assertTrue(state.feedbackText().contains("正在刷新「全部时间」"));

        state.failed("connection lost");
        assertEquals(StatisticsLoadState.Phase.REFRESH_FAILED, state.phase());
        assertTrue(state.contentVisible());
        assertFalse(state.loadingVisible());
        assertFalse(state.errorVisible());
        assertTrue(state.staleVisible());
        assertFalse(state.controlsDisabled());
        assertEquals(StatisticsRange.ALL_TIME, state.displayedRange());
        assertEquals(StatisticsRange.ALL_TIME, state.requestedRange());
        assertEquals(T1, state.lastSuccessAt());
        String stale = state.staleMessage();
        assertTrue(stale.contains("刷新「全部时间」数据失败：connection lost"));
        assertTrue(stale.contains("上次成功加载：2026-01-02 10:00:00"));
        assertTrue(stale.contains("可能已过期"));
        assertEquals("重试刷新", state.staleRetryLabel());
        assertEquals(StatisticsRange.ALL_TIME, state.retryRange());
        assertEquals("刷新失败，仍显示上次成功数据", state.feedbackText());
        assertTrue(state.feedbackIsError());
        assertEquals("", state.loadingText());

        state.beginRefresh();
        assertFalse(state.staleVisible());
        assertTrue(state.contentVisible());
        state.succeeded(T2);
        assertEquals(StatisticsLoadState.Phase.READY, state.phase());
        assertFalse(state.staleVisible());
        assertTrue(state.contentVisible());
        assertEquals(T2, state.lastSuccessAt());
        assertEquals("", state.feedbackText());
        assertFalse(state.feedbackIsError());
    }

    @Test
    void rangeSwitchFailureRevertsSelectionAndKeepsDisplayedScope() {
        var state = readyState(StatisticsRange.ALL_TIME, T1);
        state.beginRangeSwitch(StatisticsRange.RECENT_30_DAYS);
        assertEquals(StatisticsLoadState.Phase.RANGE_LOADING, state.phase());
        assertFalse(state.contentVisible());
        assertTrue(state.loadingVisible());
        assertTrue(state.controlsDisabled());
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.requestedRange());
        assertEquals(StatisticsRange.ALL_TIME, state.displayedRange());
        assertTrue(state.loadingText().contains("近30天"));

        state.failed("timeout");
        assertEquals(StatisticsLoadState.Phase.RANGE_FAILED, state.phase());
        assertEquals(StatisticsRange.ALL_TIME, state.requestedRange());
        assertEquals(StatisticsRange.ALL_TIME, state.displayedRange());
        assertTrue(state.contentVisible());
        assertFalse(state.loadingVisible());
        assertFalse(state.errorVisible());
        assertTrue(state.staleVisible());
        assertFalse(state.controlsDisabled());
        String stale = state.staleMessage();
        assertTrue(stale.contains("切换到「近30天」加载失败：timeout"));
        assertTrue(stale.contains("避免口径混淆"));
        assertTrue(stale.contains("上次成功加载的「全部时间」数据"));
        assertTrue(stale.contains("2026-01-02 10:00:00"));
        assertEquals("重试「近30天」", state.staleRetryLabel());
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.retryRange());
        assertEquals("范围切换失败，仍显示上次成功数据", state.feedbackText());
        assertTrue(state.feedbackIsError());
    }

    @Test
    void retryAfterRangeSwitchFailureLoadsFailedRangeAndClearsStaleBanner() {
        var state = readyState(StatisticsRange.ALL_TIME, T1);
        state.beginRangeSwitch(StatisticsRange.RECENT_30_DAYS);
        state.failed("still down");
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.retryRange());
        assertEquals(StatisticsRange.ALL_TIME, state.requestedRange());

        state.beginRangeSwitch(state.retryRange());
        assertEquals(StatisticsLoadState.Phase.RANGE_LOADING, state.phase());
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.requestedRange());
        assertEquals(StatisticsRange.ALL_TIME, state.displayedRange());
        assertFalse(state.contentVisible());
        state.succeeded(T2);
        assertEquals(StatisticsLoadState.Phase.READY, state.phase());
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.displayedRange());
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.requestedRange());
        assertTrue(state.contentVisible());
        assertFalse(state.staleVisible());
        assertEquals("", state.feedbackText());
        assertFalse(state.feedbackIsError());
        assertEquals(T2, state.lastSuccessAt());
    }

    @Test
    void rangeSwitchSuccessReplacesDisplayedRangeWithoutResidualWarning() {
        var state = readyState(StatisticsRange.ALL_TIME, T1);
        state.beginRangeSwitch(StatisticsRange.RECENT_30_DAYS);
        state.succeeded(T2);
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.displayedRange());
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.requestedRange());
        assertTrue(state.contentVisible());
        assertFalse(state.staleVisible());
        assertEquals("", state.feedbackText());
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.retryRange());
        assertEquals("", state.loadingText());

        state.beginRangeSwitch(StatisticsRange.ALL_TIME);
        assertFalse(state.contentVisible());
        state.succeeded(T3);
        assertEquals(StatisticsRange.ALL_TIME, state.displayedRange());
        assertEquals(T3, state.lastSuccessAt());
    }

    @Test
    void initialFailureCanRetryWithNewlySelectedRange() {
        var state = new StatisticsLoadState();
        state.beginInitial(StatisticsRange.ALL_TIME);
        state.failed("down");
        assertEquals(StatisticsRange.ALL_TIME, state.requestedRange());
        state.beginInitial(StatisticsRange.RECENT_30_DAYS);
        assertTrue(state.loadingVisible());
        assertFalse(state.errorVisible());
        state.succeeded(T1);
        assertEquals(StatisticsRange.RECENT_30_DAYS, state.displayedRange());
        assertTrue(state.contentVisible());
        assertEquals("", state.feedbackText());
    }

    @Test
    void blankFailureReasonIsStillExplicit() {
        var state = new StatisticsLoadState();
        state.beginInitial(StatisticsRange.ALL_TIME);
        state.failed("   ");
        assertTrue(state.errorMessage().contains("未知错误"));
        assertTrue(state.errorMessage().contains("未知不代表数据为 0"));
    }

    private static StatisticsLoadState readyState(StatisticsRange range, LocalDateTime at) {
        var state = new StatisticsLoadState();
        state.beginInitial(range);
        state.succeeded(at);
        assertEquals(StatisticsLoadState.Phase.READY, state.phase());
        return state;
    }
}
