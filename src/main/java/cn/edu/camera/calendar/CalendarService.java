package cn.edu.camera.calendar;

import cn.edu.camera.common.Database;
import cn.edu.camera.model.ReservationStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 查询指定器材在日期范围内的占用时段，供预约日历使用。 */
public class CalendarService {
    /** slots includes every actual busy interval; overdue is the subset blocking new bookings. */
    public record CalendarAvailability(List<BusySlot> slots, List<BusySlot> overdue) {
        public CalendarAvailability {
            slots = List.copyOf(slots);
            overdue = List.copyOf(overdue);
        }
    }

    public List<BusySlot> busySlots(long equipmentId, LocalDate from, int days) {
        return availability(equipmentId, from, days).slots();
    }

    public CalendarAvailability availability(long equipmentId, LocalDate from, int days) {
        if (days <= 0) throw new IllegalArgumentException("展示天数必须为正数");
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = from.plusDays(days).atStartOfDay();
        LocalDateTime now = LocalDateTime.now();
        String sql = """
                SELECT start_at, end_at, status FROM reservation
                WHERE equipment_id=? AND status IN ('APPROVED','CHECKED_OUT')
                  AND ((start_at < ? AND end_at > ?) OR (status='CHECKED_OUT' AND end_at <= ?))
                ORDER BY start_at""";
        List<BusySlot> slots = new ArrayList<>();
        try (Connection connection = Database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, equipmentId);
            statement.setTimestamp(2, Timestamp.valueOf(end));
            statement.setTimestamp(3, Timestamp.valueOf(start));
            statement.setTimestamp(4, Timestamp.valueOf(now));
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    slots.add(new BusySlot(result.getTimestamp("start_at").toLocalDateTime(),
                            result.getTimestamp("end_at").toLocalDateTime(),
                            ReservationStatus.valueOf(result.getString("status"))));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("预约日历加载失败：" + ex.getMessage(), ex);
        }
        return new CalendarAvailability(slots, overdueSlots(slots, now));
    }

    /** Pure helper so the overdue rule can be tested without a database. */
    public static List<BusySlot> overdueSlots(List<BusySlot> slots, LocalDateTime now) {
        return slots.stream().filter(slot -> slot.status() == ReservationStatus.CHECKED_OUT
                && !slot.end().isAfter(now)).toList();
    }
}
