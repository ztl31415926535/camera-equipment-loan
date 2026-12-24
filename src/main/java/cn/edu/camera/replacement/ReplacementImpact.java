package cn.edu.camera.replacement;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Pure, testable recount of the reservations touched by a fault confirmation. */
public record ReplacementImpact(int waiting, int approved, int pending, int checkedOut, int overdue) {
    public ReplacementImpact {
        if (waiting < 0 || approved < 0 || pending < 0 || checkedOut < 0 || overdue < 0 || overdue > checkedOut) {
            throw new IllegalArgumentException("受影响预约数量无效。");
        }
    }

    public static ReplacementImpact of(List<AffectedReservation> affected, LocalDateTime now) {
        Objects.requireNonNull(affected, "affected");
        Objects.requireNonNull(now, "now");
        int waiting = 0;
        int approved = 0;
        int pending = 0;
        int checkedOut = 0;
        int overdue = 0;
        for (AffectedReservation row : affected) {
            switch (row.status()) {
                case REPLACEMENT_REQUIRED -> waiting++;
                case APPROVED -> approved++;
                case PENDING -> pending++;
                case CHECKED_OUT -> {
                    checkedOut++;
                    if (row.overdueAt(now)) overdue++;
                }
                default -> { }
            }
        }
        return new ReplacementImpact(waiting, approved, pending, checkedOut, overdue);
    }

    public int total() { return waiting + approved + pending + checkedOut; }
    public boolean hasCheckedOut() { return checkedOut > 0; }

    /** The shared wording used by both the confirmation dialog and the receipt. */
    public String checkedOutLine() {
        if (checkedOut == 0) return "";
        return "已领用需先归还 " + checkedOut + " 条（其中逾期 " + overdue + " 条）";
    }

    public String summary() {
        if (total() == 0) return "暂无受影响的预约";
        List<String> parts = new ArrayList<>();
        parts.add("受影响 " + total() + " 条");
        if (waiting > 0) parts.add("待换机 " + waiting + " 条");
        if (approved > 0) parts.add("已批准 " + approved + " 条");
        if (pending > 0) parts.add("待审批 " + pending + " 条");
        if (checkedOut > 0) parts.add(checkedOutLine());
        return String.join(" · ", parts);
    }
}