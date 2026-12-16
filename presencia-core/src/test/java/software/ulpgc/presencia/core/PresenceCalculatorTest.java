package software.ulpgc.presencia.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import software.ulpgc.presencia.core.model.Punch;
import software.ulpgc.presencia.core.model.Span.Window;
import software.ulpgc.presencia.core.rules.PresenceCalculator;
import software.ulpgc.presencia.core.rules.PresenceCalculator.Incident;
import software.ulpgc.presencia.core.rules.PresenceCalculator.Status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static software.ulpgc.presencia.core.model.Punch.Kind.*;

final class PresenceCalculatorTest {
    private static final LocalDate DAY = LocalDate.of(2026, 3, 2);
    private static final List<Window> OFFICE = List.of(new Window(at("08:00"), at("16:00")));
    private final PresenceCalculator calculator = new PresenceCalculator();

    @ParameterizedTest
    @CsvSource({
            "12:59, PENDIENTE,",
            "13:00, INCIDENCIA, TRAMO_SIN_FICHAJE",
            "19:59, INCIDENCIA, TRAMO_SIN_FICHAJE",
            "20:00, AUSENTE, AUSENCIA"
    })
    void distinguishesAMissedShiftFromAnEntireDayOfAbsence(String now, Status expected, Incident incident) {
        var plan = List.of(new Window(at("09:00"), at("13:00")), new Window(at("16:00"), at("20:00")));
        var day = calculator.calculate(DAY, "Partido", true, plan, 5, List.of(), at(now));
        assertEquals(expected, day.status());
        assertEquals(480, day.expected());
        assertEquals(-480, day.deviation());
        assertEquals(incident == null ? Set.of() : Set.of(incident), day.incidents());
    }

    @ParameterizedTest
    @CsvSource({"08:05, 15:55, false, false", "08:05:01, 15:55, true, false", "08:05, 15:54:59, false, true"})
    void appliesGraceAtBothBoundaries(String entry, String exit, boolean late, boolean early) {
        var punches = List.of(punch(ENTRADA, entry), punch(SALIDA, exit));
        var day = calculator.calculate(DAY, "Oficina", true, OFFICE, 5, punches, at("16:00"));
        assertEquals(late, day.incidents().contains(Incident.RETRASO));
        assertEquals(early, day.incidents().contains(Incident.SALIDA_TEMPRANA));
    }

    @Test void sumsFractionsBeforeConvertingToMinutes() {
        var punches = List.of(punch(ENTRADA, "08:00"), punch(SALIDA, "08:00:29.500"),
                punch(ENTRADA, "08:01"), punch(SALIDA, "08:01:30.500"));
        var day = calculator.calculate(DAY, "Oficina", true, OFFICE, 5, punches, at("16:00"));
        assertEquals(1, day.worked());
        assertEquals(-479, day.deviation());
    }

    @Test void anOpenEntryCountsForIncidentsButDoesNotAccumulateMinutes() {
        var punches = new ArrayList<>(List.of(punch(ENTRADA, "08:10")));
        var day = calculator.calculate(DAY, "Oficina", true, OFFICE, 5, punches, at("16:00"));
        punches.clear();
        assertEquals(Status.SALIDA_PENDIENTE, day.status());
        assertEquals(0, day.worked());
        assertEquals(Set.of(Incident.RETRASO, Incident.SALIDA_PENDIENTE), day.incidents());
        assertEquals(1, day.punches().size());
        assertThrows(UnsupportedOperationException.class, day.punches()::clear);
        assertThrows(UnsupportedOperationException.class, day.incidents()::clear);
    }

    private static Instant at(String time) {
        return DAY.atTime(LocalTime.parse(time)).toInstant(ZoneOffset.UTC);
    }

    private static Punch punch(Punch.Kind kind, String time) {
        return new Punch(0, "OFI-01", DAY, at(time), kind, Punch.Origin.SIMULACION);
    }
}
