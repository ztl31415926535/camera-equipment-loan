package cn.edu.camera.auth;

/** 已登录用户只存身份，不存明文密码。控制器在创建时取得身份，后台任务不切换身份。 */
public record UserSession(long id, String username, String displayName, String role) {
    private static volatile UserSession current;
    public boolean isAdmin() { return "ADMIN".equals(role); }
    public boolean isStudent() { return "STUDENT".equals(role); }
    /** Business guard for administrator-only screens and service calls. */
    public void requireAdmin() {
        if (!isAdmin()) throw new IllegalArgumentException("只有管理员可以执行此操作。");
    }
    public static UserSession current() {
        if (current == null) throw new IllegalArgumentException("请先登录。");
        return current;
    }
    public static void signIn(UserSession user) { current = user; }
    public static void signOut() { current = null; }
}
