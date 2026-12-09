package cn.edu.camera.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuthRulesTest {
    @Test
    void usernameRules() {
        assertEquals("student_01", AuthService.validateUsername("student_01"));
        assertThrows(IllegalArgumentException.class, () -> AuthService.validateUsername(null));
        assertThrows(IllegalArgumentException.class, () -> AuthService.validateUsername("ab"));
        assertThrows(IllegalArgumentException.class, () -> AuthService.validateUsername("a".repeat(33)));
        assertThrows(IllegalArgumentException.class, () -> AuthService.validateUsername("中文账号"));
        assertThrows(IllegalArgumentException.class, () -> AuthService.validateUsername("has space"));
        assertThrows(IllegalArgumentException.class, () -> AuthService.validateUsername("admin_demo"));
        assertThrows(IllegalArgumentException.class, () -> AuthService.validateUsername("ADMIN_DEMO"));
    }

    @Test
    void displayNameIsTrimmedAndCapped() {
        assertEquals("张三", AuthService.validateDisplayName("  张三  "));
        assertThrows(IllegalArgumentException.class, () -> AuthService.validateDisplayName("  "));
        assertThrows(IllegalArgumentException.class,
                () -> AuthService.validateDisplayName("名".repeat(51)));
    }

    @Test
    void passwordNeedsLettersDigitsAndMatchingConfirmation() {
        AuthService.validatePassword("Camera2026".toCharArray(), "Camera2026".toCharArray());
        AuthService.validatePassword("Camera2026".toCharArray(), null);
        assertThrows(IllegalArgumentException.class,
                () -> AuthService.validatePassword("Abc123".toCharArray(), null));
        assertThrows(IllegalArgumentException.class,
                () -> AuthService.validatePassword("abcdefgh".toCharArray(), null));
        assertThrows(IllegalArgumentException.class,
                () -> AuthService.validatePassword("12345678".toCharArray(), null));
        assertThrows(IllegalArgumentException.class,
                () -> AuthService.validatePassword("Camera2026".toCharArray(), "Camera2027".toCharArray()));
    }

    @Test
    void onlyAdminsPassRequireAdmin() {
        UserSession admin = new UserSession(1, "admin_demo", "管理员", "ADMIN");
        UserSession student = new UserSession(2, "student_demo", "学生", "STUDENT");
        assertDoesNotThrow(admin::requireAdmin);
        assertTrue(student.isStudent());
        assertThrows(IllegalArgumentException.class, student::requireAdmin);
    }
}
