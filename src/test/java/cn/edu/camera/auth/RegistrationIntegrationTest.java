package cn.edu.camera.auth;
import cn.edu.camera.TestDatabase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;
@EnabledIfSystemProperty(named="mysqlIntegration",matches="true")
class RegistrationIntegrationTest {
    @Test void registrationHashesPasswordsAndPreservesExistingAccounts() throws Exception {
        try(var db=new TestDatabase()) {
            var service=new AuthService(db::open);
            assertTrue(service.loginAdmin("Admin@123".toCharArray()).isAdmin());
            service.register("new_student","新学生","Student@456".toCharArray(),"Student@456".toCharArray());
            String stored=db.value("SELECT password_hash FROM app_user WHERE username='new_student'");
            assertTrue(stored.startsWith("pbkdf2-sha256:"));
            assertTrue(PasswordHasher.verify("Student@456".toCharArray(),stored));
            assertEquals("STUDENT",service.loginStudent("new_student","Student@456".toCharArray()).role());
            assertThrows(IllegalArgumentException.class,()->service.loginStudent("new_student","wrong".toCharArray()));
            assertThrows(IllegalArgumentException.class,()->service.register("new_student","重名","Student@456".toCharArray(),"Student@456".toCharArray()));
        }
    }
    @Test void studentEntryOnlyAcceptsStudentAccounts() throws Exception {
        try(var db=new TestDatabase()) {
            var service=new AuthService(db::open);
            assertTrue(service.loginAdmin("Admin@123".toCharArray()).isAdmin());
            assertThrows(IllegalArgumentException.class,
                    ()->service.loginStudent("admin_demo","Admin@123".toCharArray()));
            assertEquals("STUDENT",service.loginStudent("student_demo","Student@123".toCharArray()).role());
            assertThrows(IllegalArgumentException.class,
                    ()->service.loginAdmin("Student@123".toCharArray()));
        }
    }
}
