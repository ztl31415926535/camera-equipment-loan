package cn.edu.camera.checkout;

import cn.edu.camera.model.ReservationStatus;
import java.util.function.Predicate;

/** 借还页的筛选项；表格与 CSV 共用同一个条件。 */
enum CheckoutFilter {
    ALL("全部", row -> true),
    PENDING("待审批", row -> row.status() == ReservationStatus.PENDING),
    APPROVED("已批准", CheckoutReservation::awaitingPickup),
    CHECKED_OUT("已领用", row -> row.status() == ReservationStatus.CHECKED_OUT),
    REPLACEMENT("待换机", row -> row.status() == ReservationStatus.REPLACEMENT_REQUIRED),
    FINISHED("已结束", row -> row.expired() || row.status() == ReservationStatus.RETURNED
            || row.status() == ReservationStatus.REJECTED
            || row.status() == ReservationStatus.CANCELLED);

    final String label;
    private final Predicate<CheckoutReservation> predicate;

    CheckoutFilter(String label, Predicate<CheckoutReservation> predicate) {
        this.label = label;
        this.predicate = predicate;
    }

    boolean matches(CheckoutReservation row) {
        return predicate.test(row);
    }
}
