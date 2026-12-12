package fleet;

/** Имена таблиц выбираются только из фиксированного перечня. */
enum Section {
    DRIVERS, CARS, FINES, FUEL;
    static Section parse(String value) {
        try { return valueOf(value.toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw new EntityNotFoundException("Раздел не найден."); }
    }
}
