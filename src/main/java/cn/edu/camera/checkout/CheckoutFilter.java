package cn.edu.camera.checkout;

import cn.edu.camera.model.ReservationStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** 借还页的筛选项；表格与 CSV 共用同一个条件。 */
enum CheckoutFilter {
    ALL("全部", row -> true),
    PENDING("待审批", row -> row.status() == ReservationStatus.PENDING && !row.expired()),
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

    /** Status filter combined with the keyword search; blank keywords match everything. */
    boolean matches(CheckoutReservation row, String keyword) {
        return matches(row) && matchesKeyword(row, keyword);
    }

    /**
     * Case-insensitive keyword search across reservation id, student name/username,
     * asset code, equipment name/model and purpose. Whitespace separates terms and
     * every term must hit at least one field.
     */
    static boolean matchesKeyword(CheckoutReservation row, String keyword) {
        if (row == null) return false;
        String normalized = keyword == null ? "" : keyword.strip().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) return true;
        List<String> fields = new ArrayList<>();
        addField(fields, Long.toString(row.id()));
        addField(fields, "#" + row.id());
        addField(fields, row.studentName());
        addField(fields, row.studentUsername());
        addField(fields, row.assetCode());
        addField(fields, row.equipmentName());
        addField(fields, row.modelCode());
        addField(fields, row.purpose());
        for (String term : normalized.split("\\s+")) {
            boolean matched = false;
            for (String field : fields) {
                if (field.contains(term)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) return false;
        }
        return true;
    }

    private static void addField(List<String> fields, String value) {
        if (value != null) fields.add(value.toLowerCase(Locale.ROOT));
    }
}
