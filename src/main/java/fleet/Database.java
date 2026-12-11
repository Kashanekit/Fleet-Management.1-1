package fleet;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.Properties;

public final class Database {
    private final Properties config;

    public Database(Properties config) { this.config = config; }

    public Connection open() throws SQLException {
        return DriverManager.getConnection(config.getProperty("db.url"),
                config.getProperty("db.user"), config.getProperty("db.password", ""));
    }

    // Инициализация при каждом запуске: схема сохраняет существующие данные.
    public void initialize() throws IOException, SQLException {
        // Явная загрузка особенно полезна при запуске через Maven exec:java.
        try { Class.forName("org.h2.Driver"); }
        catch (ClassNotFoundException e) {
            throw new SQLException("Драйвер H2 не найден. Выполните mvn clean compile.",e);
        }
        Files.createDirectories(Path.of("data"));
        try (var connection = open()) { script(connection,"schema.sql"); }
    }
    public void demo() throws IOException, SQLException {
        try (var connection=open()) {
            try (var p=connection.prepareStatement("SELECT (SELECT COUNT(*) FROM drivers)+(SELECT COUNT(*) FROM cars)+(SELECT COUNT(*) FROM fines)+(SELECT COUNT(*) FROM fuel_expenses)"); var rs=p.executeQuery()) {
                rs.next();
                if (rs.getLong(1)!=0) throw new IllegalStateException("Демо-данные добавляются только в пустую БД.");
            }
            connection.setAutoCommit(false);
            try {
                script(connection,"data.sql");
                connection.commit();
            } catch (IOException | SQLException e) {
                connection.rollback();
                throw e;
            }
        }
    }
    private void script(Connection connection,String file) throws IOException,SQLException {
        try (var in=Database.class.getResourceAsStream("/"+file)) {
            if (in==null) throw new IOException("Не найден "+file);
            for (String sql:new String(in.readAllBytes(),StandardCharsets.UTF_8).split(";")) {
                if (!sql.isBlank()) try (var statement=connection.prepareStatement(sql)) { statement.executeUpdate(); }
            }
        }
    }
}
