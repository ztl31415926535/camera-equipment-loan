package cn.edu.camera.auth;

/** Copy for the header identity chip, shared by the app and its presentation tests. */
public final class IdentityText {
    private IdentityText() { }

    /** Names the account and its role without repeating a role-shaped display name. */
    public static String label(UserSession user) {
        if (user == null) throw new IllegalArgumentException("请先登录。");
        String role = user.isAdmin() ? "管理员" : "学生";
        String display = text(user.displayName());
        String account = text(user.username());
        if (display.isEmpty()) {
            return "已登录：" + role + "账号 · " + account;
        }
        if (display.equals(role)) {
            return "已登录：" + role + "账号 · " + account;
        }
        if (display.contains(role)) {
            return "已登录：" + display + (account.isEmpty() ? "" : "（" + account + "）");
        }
        if (display.equals(account)) {
            return "已登录：" + display + " · " + role;
        }
        String accountPart = account.isEmpty() ? "" : "（" + account + "）";
        return "已登录：" + display + accountPart + " · " + role;
    }

    private static String text(String value) {
        return value == null ? "" : value.strip();
    }
}
