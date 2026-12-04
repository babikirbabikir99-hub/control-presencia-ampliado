package software.ulpgc.presencia.core.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

public record Span(LocalTime start, LocalTime end) {
    public Span {
        if (start == null || end == null || start.equals(end) || start.getSecond() != 0
                || start.getNano() != 0 || end.getSecond() != 0 || end.getNano() != 0) {
            throw new IllegalArgumentException("Cada tramo necesita dos horas distintas con precisión de minutos.");
        }
    }

    public boolean overnight() {
        return end.isBefore(start);
    }

    public Window on(LocalDate date, ZoneId zone) {
        LocalDate endDate = overnight() ? date.plusDays(1) : date;
        return new Window(date.atTime(start).atZone(zone).toInstant(),
                endDate.atTime(end).atZone(zone).toInstant());
    }

    public record Window(Instant start, Instant end) {}
}
