package fleet;

import java.time.LocalDate;

enum ServiceStatus {
    OVERDUE("Просрочено"), SOON("Скоро"), NORMAL("В норме");
    final String label;
    ServiceStatus(String label) { this.label=label; }
    static ServiceStatus of(LocalDate next) {
        LocalDate today=LocalDate.now();
        if (next.isBefore(today)) return OVERDUE;
        return next.isAfter(today.plusDays(30)) ? NORMAL : SOON;
    }
}
