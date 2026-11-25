package cn.edu.camera.auth;

import cn.edu.camera.common.Database;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;

public class AuthService {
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
