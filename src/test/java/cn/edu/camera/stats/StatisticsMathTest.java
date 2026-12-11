package cn.edu.camera.stats;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StatisticsMathTest {
    @Test
    void percentClampsAndHandlesEmptyTotals() {
        assertEquals(0.0, StatisticsMath.percent(3, 0));
        assertEquals(0.0, StatisticsMath.percent(-1, 5));
        assertEquals(0.0, StatisticsMath.percent(0, 5));
        assertEquals(0.25, StatisticsMath.percent(1, 4), 1e-9);
        assertEquals(1.0, StatisticsMath.percent(5, 5), 1e-9);
        assertEquals(1.0, StatisticsMath.percent(9, 5), 1e-9);
    }

    @Test
    void shareTextFormatsOneDecimal() {
        assertEquals("0.0%", StatisticsMath.shareText(0, 0));
        assertEquals("33.3%", StatisticsMath.shareText(1, 3));
        assertEquals("100.0%", StatisticsMath.shareText(4, 4));
    }
}
