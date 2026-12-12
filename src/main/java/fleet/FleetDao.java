package fleet;

import java.sql.*;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class FleetDao {
    private final Database db;
    FleetDao(Database db) { this.db = db; }

    // Все запросы фиксированы; пользовательские данные передаются только через ?.
    List<Row> find(Section section, String q, Integer related, Integer maxMileage) {
        String pattern = "%" + q.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return switch (section) {
            case DRIVERS -> rows("SELECT id, full_name FROM drivers WHERE LOWER(full_name) LIKE LOWER(?) ESCAPE '!' ORDER BY full_name,id",
                    new Class<?>[]{String.class}, false, pattern);
            case CARS -> rows("""
                    SELECT c.id,c.model,c.plate,c.manufacture_year,c.mileage,c.last_service,c.next_service,c.driver_id,d.full_name
                    FROM cars c LEFT JOIN drivers d ON c.driver_id=d.id
                    WHERE (LOWER(c.plate) LIKE LOWER(?) ESCAPE '!' OR LOWER(c.model) LIKE LOWER(?) ESCAPE '!')
                    AND (CAST(? AS INTEGER) IS NULL OR c.driver_id=?)
                    AND (CAST(? AS INTEGER) IS NULL OR c.mileage<=?) ORDER BY c.plate,c.id
                    """, new Class<?>[]{String.class,String.class,Integer.class,Integer.class,LocalDate.class,LocalDate.class,Integer.class}, true,
                    pattern,pattern,related,related,maxMileage,maxMileage);
            case FINES -> rows("""
                    SELECT f.id,f.car_id,f.fine_date,f.amount,f.reason,c.plate FROM fines f JOIN cars c ON c.id=f.car_id
                    WHERE (LOWER(f.reason) LIKE LOWER(?) ESCAPE '!' OR LOWER(c.plate) LIKE LOWER(?) ESCAPE '!')
                    AND (CAST(? AS INTEGER) IS NULL OR f.car_id=?) ORDER BY f.fine_date DESC,f.id DESC
                    """, new Class<?>[]{Integer.class,LocalDate.class,BigDecimal.class,String.class}, true,pattern,pattern,related,related);
            case FUEL -> rows("""
                    SELECT f.id,f.car_id,f.fuel_date,f.liters,f.cost,c.plate FROM fuel_expenses f JOIN cars c ON c.id=f.car_id
                    WHERE LOWER(c.plate) LIKE LOWER(?) ESCAPE '!' AND (CAST(? AS INTEGER) IS NULL OR f.car_id=?)
                    ORDER BY f.fuel_date DESC,f.id DESC
                    """, new Class<?>[]{Integer.class,LocalDate.class,BigDecimal.class,BigDecimal.class}, true,pattern,related,related);
        };
    }

    Row summary() {
        return rows("""
                SELECT 0,(SELECT COUNT(*) FROM drivers),(SELECT COUNT(*) FROM cars),
                (SELECT COUNT(*) FROM cars WHERE next_service < ?),
                (SELECT COUNT(*) FROM cars WHERE next_service BETWEEN ? AND ?),
                (SELECT COALESCE(SUM(amount),0) FROM fines),
                (SELECT COALESCE(SUM(cost),0) FROM fuel_expenses)
                """,new Class<?>[]{Long.class,Long.class,Long.class,Long.class,BigDecimal.class,BigDecimal.class},false,
                LocalDate.now(),LocalDate.now(),LocalDate.now().plusDays(30)).getFirst();
    }

    private List<Row> rows(String sql, Class<?>[] types, boolean related, Object... args) {
        try (Connection c = db.open(); PreparedStatement p = c.prepareStatement(sql)) {
            bind(p,args);
            try (ResultSet rs = p.executeQuery()) {
                List<Row> result = new ArrayList<>();
                while (rs.next()) {
                    List<Object> values = new ArrayList<>();
                    for (int i=0; i<types.length; i++) values.add(rs.getObject(i+2,types[i]));
                    result.add(new Row(rs.getInt(1),values,related ? rs.getString(types.length+2) : null));
                }
                return result;
            }
        } catch (SQLException e) { throw databaseError(e); }
    }

    void save(Section s, Integer id, Object... values) {
        String sql = switch (s) {
            case DRIVERS -> id == null ? "INSERT INTO drivers(full_name) VALUES(?)" : "UPDATE drivers SET full_name=? WHERE id=?";
            case CARS -> id == null ? "INSERT INTO cars(model,plate,manufacture_year,mileage,last_service,next_service,driver_id) VALUES(?,?,?,?,?,?,?)" : "UPDATE cars SET model=?,plate=?,manufacture_year=?,mileage=?,last_service=?,next_service=?,driver_id=? WHERE id=?";
            case FINES -> id == null ? "INSERT INTO fines(car_id,fine_date,amount,reason) VALUES(?,?,?,?)" : "UPDATE fines SET car_id=?,fine_date=?,amount=?,reason=? WHERE id=?";
            case FUEL -> id == null ? "INSERT INTO fuel_expenses(car_id,fuel_date,liters,cost) VALUES(?,?,?,?)" : "UPDATE fuel_expenses SET car_id=?,fuel_date=?,liters=?,cost=? WHERE id=?";
        };
        if (id != null) { values = Arrays.copyOf(values,values.length+1); values[values.length-1]=id; }
        change(sql,values);
    }
    void delete(Section s, int id) {
        change(switch(s) {
            case DRIVERS -> "DELETE FROM drivers WHERE id=?";
            case CARS -> "DELETE FROM cars WHERE id=?";
            case FINES -> "DELETE FROM fines WHERE id=?";
            case FUEL -> "DELETE FROM fuel_expenses WHERE id=?";
        },id);
    }
    private void change(String sql,Object... args) {
        try (Connection c=db.open(); PreparedStatement p=c.prepareStatement(sql)) {
            bind(p,args);
            if (p.executeUpdate()==0) throw new EntityNotFoundException("Запись не найдена.");
        } catch (SQLException e) { throw databaseError(e); }
    }
    private static void bind(PreparedStatement p,Object[] args) throws SQLException {
        for (int i=0;i<args.length;i++) {
            if (args[i]==null) p.setNull(i+1,Types.INTEGER);
            else if (args[i] instanceof BigDecimal value) p.setBigDecimal(i+1,value);
            else p.setObject(i+1,args[i]);
        }
    }
    private static DataAccessException databaseError(SQLException e) {
        String message = switch (String.valueOf(e.getSQLState())) {
            case "23505" -> "Запись с таким госномером уже существует.";
            case "23503" -> "Нельзя удалить запись: на неё ссылаются другие записи.";
            case "23506" -> "Связанный автомобиль или водитель не найден.";
            default -> "Ошибка базы данных. Проверьте настройки и наличие таблиц.";
        };
        return new DataAccessException(message,e);
    }
}
