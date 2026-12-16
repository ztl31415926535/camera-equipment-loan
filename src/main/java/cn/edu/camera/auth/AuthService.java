package cn.edu.camera.auth;

import cn.edu.camera.common.Database;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Arrays;
import java.util.regex.Pattern;

/** Login and student self registration. Passwords use salted PBKDF2 hashes. */
public class AuthService {
    /** Fixed administrator account: the administrator entry only asks for a password. */
    public static final String ADMIN_USERNAME = "admin_demo";
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_]{3,32}");

    @FunctionalInterface public interface Connections { Connection open() throws SQLException; }
    private final Connections connections;
    public AuthService() { this(Database::openConnection); }
    public AuthService(Connections connections) { this.connections = connections; }

    public UserSession login(String username, char[] password) throws SQLException {
        try {
            if (username == null || username.isBlank() || password == null || password.length == 0)
                throw new IllegalArgumentException("请输入账号和密码。");
            try (var c = connections.open(); var q = c.prepareStatement(
                    "SELECT id,username,display_name,role,password_hash FROM app_user WHERE username=?")) {
                q.setString(1, username.strip());
                try (var r = q.executeQuery()) {
                    if (!r.next() || !PasswordHasher.verify(password, r.getString(5)))
                        throw new IllegalArgumentException("账号或密码不正确。");
                    return new UserSession(r.getLong(1),r.getString(2),r.getString(3),r.getString(4));
                }
            }
        } finally { if (password != null) Arrays.fill(password, '\0'); }
    }

    /** Administrator entry: fixed account, password only. */
    public UserSession loginAdmin(char[] password) throws SQLException {
        UserSession user = login(ADMIN_USERNAME, password);
        if (!user.isAdmin()) throw new IllegalArgumentException("该账号不是管理员。");
        return user;
    }

    /** Normal entry: the role is read from the database so shared devices keep accounts apart. */
    public UserSession loginStudent(String username, char[] password) throws SQLException {
        UserSession user = login(username, password);
        if (!user.isStudent()) throw new IllegalArgumentException("账号或密码不正确。");
        return user;
    }

    /** Creates a STUDENT account; the caller signs in afterwards. */
    public UserSession register(String username, String displayName, char[] password,
                                char[] confirm) throws SQLException {
        String name = username == null ? "" : username.strip();
        String display = displayName == null ? "" : displayName.strip();
        validateUsername(name);
        validateDisplayName(display);
        validatePassword(password, confirm);
        String stored = PasswordHasher.hash(password);
        try (var c = connections.open(); var q = c.prepareStatement(
                "INSERT INTO app_user(username,display_name,role,password_hash) VALUES(?,?,'STUDENT',?)",
                java.sql.Statement.RETURN_GENERATED_KEYS)) {
            q.setString(1, name);
            q.setString(2, display);
            q.setString(3, stored);
            try {
                q.executeUpdate();
            } catch (SQLIntegrityConstraintViolationException duplicate) {
                throw new IllegalArgumentException("该账号已被注册，请更换账号。");
            }
            try (var keys = q.getGeneratedKeys()) {
                keys.next();
                return new UserSession(keys.getLong(1), name, display, "STUDENT");
            }
        } finally {
            if (password != null) Arrays.fill(password, '\0');
            if (confirm != null) Arrays.fill(confirm, '\0');
        }
    }

    public static String validateUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("请输入账号。");
        }
        if (!USERNAME.matcher(username).matches()) {
            throw new IllegalArgumentException("账号需为 3–32 位字母、数字或下划线。");
        }
        if (ADMIN_USERNAME.equalsIgnoreCase(username)) {
            throw new IllegalArgumentException("该账号不可用。");
        }
        return username;
    }

    public static String validateDisplayName(String displayName) {
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("请输入姓名或昵称。");
        }
        String text = displayName.strip();
        if (text.codePointCount(0, text.length()) > 50) {
            throw new IllegalArgumentException("姓名或昵称最多 50 个字。");
        }
        return text;
    }

    public static void validatePassword(char[] password, char[] confirm) {
        if (password == null || password.length < 6) {
            throw new IllegalArgumentException("密码至少 6 位。");
        }
        if (confirm != null && !Arrays.equals(password, confirm)) {
            throw new IllegalArgumentException("两次输入的密码不一致。");
        }
    }

    public static long requireRole(Connection c, String username, String role) throws SQLException {
        try(var q=c.prepareStatement("SELECT id FROM app_user WHERE username=? AND role=?")) {
            q.setString(1,username); q.setString(2,role);
            try(var r=q.executeQuery()) {
                if(!r.next()) throw new IllegalArgumentException("当前账号无权执行此操作。");
                return r.getLong(1);
            }
        }
    }
}
