package fleet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;

final class Validation {
    static String text(Map<String,String> p, String key, String label, int max) {
        String s = p.getOrDefault(key, "").strip();
        if (s.isEmpty() || s.length() > max || s.chars().anyMatch(Character::isISOControl))
            throw new ValidationException(label + ": заполните поле (до " + max + " символов).");
        return s;
    }
    static String search(Map<String,String> p) {
        String s = p.getOrDefault("q", "").strip();
        if (s.length() > 100 || s.chars().anyMatch(Character::isISOControl))
            throw new ValidationException("Некорректный поисковый запрос.");
        return s;
    }
    static int number(String s, String label, int min, int max) {
        try {
            int n = Integer.parseInt(s);
            if (n >= min && n <= max) return n;
        } catch (NumberFormatException e) { throw new ValidationException(label + ": требуется целое число."); }
        throw new ValidationException(label + ": допустимо от " + min + " до " + max + ".");
    }
    static Integer optionalId(String s) { return s == null || s.isBlank() ? null : id(s); }
    static int id(String s) { return number(s, "ID", 1, Integer.MAX_VALUE); }
    static LocalDate date(Map<String,String> p, String key, String label) {
        try {
            LocalDate d = LocalDate.parse(p.getOrDefault(key,""));
            if (d.getYear() >= 1900 && d.getYear() <= 2100) return d;
        } catch (DateTimeParseException e) { throw new ValidationException(label + ": неверная дата."); }
        throw new ValidationException(label + ": год должен быть в диапазоне 1900–2100.");
    }
    static BigDecimal decimal(Map<String,String> p, String key, String label, int digits) {
        String s = p.getOrDefault(key, "").strip();
        if (!s.matches("[0-9]{1," + digits + "}(\\.[0-9]{1,2})?"))
            throw new ValidationException(label + ": число с максимум двумя знаками после точки.");
        BigDecimal v = new BigDecimal(s);
        if (v.signum() <= 0) throw new ValidationException(label + ": число должно быть больше нуля.");
        return v;
    }
}
