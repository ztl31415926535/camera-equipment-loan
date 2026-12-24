package cn.edu.camera.replacement;

import cn.edu.camera.model.ReservationStatus;
import cn.edu.camera.replacement.ReplacementController.ImpactFilter;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ReplacementImpactTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 24, 12, 0);

    @Test
    void countsMixedStatusesAndDoesNotCallTheEndBoundaryOverdue() {
        List<AffectedReservation> rows = List.of(
                row(1, ReservationStatus.CHECKED_OUT, NOW.plusHours(1)),
                row(2, ReservationStatus.CHECKED_OUT, NOW.minusSeconds(1)),
                row(3, ReservationStatus.CHECKED_OUT, NOW),
                row(4, ReservationStatus.APPROVED, NOW.plusHours(2)),
                row(5, ReservationStatus.PENDING, NOW.plusHours(3)),
                row(6, ReservationStatus.REPLACEMENT_REQUIRED, NOW.plusHours(4)),
                row(7, ReservationStatus.RETURNED, NOW.minusHours(1)));

        ReplacementImpact impact = ReplacementImpact.of(rows, NOW);

        assertEquals(new ReplacementImpact(1, 1, 1, 3, 1), impact);
        assertEquals(6, impact.total());
        assertTrue(impact.hasCheckedOut());
        assertEquals("已领用需先归还 3 条（其中逾期 1 条）", impact.checkedOutLine());
        assertEquals("受影响 6 条 · 待换机 1 条 · 已批准 1 条 · 待审批 1 条 "
                + "· 已领用需先归还 3 条（其中逾期 1 条）", impact.summary());
        assertFalse(rows.get(2).overdueAt(NOW));
        assertTrue(rows.get(1).overdueAt(NOW));
    }

    @Test
    void confirmationRecountsApprovedRowsAsWaitingInsteadOfKeepingTheOldSummary() {
        List<AffectedReservation> before = List.of(
                row(1, ReservationStatus.APPROVED, NOW.plusHours(2)),
                row(2, ReservationStatus.PENDING, NOW.plusHours(3)),
                row(3, ReservationStatus.CHECKED_OUT, NOW.minusHours(1)));
        assertEquals("受影响 3 条 · 已批准 1 条 · 待审批 1 条 · 已领用需先归还 1 条（其中逾期 1 条）",
                ReplacementImpact.of(before, NOW).summary());

        List<AffectedReservation> after = List.of(
                row(1, ReservationStatus.REPLACEMENT_REQUIRED, NOW.plusHours(2)),
                row(2, ReservationStatus.PENDING, NOW.plusHours(3)),
                row(3, ReservationStatus.CHECKED_OUT, NOW.minusHours(1)));
        ReplacementImpact impact = ReplacementImpact.of(after, NOW);

        assertEquals(new ReplacementImpact(1, 0, 1, 1, 1), impact);
        assertEquals("受影响 3 条 · 待换机 1 条 · 待审批 1 条 · 已领用需先归还 1 条（其中逾期 1 条）",
                impact.summary());
        assertFalse(impact.summary().contains("已批准"));
        assertFalse(impact.summary().contains("未批准"));
    }

    @Test
    void emptyImpactHasNoReturnWarning() {
        ReplacementImpact impact = ReplacementImpact.of(List.of(), NOW);
        assertEquals(0, impact.total());
        assertFalse(impact.hasCheckedOut());
        assertEquals("", impact.checkedOutLine());
        assertEquals("暂无受影响的预约", impact.summary());
        assertThrows(IllegalArgumentException.class, () -> new ReplacementImpact(0, 0, 0, 1, 2));
    }

    @Test
    void statusTextAndFiltersBothDistinguishCheckedOutAndOverdue() {
        var overdue = row(1, ReservationStatus.CHECKED_OUT, NOW.minusMinutes(1));
        var notYetOverdue = row(2, ReservationStatus.CHECKED_OUT, NOW.plusMinutes(1));
        var waiting = row(3, ReservationStatus.REPLACEMENT_REQUIRED, NOW.plusHours(1));
        assertEquals("已领用 · 已逾期", overdue.statusText(NOW));
        assertEquals("已领用 · 待归还", notYetOverdue.statusText(NOW));
        assertEquals("待换机", waiting.statusText(NOW));
        assertTrue(ImpactFilter.CHECKED_OUT.includes(overdue));
        assertTrue(ImpactFilter.CHECKED_OUT.includes(notYetOverdue));
        assertFalse(ImpactFilter.CHECKED_OUT.includes(waiting));
        assertTrue(ImpactFilter.WAITING.includes(waiting));
        assertFalse(ImpactFilter.APPROVED.includes(waiting));
        assertTrue(ImpactFilter.APPROVED.includes(
                row(4, ReservationStatus.APPROVED, NOW.plusHours(1))));
        assertTrue(ImpactFilter.PENDING.includes(
                row(5, ReservationStatus.PENDING, NOW.plusHours(1))));
        assertTrue(ImpactFilter.ALL.includes(overdue));
        assertTrue(ImpactFilter.ALL.includes(waiting));
    }

    @Test
    void receiptKeepsLegacyCountsAndBuildsTheReturnLine() {
        var legacy = new ReplacementService.FaultReceipt(1, 2);
        assertEquals(0, legacy.checkedOutAffected());
        assertEquals(0, legacy.overdueAffected());
        assertEquals("", legacy.checkedOutLine());
        var receipt = new ReplacementService.FaultReceipt(1, 2, 3, 2);
        assertEquals("已领用需先归还 3 条（其中逾期 2 条）", receipt.checkedOutLine());
        assertEquals(2, receipt.overdueAffected());
    }

    private static AffectedReservation row(long id, ReservationStatus status, LocalDateTime end) {
        return new AffectedReservation(id, 9, "测试学生", 1, "CAM-01", "测试相机", "MODEL-A",
                end.minusHours(2), end, "测试用途", status);
    }
}
