package cn.edu.camera.auth;

import cn.edu.camera.common.Database;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Arrays;
import java.util.regex.Pattern;

/** Login and student self registration. Passwords are always PBKDF2 hashed. */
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
                        throw new IllegalArgumentException("账号或密码不正确。首次使用请先执行 004 登录与故障记录脚本。");
                    return new UserSession(r.getLong(1),r.getString(2),r.getString(3),r.getString(4));
                }
            }
        } finally { if (password != null) Arrays.fill(password, '\0'); }
    }

    /** Administrator entry: fixed account, password only. */
    public UserSession loginAdmin(char[] password) throws SQLException {
        UserSession user = login(ADMIN_USERNAME, password);
        if (!user.isAdmin()) throw new IllegalArgumentException("管理员账号配置有误，请联系维护人员。");
        return user;
    }

    /** Normal entry: the role is read from the database so shared devices keep accounts apart. */
    public UserSession loginStudent(String username, char[] password) throws SQLException {
        return login(username, password);
    }

    /** Creates a STUDENT account; the caller signs in afterwards. */
    public UserSession register(String username, String displayName, char[] password,
                                char[] confirm) throws SQLException {
        String name = username == null ? "" : username.strip();
        String display = displayName == null ? "" : displayName.strip();
        validateUsername(name);
        validateDisplayName(display);
        validatePassword(password, confirm);
        String hash = PasswordHasher.hash(password);
        try (var c = connections.open(); var q = c.prepareStatement(
                "INSERT INTO app_user(username,display_name,role,password_hash) VALUES(?,?,'STUDENT',?)",
                java.sql.Statement.RETURN_GENERATED_KEYS)) {
            q.setString(1, name);
            q.setString(2, display);
            q.setString(3, hash);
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
            throw new IllegalArgumentException("该账号为管理员保留账号，请更换。");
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
        if (password == null || password.length < 8) {
            throw new IllegalArgumentException("密码至少 8 位。");
        }
        boolean letter = false;
        boolean digit = false;
        for (char ch : password) {
            letter |= Character.isLetter(ch);
            digit |= Character.isDigit(ch);
        }
        if (!letter || !digit) {
            throw new IllegalArgumentException("密码需同时包含字母和数字。");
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
