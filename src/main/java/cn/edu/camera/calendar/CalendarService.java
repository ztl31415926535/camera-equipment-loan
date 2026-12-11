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
    public List<BusySlot> busySlots(long equipmentId, LocalDate from, int days) {
        if (days <= 0) throw new IllegalArgumentException("展示天数必须为正数");
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = from.plusDays(days).atStartOfDay();
        String sql = """
                SELECT start_at, end_at, status FROM reservation
                WHERE equipment_id=? AND status IN ('APPROVED','CHECKED_OUT')
                  AND ((start_at < ? AND end_at > ?) OR (status='CHECKED_OUT' AND end_at <= CURRENT_TIMESTAMP))
                ORDER BY start_at""";
        List<BusySlot> slots = new ArrayList<>();
        try (Connection connection = Database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, equipmentId);
            statement.setTimestamp(2, Timestamp.valueOf(end));
            statement.setTimestamp(3, Timestamp.valueOf(start));
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    boolean overdue = "CHECKED_OUT".equals(result.getString("status")) && !result.getTimestamp("end_at").toLocalDateTime().isAfter(LocalDateTime.now());
                    slots.add(new BusySlot(overdue ? start : result.getTimestamp("start_at").toLocalDateTime(),
                            overdue ? end : result.getTimestamp("end_at").toLocalDateTime(),
                            ReservationStatus.valueOf(result.getString("status"))));
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("预约日历加载失败：" + ex.getMessage(), ex);
        }
        return slots;
    }
}
