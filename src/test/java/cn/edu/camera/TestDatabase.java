package cn.edu.camera;

import java.nio.file.*;
import java.sql.*;
import java.util.*;

/** Creates and drops only its own random database; never resets camera_loan. */
public final class TestDatabase implements AutoCloseable {
    private final String name="camera_system_test_"+UUID.randomUUID().toString().replace("-", "");
    private final String server="jdbc:mysql://127.0.0.1:"+System.getProperty("mysqlPort","3306")+"/";
    private final String options="?characterEncoding=UTF-8&connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true";
    private final Properties credentials=new Properties();
    public TestDatabase() throws Exception {
        try(var reader=Files.newBufferedReader(Path.of(System.getProperty("mysqlAdminConfig")))) {credentials.load(reader);}
        try(var c=connect(server+options)) {
            for(String file:new String[]{"001_schema.sql","002_demo_data.sql","004_login_and_faults.sql", "005_reservation_group.sql", "006_brand_and_catalog_copy.sql", "009_student_fault_reports.sql"}) {
                String sql=Files.readString(Path.of("database",file)).replaceAll("(?m)^--.*$", "").replace("camera_loan",name);
                for(String part:sql.split(";")) if(!part.isBlank()) try(var q=c.createStatement()){q.execute(part);}
            }
        } catch(Exception ex) { close();throw ex; }
    }
    private Connection connect(String url) throws SQLException {return DriverManager.getConnection(url,credentials.getProperty("user"),credentials.getProperty("password"));}
    public Connection open() throws SQLException {return connect(server+name+options);}
    public void writeConfiguration(Path file) throws Exception {
        var config=new Properties();config.setProperty("db.url",server+name+options);
        config.setProperty("db.user",credentials.getProperty("user"));config.setProperty("db.password",credentials.getProperty("password"));
        try(var writer=Files.newBufferedWriter(file)){config.store(writer,"Temporary isolated test database");}
    }
    public String value(String sql) throws SQLException {
        try(var c=open();var q=c.createStatement();var r=q.executeQuery(sql)){if(!r.next())throw new SQLException("No row");return r.getString(1);}
    }
    public void execute(String sql) throws SQLException {try(var c=open();var q=c.createStatement()){q.execute(sql);}}
    @Override public void close() throws SQLException {
        if(!name.matches("camera_system_test_[a-f0-9]{32}"))throw new IllegalStateException("Unexpected test database");
        try(var c=connect(server+options);var q=c.createStatement()){q.execute("DROP DATABASE IF EXISTS "+name);}
    }
}
