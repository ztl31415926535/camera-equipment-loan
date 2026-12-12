package cn.edu.camera.booking;
import cn.edu.camera.TestDatabase;
import cn.edu.camera.equipment.*;
import cn.edu.camera.model.EquipmentStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;
@EnabledIfSystemProperty(named="mysqlIntegration",matches="true")
class BrandIntegrationTest {
 @Test void brandSurvivesCreateEditAndFilters() throws Exception {
  try(var db=new TestDatabase()) {
   var admin=new EquipmentService(new EquipmentRepository("admin_demo",db::open));
   long id=admin.create("BRAND-01","相机","CAMERA","M1",EquipmentStatus.AVAILABLE,"","品牌甲");
   var student=new BookingService("student_demo",db::open);
   assertEquals(1,StudentFilters.catalog(student.loadCatalog(),"CAMERA","品牌甲","M1","").size());
   admin.update(id,"BRAND-01","相机","CAMERA","M2",EquipmentStatus.AVAILABLE,"","品牌乙");
   assertTrue(StudentFilters.catalog(student.loadCatalog(),"CAMERA","品牌甲",null,"").isEmpty());
   admin.update(id,"BRAND-01","相机","CAMERA","M2",EquipmentStatus.AVAILABLE,"旧接口修改备注");
   assertEquals("品牌乙",admin.loadEquipment("BRAND-01",null).getFirst().brand());
   assertEquals(1,StudentFilters.catalog(student.loadCatalog(),"CAMERA","品牌乙","M2","").size());
  }
 }
}
