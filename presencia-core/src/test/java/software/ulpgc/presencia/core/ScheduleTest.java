package software.ulpgc.presencia.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import software.ulpgc.presencia.core.model.Assignment;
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
        assertEquals(480, window.duration().toMinutes());
        assertTrue(window.contains(window.start()));
        assertTrue(window.contains(window.end().minusNanos(1)));
        assertFalse(window.contains(window.end()));
        assertFalse(window.overlaps(new Span.Window(window.end(), window.end().plusSeconds(60))));
    }

    @ParameterizedTest
    @CsvSource({"2026-03-29, 15", "2026-10-25, 90"})
    void usesElapsedTimeAcrossClockChanges(LocalDate day, long minutes) {
        var window = span("01:45", "02:15").on(day, ZoneId.of("Atlantic/Canary"));
        assertEquals(minutes, window.duration().toMinutes());
    }

    @Test void assignmentDatesIncludeBothBoundariesForTheSamePerson() {
        var from = LocalDate.of(2026, 3, 2);
        var to = from.plusDays(3);
        var assignment = new Assignment("ofi-01", 1, from, to);
        assertTrue(assignment.covers(from));
        assertTrue(assignment.covers(to));
        assertFalse(assignment.covers(to.plusDays(1)));
        assertTrue(assignment.overlaps(new Assignment("OFI-01", 2, to, to.plusDays(2))));
        assertFalse(assignment.overlaps(new Assignment("OFI-01", 2, to.plusDays(1), to.plusDays(2))));
        assertFalse(assignment.overlaps(new Assignment("RES-01", 2, from, to)));
    }

    private Span span(String start, String end) {
        return new Span(LocalTime.parse(start), LocalTime.parse(end));
    }
}
