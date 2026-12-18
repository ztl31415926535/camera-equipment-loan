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
                null,null,null,null,null);
    }

    @Test
    void expiredApprovalMovesToFinishedButUnreturnedLoanStaysOpen() {
        var start = LocalDateTime.now().minusDays(1);
        var expired = row(1, ReservationStatus.APPROVED, start);
        var loan = row(2, ReservationStatus.CHECKED_OUT, start);
        var rows = List.of(expired, loan);
        assertEquals(false, expired.expiredAt(expired.end().minusNanos(1)));
        assertEquals(true, expired.expiredAt(expired.end()));
        assertEquals("已过期 · 未领用", expired.statusText());
        assertEquals(List.of(), matched(rows, CheckoutFilter.APPROVED));
        assertEquals(List.of(1L), matched(rows, CheckoutFilter.FINISHED));
        assertEquals(List.of(2L), matched(rows, CheckoutFilter.CHECKED_OUT));
        assertEquals(true, loan.overdue());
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
}