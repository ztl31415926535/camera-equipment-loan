package cn.edu.camera.booking;

import cn.edu.camera.model.ReservationStatus;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StudentFiltersTest {
    @Test void categoryModelAndKeywordMustAllMatch() {
        var camera = new EquipmentOption(1,"CAM-01","相机","M1","CAMERA","");
        var lens = new EquipmentOption(2,"LENS-01","镜头","M1","LENS","");
        var source = List.of(camera,lens);
        assertEquals(List.of(camera),StudentFilters.catalog(source,"CAMERA","M1"," cam-01 "));
        assertTrue(StudentFilters.catalog(source,"CAMERA","M2","").isEmpty());
        assertEquals(2,StudentFilters.catalog(source,null,null,"").size());
    }
    @Test void overdueUnreturnedRemainsCurrentAndTerminalRecordsAreHistory() {
        var past=LocalDateTime.now().minusDays(10);
        var active=new BookingRecord(1,"CAM-1","相机",past,past.plusHours(1),"活动",ReservationStatus.CHECKED_OUT,null,null);
        var done=new BookingRecord(2,"CAM-1","相机",past,past.plusHours(1),"活动",ReservationStatus.RETURNED,null,null);
        var cancelled=new BookingRecord(3,"CAM-1","相机",past,past.plusHours(1),"活动",ReservationStatus.CANCELLED,null,null);
        var source=List.of(active,done,cancelled);
        assertEquals(List.of(active),StudentFilters.bookings(source,StudentFilters.Scope.CURRENT,null,""));
        assertEquals(List.of(done,cancelled),StudentFilters.bookings(source,StudentFilters.Scope.HISTORY,null,""));
        assertEquals(List.of(cancelled),StudentFilters.bookings(source,StudentFilters.Scope.ALL,ReservationStatus.CANCELLED,"3"));
    }
}
