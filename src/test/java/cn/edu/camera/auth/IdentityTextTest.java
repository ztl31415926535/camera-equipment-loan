package cn.edu.camera.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IdentityTextTest {
    @Test
    void roleShapedDemoDisplayNameDoesNotRepeatRole() {
        var student = new UserSession(1L, "student_demo", "学生", "STUDENT");
        assertEquals("已登录：学生账号 · student_demo", IdentityText.label(student));
        var admin = new UserSession(2L, "admin_demo", "器材管理员", "ADMIN");
        assertEquals("已登录：器材管理员（admin_demo）", IdentityText.label(admin));
    }

    @Test
    void realNameAndRoleStayClearForOrdinaryUsers() {
        var student = new UserSession(3L, "wangxm", "王小明", "STUDENT");
        assertEquals("已登录：王小明（wangxm） · 学生", IdentityText.label(student));
        var admin = new UserSession(4L, "wangls", "王老师", "ADMIN");
        assertEquals("已登录：王老师（wangls） · 管理员", IdentityText.label(admin));
    }

    @Test
    void avoidsRepeatingTheAccountWhenItIsUsedAsTheDisplayName() {
        var user = new UserSession(5L, "alice", "alice", "STUDENT");
        assertEquals("已登录：alice · 学生", IdentityText.label(user));
    }

    @Test
    void refusesToRenderIdentityWithoutASignedInUser() {
        var error = assertThrows(IllegalArgumentException.class, () -> IdentityText.label(null));
        assertEquals("请先登录。", error.getMessage());
    }
}
