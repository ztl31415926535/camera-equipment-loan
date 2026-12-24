package cn.edu.camera.auth;

/** Pure presentation state and copy for the login/register card. */
public final class AuthUiState {
    public enum Mode { LOGIN, REGISTER }
    public enum Role { STUDENT, ADMIN }
    public enum Field { USERNAME, PASSWORD, ADMIN_PASSWORD, CONFIRM, DISPLAY_NAME, FORM }

    private static final String ERROR_MARK = "✕ ";

    private Mode mode = Mode.LOGIN;
    private Role role = Role.STUDENT;
    private boolean busy;
    private Field errorField;
    private String error = "";
    private String status = "";

    public Mode mode() { return mode; }
    public Role role() { return role; }
    public boolean isRegister() { return mode == Mode.REGISTER; }
    public boolean isAdminLogin() { return mode == Mode.LOGIN && role == Role.ADMIN; }
    public boolean isBusy() { return busy; }
    public boolean hasError() { return !error.isEmpty(); }
    public Field errorField() { return errorField; }
    public String errorText() { return error; }
    public String errorDisplayText() { return hasError() ? ERROR_MARK + error : ""; }
    public String statusText() { return status; }

    public String title() { return isRegister() ? "注册学生账号" : "账号登录"; }
    public String subtitle() {
        if (isRegister()) return "仅创建学生账号，注册成功后自动登录。";
        return isAdminLogin() ? "请输入管理员密码进入管理端。" : "使用学生账号登录，或注册新账号。";
    }
    public String switchLinkText() { return isRegister() ? "已有账号？返回登录" : "没有账号？立即注册"; }
    public boolean showsRoleChoice() { return !isRegister(); }
    public boolean showsStudentFields() { return !isAdminLogin(); }
    public boolean showsAdminFields() { return isAdminLogin(); }
    public boolean showsRegisterFields() { return isRegister(); }
    public boolean showsLoginButton() { return !isRegister(); }
    public boolean showsRegisterButton() { return isRegister(); }
    public boolean showsModeSwitch() { return isRegister() || role == Role.STUDENT; }
    public boolean loginIsDefault() { return !isRegister(); }
    public boolean registerIsDefault() { return isRegister(); }

    /** Switches between the mutually exclusive login and registration views. */
    public boolean toggleMode() {
        if (busy || isAdminLogin()) return false;
        mode = mode == Mode.LOGIN ? Mode.REGISTER : Mode.LOGIN;
        clearFeedback();
        return true;
    }

    /** The role choice only exists in login mode; it never clears user input. */
    public boolean chooseRole(Role next) {
        if (busy || isRegister() || next == null || next == role) return false;
        role = next;
        clearFeedback();
        return true;
    }

    /** Starts a background operation and replaces any old feedback with a status. */
    public boolean start(String statusText) {
        if (busy) return false;
        busy = true;
        errorField = null;
        error = "";
        status = statusText == null ? "" : statusText;
        return true;
    }

    public void succeed() {
        busy = false;
        clearFeedback();
    }

    /** Shows a pre-classified error, for example the empty administrator password. */
    public void fail(Field field, String message) {
        busy = false;
        status = "";
        error = message == null ? "" : message.strip();
        errorField = error.isEmpty() ? null : (field == null ? Field.FORM : field);
    }

    /**
     * Routes an AuthService message to its field. Known general authentication
     * errors stay on the form; unexpected failures keep the operation prefix.
     */
    public void fail(String message, String operationPrefix) {
        String detail = message == null ? "" : message.strip();
        Field field = fieldFor(detail);
        if (field == null) {
            String prefix = operationPrefix == null ? "" : operationPrefix;
            fail(Field.FORM, prefix + detail);
        } else {
            fail(field, detail);
        }
    }

    /** Clears the current error/status as soon as the user edits any field. */
    public boolean inputChanged() {
        if (busy || (!hasError() && status.isEmpty())) return false;
        clearFeedback();
        return true;
    }

    public static Field fieldFor(String message) {
        if (message == null) return null;
        return switch (message.strip()) {
            case "请输入账号。", "账号需为 3–32 位字母、数字或下划线。",
                    "该账号不可用。", "该账号已被注册，请更换账号。" -> Field.USERNAME;
            case "请输入姓名或昵称。", "姓名或昵称最多 50 个字。" -> Field.DISPLAY_NAME;
            case "密码至少 6 位。" -> Field.PASSWORD;
            case "两次输入的密码不一致。" -> Field.CONFIRM;
            case "请输入管理员密码。" -> Field.ADMIN_PASSWORD;
            case "请输入账号和密码。", "账号或密码不正确。", "该账号不是管理员。" -> Field.FORM;
            default -> null;
        };
    }

    private void clearFeedback() {
        errorField = null;
        error = "";
        status = "";
    }
}
