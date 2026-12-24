package cn.edu.camera.booking;

import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** UI selection rules, independent of JavaFX and database connections. */
public final class StudentFilters {
    private StudentFilters() {}
    public enum Scope {
        CURRENT("当前预约"), HISTORY("历史记录"), ALL("全部记录");
        private final String label;
        Scope(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public static boolean current(ReservationStatus status) {
        return switch (status) {
            case PENDING, APPROVED, CHECKED_OUT, REPLACEMENT_REQUIRED -> true;
            case CANCELLED, REJECTED, RETURNED -> false;
        };
    }

    /** Expired PENDING/APPROVED rows belong to history, while an overdue CHECKED_OUT loan stays current. */
    public static boolean current(BookingRecord booking, LocalDateTime now) {
        return booking.currentAt(now);
    }

    public static List<EquipmentOption> catalog(List<EquipmentOption> source, String category,
                                               String model, String keyword) {
        return catalog(source, category, null, model, keyword);
    }
    public static List<EquipmentOption> catalog(List<EquipmentOption> source, String category, String brand, String model, String keyword) {
        return source.stream().filter(e -> brand == null || Objects.equals(brand, e.brandLabel())).filter(e -> category == null || Objects.equals(category, e.category()))
                .filter(e -> model == null || Objects.equals(model, e.model()))
                .filter(e -> contains(e.assetCode() + " " + e.name() + " " + e.model(), keyword)).toList();
    }

    public static List<BookingRecord> bookings(List<BookingRecord> source, Scope scope,
                                               ReservationStatus status, String keyword) {
        return bookings(source, scope, status, keyword, LocalDateTime.now());
    }

    public static List<BookingRecord> bookings(List<BookingRecord> source, Scope scope,
                                               ReservationStatus status, String keyword, LocalDateTime now) {
        return source.stream().filter(b -> scope == Scope.ALL
                        || current(b, now) == (scope == Scope.CURRENT))
                .filter(b -> status == null || b.status() == status)
                .filter(b -> contains(b.id() + " " + b.assetCode() + " " + b.equipmentName() + " " + b.purpose(), keyword))
                .toList();
    }

    private static boolean contains(String text, String keyword) {
        return keyword == null || text.toLowerCase(Locale.ROOT).contains(keyword.strip().toLowerCase(Locale.ROOT));
    }
}
