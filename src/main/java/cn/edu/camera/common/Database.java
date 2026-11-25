package cn.edu.camera.common;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

public final class Database {
    private Database() {}

    /** Caller closes the returned connection with try-with-resources. */
    public static Connection openConnection() throws SQLException {
        Path path = Path.of(System.getProperty("camera.db.config", "config/db.properties"));
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException ex) {
            throw new SQLException("请在项目根目录运行，并将 config/db.example.properties 复制为 config/db.properties 后填写连接信息。", ex);
        }
        String url = required(properties, "db.url");
        String user = required(properties, "db.user");
        return DriverManager.getConnection(url, user, properties.getProperty("db.password", ""));
    }

    private static String required(Properties properties, String key) throws SQLException {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new SQLException("数据库配置缺少 " + key);
        }
        return value;
    }
}
