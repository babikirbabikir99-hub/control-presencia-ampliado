package software.ulpgc.presencia.core;

import org.junit.jupiter.api.Test;
import software.ulpgc.presencia.core.model.Schedule;
import software.ulpgc.presencia.core.model.Span;

import java.time.*;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class ScheduleTest {
    @Test void splitRequiresTwoSeparatedIntervals() {
        var days = Set.of(DayOfWeek.MONDAY);
        assertThrows(IllegalArgumentException.class, () -> new Schedule(0, "Restaurante", Schedule.Kind.PARTIDO,
                days, List.of(span("09:00", "14:00"), span("13:00", "18:00")), 5));
        assertThrows(IllegalArgumentException.class, () -> new Schedule(0, "Oficina", Schedule.Kind.CORRIDO,
                days, List.of(span("22:00", "06:00")), 5));
    }

    @Test void overnightWindowFinishesTheNextDay() {
        var window = span("22:00", "06:00").on(LocalDate.parse("2026-03-02"), ZoneOffset.UTC);
        assertEquals(Instant.parse("2026-03-03T06:00:00Z"), window.end());
        assertEquals(480, Duration.between(window.start(), window.end()).toMinutes());
    }

    @Test void springClockChangeNeverProducesNegativeTime() {
        var window = span("01:45", "02:15").on(LocalDate.parse("2026-03-29"), ZoneId.of("Atlantic/Canary"));
        assertEquals(15, Duration.between(window.start(), window.end()).toMinutes());
    }

    private Span span(String start, String end) {
        return new Span(LocalTime.parse(start), LocalTime.parse(end));
    }
}
