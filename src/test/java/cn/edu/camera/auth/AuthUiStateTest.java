package cn.edu.camera.auth;

import cn.edu.camera.auth.AuthUiState.Field;
import cn.edu.camera.auth.AuthUiState.Mode;
import cn.edu.camera.auth.AuthUiState.Role;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuthUiStateTest {
    @Test
    void loginAndRegisterAreMutuallyExclusive() {
        var state = new AuthUiState();
        assertEquals(Mode.LOGIN, state.mode());
        assertEquals(Role.STUDENT, state.role());
        assertEquals("账号登录", state.title());
        assertEquals("没有账号？立即注册", state.switchLinkText());
        assertTrue(state.showsRoleChoice());
        assertTrue(state.showsStudentFields());
        assertFalse(state.showsAdminFields());
        assertFalse(state.showsRegisterFields());
        assertTrue(state.showsLoginButton());
        assertFalse(state.showsRegisterButton());
        assertTrue(state.loginIsDefault());
        assertFalse(state.registerIsDefault());

        assertTrue(state.toggleMode());
        assertEquals(Mode.REGISTER, state.mode());
        assertTrue(state.isRegister());
        assertEquals("注册学生账号", state.title());
        assertTrue(state.subtitle().contains("仅创建学生账号"));
        assertTrue(state.subtitle().contains("自动登录"));
        assertEquals("已有账号？返回登录", state.switchLinkText());
        assertFalse(state.showsRoleChoice());
        assertTrue(state.showsStudentFields());
        assertFalse(state.showsAdminFields());
        assertTrue(state.showsRegisterFields());
        assertFalse(state.showsLoginButton());
        assertTrue(state.showsRegisterButton());
        assertFalse(state.loginIsDefault());
        assertTrue(state.registerIsDefault());

        assertTrue(state.toggleMode());
        assertEquals(Mode.LOGIN, state.mode());
        assertTrue(state.showsRoleChoice());
        assertTrue(state.showsLoginButton());
        assertFalse(state.showsRegisterFields());
    }

    @Test
    void adminRoleOnlyReplacesStudentCredentialsInLogin() {
        var state = new AuthUiState();
        assertTrue(state.chooseRole(Role.ADMIN));
        assertTrue(state.isAdminLogin());
        assertEquals("请输入管理员密码进入管理端。", state.subtitle());
        assertFalse(state.showsStudentFields());
        assertTrue(state.showsAdminFields());
        assertTrue(state.showsRoleChoice()); // the role row stays visible when switching login role
        assertFalse(state.showsModeSwitch());
        assertFalse(state.chooseRole(Role.ADMIN));
        assertTrue(state.chooseRole(Role.STUDENT));
        assertFalse(state.showsAdminFields());
        assertTrue(state.showsStudentFields());
        assertTrue(state.showsModeSwitch());
    }

    @Test
    void administratorLoginCannotEnterStudentRegistration() {
        var state = new AuthUiState();
        assertTrue(state.chooseRole(Role.ADMIN));
        assertFalse(state.toggleMode());
        assertTrue(state.isAdminLogin());
        assertFalse(state.isRegister());
        assertFalse(state.showsModeSwitch());
    }

    @Test
    void feedbackRoutesToItsFieldAndClearsWhenTheUserEdits() {
        var state = new AuthUiState();
        state.start("正在注册…");
        state.fail("账号需为 3–32 位字母、数字或下划线。", "注册失败：");
        assertFalse(state.isBusy());
        assertEquals("", state.statusText());
        assertTrue(state.hasError());
        assertEquals(Field.USERNAME, state.errorField());
        assertEquals("账号需为 3–32 位字母、数字或下划线。", state.errorText());
        assertEquals("✕ 账号需为 3–32 位字母、数字或下划线。", state.errorDisplayText());
        assertTrue(state.inputChanged());
        assertFalse(state.hasError());
        assertNull(state.errorField());
        assertEquals("", state.errorDisplayText());
        assertFalse(state.inputChanged());
        assertEquals("", state.errorDisplayText());
    }

    @Test
    void unknownFailuresStayOnTheFormWithTheirOperationContext() {
        var state = new AuthUiState();
        assertTrue(state.start("正在登录…"));
        state.fail("  数据库连接超时  ", "登录失败：");
        assertEquals(Field.FORM, state.errorField());
        assertEquals("登录失败：数据库连接超时", state.errorText());
        assertEquals(false, state.isBusy());
        assertEquals("", state.statusText());

        state.fail("  账号或密码不正确。  ", "登录失败：");
        assertEquals(Field.FORM, state.errorField());
        assertEquals("账号或密码不正确。", state.errorText());
    }

    @Test
    void validationMessagesAreOwnedByTheExpectedFields() {
        Map<String, Field> messages = new LinkedHashMap<>();
        messages.put("请输入账号。", Field.USERNAME);
        messages.put("账号需为 3–32 位字母、数字或下划线。", Field.USERNAME);
        messages.put("该账号不可用。", Field.USERNAME);
        messages.put("该账号已被注册，请更换账号。", Field.USERNAME);
        messages.put("请输入姓名或昵称。", Field.DISPLAY_NAME);
        messages.put("姓名或昵称最多 50 个字。", Field.DISPLAY_NAME);
        messages.put("密码至少 6 位。", Field.PASSWORD);
        messages.put("两次输入的密码不一致。", Field.CONFIRM);
        messages.put("请输入管理员密码。", Field.ADMIN_PASSWORD);
        messages.put("请输入账号和密码。", Field.FORM);
        messages.put("账号或密码不正确。", Field.FORM);
        messages.put("该账号不是管理员。", Field.FORM);
        messages.forEach((message, field) -> assertEquals(field, AuthUiState.fieldFor(message), message));
        assertNull(AuthUiState.fieldFor(null));
        assertNull(AuthUiState.fieldFor("未归类的错误"));
    }

    @Test
    void busyStateBlocksRoleModeAndRepeatedSubmission() {
        var state = new AuthUiState();
        state.fail(Field.ADMIN_PASSWORD, "请输入管理员密码。");
        assertTrue(state.start("正在登录…"));
        assertTrue(state.isBusy());
        assertFalse(state.hasError());
        assertEquals("正在登录…", state.statusText());
        assertFalse(state.start("again"));
        assertFalse(state.toggleMode());
        assertFalse(state.chooseRole(Role.ADMIN));
        assertFalse(state.inputChanged());
        assertEquals("正在登录…", state.statusText());
        state.succeed();
        assertFalse(state.isBusy());
        assertEquals("", state.statusText());
        assertFalse(state.hasError());
    }

    @Test
    void roleAndModeChangesStayInSyncAndDropOldFeedback() {
        var state = new AuthUiState();
        state.fail("账号或密码不正确。", "登录失败：");
        assertTrue(state.chooseRole(Role.ADMIN));
        assertFalse(state.hasError());
        assertFalse(state.isBusy());
        state.fail(Field.ADMIN_PASSWORD, "请输入管理员密码。");
        assertTrue(state.chooseRole(Role.STUDENT));
        assertFalse(state.hasError());
        assertEquals(Role.STUDENT, state.role());
        state.fail("密码至少 6 位。", "注册失败：");
        assertTrue(state.toggleMode());
        assertFalse(state.hasError());
        assertEquals(Role.STUDENT, state.role());
        assertEquals(Mode.REGISTER, state.mode());
    }
}
