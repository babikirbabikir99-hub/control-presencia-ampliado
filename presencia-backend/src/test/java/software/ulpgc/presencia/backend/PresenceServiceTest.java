package software.ulpgc.presencia.backend;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.ulpgc.presencia.backend.adapter.out.persistence.SqlitePresenceStore;
import software.ulpgc.presencia.backend.application.service.PresenceError;
import software.ulpgc.presencia.backend.application.service.PresenceService;
import software.ulpgc.presencia.core.model.*;
import software.ulpgc.presencia.core.rules.PresenceCalculator.Incident;
import software.ulpgc.presencia.core.rules.PresenceCalculator.Status;

import java.nio.file.Path;
import java.time.*;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static software.ulpgc.presencia.backend.application.service.PresenceError.Code.*;
import static software.ulpgc.presencia.core.model.Punch.Kind.*;

final class PresenceServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-03-06T16:00:00Z"), ZoneId.of("Atlantic/Canary"));
    private static final LocalDate MONDAY = LocalDate.parse("2026-03-02");

    @TempDir Path directory;
    private PresenceService service;

    @BeforeEach
    void initialize() throws Exception {
        service = open();
        service.createPerson(new Person("DEMO", "Demo Persona", "Equipo de prueba"));
    }

    @Test void restartPreservesOfficePunchesAndReportsLateAndEarly() throws Exception {
        assign(Schedule.Kind.CORRIDO, span("08:00", "16:00"));
        punch(ENTRADA, "2026-03-02T08:18:00Z");
        punch(SALIDA, "2026-03-02T15:40:00Z");

        var reopened = open();
        var report = reopened.report("DEMO", MONDAY, MONDAY.plusDays(2));
        var day = report.getFirst();
        assertEquals(442, day.worked());
        assertEquals(-38, day.deviation());
        assertTrue(day.incidents().containsAll(List.of(Incident.RETRASO, Incident.SALIDA_TEMPRANA)));
        assertEquals(Punch.Origin.SIMULACION, day.punches().getFirst().origin());
        assertEquals(Status.AUSENTE, report.get(1).status());
        assertEquals(1, reopened.assignments("DEMO").size());
    }

    @Test void splitScheduleExcludesTheBreak() {
        assign(Schedule.Kind.PARTIDO, span("09:00", "13:00"), span("16:00", "20:00"));
        punch(ENTRADA, "2026-03-02T09:00:00Z");
        punch(SALIDA, "2026-03-02T13:00:00Z");
        punch(ENTRADA, "2026-03-02T16:00:00Z");
        punch(SALIDA, "2026-03-02T20:00:00Z");
        assertEquals(480, day().worked());
        assertTrue(day().incidents().isEmpty());
    }

    @Test void longReportMatchesIndividualDaysInDateOrder() {
        assign(Schedule.Kind.CORRIDO, span("08:00", "16:00"));
        punch(ENTRADA, "2026-03-02T08:18:00Z");
        punch(SALIDA, "2026-03-02T15:40:00Z");
        var end = MONDAY.plusDays(29);
        var expected = MONDAY.datesUntil(end.plusDays(1))
                .map(day -> service.report("DEMO", day, day).getFirst()).toList();
        assertEquals(expected, service.report("DEMO", MONDAY, end));
    }

    @Test void overnightExitRemainsAttachedToStartingDay() {
        assign(Schedule.Kind.GUARDIA, span("22:00", "06:00"));
        punch(ENTRADA, "2026-03-02T22:00:00Z");
        assertEquals(Status.SALIDA_PENDIENTE, service.current("DEMO").daily().status());
        var exit = punch(SALIDA, "2026-03-03T06:00:00Z");
        assertEquals(MONDAY, exit.workDay());
        assertEquals(480, day().worked());
        assertEquals(2, day().punches().size());
    }

    @Test void validatesMissingScheduleDuplicatesAndPeriods() {
        assertCode(PERSONA_INEXISTENTE, () -> service.current("NADIE"));
        assertCode(SIN_HORARIO, () -> punch(ENTRADA, "2026-03-02T08:00:00Z"));
        var model = assign(Schedule.Kind.CORRIDO, span("08:00", "16:00"));
        assertCode(PERIODO_SOLAPADO, () -> service.assign(new Assignment("DEMO", model.id(), MONDAY, MONDAY)));
        assertCode(FUERA_PERIODO, () -> punch(ENTRADA, "2026-03-01T08:00:00Z"));
        assertCode(SALIDA_SIN_ENTRADA, () -> punch(SALIDA, "2026-03-02T08:00:00Z"));
        punch(ENTRADA, "2026-03-02T08:00:00Z");
        assertCode(FICHAJE_DUPLICADO, () -> punch(ENTRADA, "2026-03-02T08:01:00Z"));
        assertCode(FICHAJE_FUERA_DE_ORDEN, () -> punch(SALIDA, "2026-03-02T07:59:00Z"));
    }

    @Test void exceptionsReplaceASingleDayWithoutChangingHistory() throws Exception {
        assign(Schedule.Kind.CORRIDO, span("08:00", "16:00"));
        service.addException(new CalendarException("DEMO", MONDAY, null, "Día libre"));
        assertCode(DIA_LIBRE, () -> punch(ENTRADA, "2026-03-02T08:00:00Z"));
        var shift = service.createSchedule(new Schedule(0, "Guardia puntual", Schedule.Kind.GUARDIA,
                EnumSet.of(DayOfWeek.SUNDAY), List.of(span("22:00", "06:00")), 0));
        service.addException(new CalendarException("DEMO", MONDAY.plusDays(1), shift.id(), "Cambio acordado"));
        punch(ENTRADA, "2026-03-03T22:00:00Z");
        punch(SALIDA, "2026-03-04T06:00:00Z");
        assertEquals(Status.LIBRE, open().report("DEMO", MONDAY, MONDAY).getFirst().status());
        assertEquals("Guardia puntual", open().report("DEMO", MONDAY.plusDays(1), MONDAY.plusDays(1)).getFirst().schedule());
        assertEquals(2, open().exceptions("DEMO").size());
    }

    private PresenceService open() throws Exception {
        var database = new SqlitePresenceStore(directory.resolve("test.db"));
        return new PresenceService(database, database, CLOCK);
    }

    private Schedule assign(Schedule.Kind kind, Span... spans) {
        var schedule = service.createSchedule(new Schedule(0, "Horario demo", kind,
                EnumSet.allOf(DayOfWeek.class), List.of(spans), 5));
        service.assign(new Assignment("DEMO", schedule.id(), MONDAY, MONDAY.plusDays(10)));
        return schedule;
    }

    private Punch punch(Punch.Kind kind, String at) {
        return service.punch("DEMO", kind, Instant.parse(at), Punch.Origin.SIMULACION);
    }

    private software.ulpgc.presencia.core.rules.PresenceCalculator.Daily day() {
        return service.report("DEMO", MONDAY, MONDAY).getFirst();
    }

    private Span span(String start, String end) {
        return new Span(LocalTime.parse(start), LocalTime.parse(end));
    }

    private void assertCode(PresenceError.Code code, Runnable action) {
        assertEquals(code, assertThrows(PresenceError.class, action::run).code());
    }
}
