package cn.edu.camera.common;

import java.sql.SQLException;

public final class DatabaseCheck {
    private DatabaseCheck() {}

    public static void main(String[] args) throws SQLException {
        try (var connection = Database.openConnection();
             var statement = connection.prepareStatement("SELECT COUNT(*) FROM equipment");
             var result = statement.executeQuery()) {
            result.next();
            System.out.println("MySQL 连接及 equipment 表检查成功，器材数量：" + result.getInt(1));
        }
    }
}
