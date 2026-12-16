package software.ulpgc.presencia.core.model;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
        return new Window(resolve(date.atTime(start), zone), resolve(endDate.atTime(end), zone));
    }

    private Instant resolve(LocalDateTime local, ZoneId zone) {
        var transition = zone.getRules().getTransition(local);
        // En el salto de primavera, las horas inexistentes se llevan al instante del salto.
        return transition != null && transition.isGap() ? transition.getInstant() : local.atZone(zone).toInstant();
    }

    public record Window(Instant start, Instant end) {
        public boolean contains(Instant time) {
            return !time.isBefore(start) && time.isBefore(end);
        }

        public boolean overlaps(Window other) {
            return end.isAfter(other.start) && start.isBefore(other.end);
        }

        public Duration duration() {
            return Duration.between(start, end);
        }
    }
}
