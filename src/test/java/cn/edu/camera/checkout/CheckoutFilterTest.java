package cn.edu.camera.checkout;

import cn.edu.camera.model.EquipmentStatus;
import cn.edu.camera.model.ReservationStatus;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CheckoutFilterTest {
    private static CheckoutReservation row(long id,ReservationStatus status) {
        return row(id,status,LocalDateTime.now().plusDays(1));
    }

    private static CheckoutReservation row(long id,ReservationStatus status,LocalDateTime time) {
        return new CheckoutReservation(id,2,"学生",3,"CAM-01","相机","CAMERA",
                EquipmentStatus.AVAILABLE,time,time.plusHours(2),"拍摄",status,
                null,null,null,null,null,null,false,false);
    }

    @Test
    void expiredApprovalMovesToFinishedButUnreturnedLoanStaysOpen() {
        var start = LocalDateTime.now().minusDays(1);
        var expired = row(1, ReservationStatus.APPROVED, start);
        var loan = row(2, ReservationStatus.CHECKED_OUT, start);
        var expiredPending = row(3, ReservationStatus.PENDING, start);
        var rows = List.of(expired, loan, expiredPending);
        assertEquals(false, expired.expiredAt(expired.end().minusNanos(1)));
        assertEquals(true, expired.expiredAt(expired.end()));
        assertEquals("已过期 · 未领用", expired.statusText());
        assertEquals("已过期 · 未审批", expiredPending.statusText());
        assertEquals(false, expiredPending.awaitingPickup());
        assertEquals(List.of(), matched(rows, CheckoutFilter.APPROVED));
        assertEquals(List.of(), matched(rows, CheckoutFilter.PENDING));
        assertEquals(List.of(1L, 3L), matched(rows, CheckoutFilter.FINISHED));
        assertEquals(List.of(2L), matched(rows, CheckoutFilter.CHECKED_OUT));
        assertEquals(true, loan.overdue());
        assertEquals("已逾期未还", loan.statusText());
    }

    @Test
    void eachFilterMatchesItsStatusesInSourceOrder() {
        var rows=Arrays.stream(ReservationStatus.values()).map(s -> row(s.ordinal()+1L,s)).toList();
        assertEquals(List.of(1L),matched(rows,CheckoutFilter.PENDING));
        assertEquals(List.of(2L),matched(rows,CheckoutFilter.APPROVED));
        assertEquals(List.of(5L),matched(rows,CheckoutFilter.CHECKED_OUT));
        assertEquals(List.of(7L),matched(rows,CheckoutFilter.REPLACEMENT));
        assertEquals(List.of(3L,4L,6L),matched(rows,CheckoutFilter.FINISHED));
        assertEquals(List.of(1L,2L,3L,4L,5L,6L,7L),matched(rows,CheckoutFilter.ALL));
        assertEquals(List.of("全部","待审批","已批准","已领用","待换机","已结束"),
                Arrays.stream(CheckoutFilter.values()).map(f -> f.label).toList());
    }

    private static List<Long> matched(List<CheckoutReservation> rows,CheckoutFilter filter) {
        return rows.stream().filter(filter::matches).map(CheckoutReservation::id).toList();
    }

    @Test
    void exportedRowsAreExactlyTheFilteredRows(@TempDir Path dir) throws Exception {
        List<CheckoutReservation> rows=List.of(row(8,ReservationStatus.CHECKED_OUT),
                row(2,ReservationStatus.APPROVED),row(5,ReservationStatus.PENDING),
                row(3,ReservationStatus.APPROVED),row(9,ReservationStatus.RETURNED));
        Path file=dir.resolve("approved.csv");
        ReservationCsv.write(file,rows.stream().filter(CheckoutFilter.APPROVED::matches).toList());
        List<String> lines=Files.readAllLines(file,StandardCharsets.UTF_8);
        assertEquals(List.of("2","3"),lines.stream().skip(1)
                .map(line -> line.substring(0,line.indexOf(','))).toList());
    }

    @Test
    void keywordSearchCoversIdStudentEquipmentModelPurposeAndCombinesWithStatus() {
        var time = LocalDateTime.now().plusDays(2);
        var row = new CheckoutReservation(391, 2, "张三", 3, "CAM-07", "Alpha 7 IV", "ILCE-7M4",
                EquipmentStatus.AVAILABLE, time, time.plusHours(2), "Campus Promo 短片",
                ReservationStatus.APPROVED, null, null, null, null, null, "Student_Zhang", false, false);
        for (String keyword : List.of("391", "#391", "张三", "student_zhang", "cam-07",
                "alpha", "ilce-7m4", "campus", "promo", "短片", "  张三   短片 ", "CAM-07 promo")) {
            assertEquals(true, CheckoutFilter.matchesKeyword(row, keyword), keyword);
        }
        for (String keyword : List.of("392", "李四", "campus 其他", "CAM-08", "不存在")) {
            assertEquals(false, CheckoutFilter.matchesKeyword(row, keyword), keyword);
        }
        assertEquals(true, CheckoutFilter.matchesKeyword(row, "  "));
        assertEquals(true, CheckoutFilter.matchesKeyword(row, null));
        assertEquals(false, CheckoutFilter.matchesKeyword(null, ""));
        assertEquals(true, CheckoutFilter.APPROVED.matches(row, "张三 promo"));
        assertEquals(false, CheckoutFilter.PENDING.matches(row, "张三 promo"));
        assertEquals(false, CheckoutFilter.ALL.matches(row, "不存在"));
    }

    @Test
    void searchedFinishedOnlyContainsExpiredNotOverdueLoans() {
        var start = LocalDateTime.now().minusDays(2);
        var expiredPending = new CheckoutReservation(41, 2, "张三", 3, "CAM-07", "相机", "",
                EquipmentStatus.AVAILABLE, start, start.plusHours(2), "短片拍摄",
                ReservationStatus.PENDING, null, null, null, null, null, "zhang", false, false);
        var overdueLoan = new CheckoutReservation(42, 2, "张三", 3, "CAM-07", "相机", "",
                EquipmentStatus.AVAILABLE, start, start.plusHours(2), "短片拍摄",
                ReservationStatus.CHECKED_OUT, null, null, null, null, null, "zhang", false, false);
        assertEquals(true, CheckoutFilter.FINISHED.matches(expiredPending, "短片"));
        assertEquals(false, CheckoutFilter.PENDING.matches(expiredPending, "短片"));
        assertEquals(true, CheckoutFilter.CHECKED_OUT.matches(overdueLoan, "#42"));
        assertEquals(false, CheckoutFilter.FINISHED.matches(overdueLoan, "#42"));
    }
}
