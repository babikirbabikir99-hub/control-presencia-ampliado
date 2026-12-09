package software.ulpgc.presencia.backend.application.service;

import software.ulpgc.presencia.backend.application.port.in.PresenceUseCases;
import software.ulpgc.presencia.backend.application.port.out.PlanningStore;
import software.ulpgc.presencia.backend.application.port.out.PunchStore;
import software.ulpgc.presencia.core.model.*;
import software.ulpgc.presencia.core.rules.PresenceCalculator;
import software.ulpgc.presencia.core.rules.PresenceCalculator.Daily;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;

import static software.ulpgc.presencia.backend.application.service.PresenceError.Code.*;

public final class PresenceService implements PresenceUseCases {
    private static final Duration MAX_OPEN_INTERVAL = Duration.ofHours(24);
    private final PlanningStore planning;
    private final PunchStore punches;
    private final Clock clock;
    private final WorkCalendar calendar;
    private final PresenceCalculator calculator = new PresenceCalculator();

    public PresenceService(PlanningStore planning, PunchStore punches, Clock clock) {
        this.planning = planning;
        this.punches = punches;
        this.clock = clock;
        this.calendar = new WorkCalendar(planning, clock.getZone());
    }

    @Override public List<Person> people() { return planning.people(); }
    @Override public List<Schedule> schedules() { return planning.schedules(); }
    @Override public ZoneId zone() { return clock.getZone(); }
    @Override public LocalDate today() { return LocalDate.now(clock); }

    @Override
    public synchronized Person createPerson(Person person) {
        if (planning.person(person.code()).isPresent()) {
            throw new PresenceError(PERSONA_DUPLICADA, "Ese código de persona ya existe.");
        }
        planning.addPerson(person, clock.instant());
        return person;
    }

    @Override
    public synchronized Schedule createSchedule(Schedule schedule) {
        return planning.addSchedule(schedule, clock.instant());
    }

    @Override
    public synchronized List<Assignment> assignments(String person) {
        return planning.assignments(person(person).code());
    }

    @Override
    public synchronized Assignment assign(Assignment assignment) {
        person(assignment.person());
        checkSchedule(assignment.scheduleId());
        boolean overlaps = planning.assignments(assignment.person()).stream()
                .anyMatch(existing -> !existing.to().isBefore(assignment.from()) && !existing.from().isAfter(assignment.to()));
        if (overlaps) throw new PresenceError(PERIODO_SOLAPADO, "Ya existe una asignación que coincide con ese periodo.");
        planning.addAssignment(assignment, clock.instant());
        return assignment;
    }

    @Override
    public synchronized List<CalendarException> exceptions(String person) {
        return planning.exceptions(person(person).code());
    }

    @Override
    public synchronized CalendarException addException(CalendarException exception) {
        String code = person(exception.person()).code();
        if (exception.scheduleId() != null) checkSchedule(exception.scheduleId());
        var plan = calendar.load(code);
        if (plan.assignmentOn(exception.day()).isEmpty()) {
            throw new PresenceError(FUERA_PERIODO, "La fecha de la excepción queda fuera del periodo asignado.");
        }
        if (plan.exceptions().stream().anyMatch(value -> value.day().equals(exception.day()))) {
            throw new PresenceError(EXCEPCION_DUPLICADA, "Ya existe una excepción en esa fecha.");
        }
        if (!punches.events(code, exception.day(), exception.day()).isEmpty()) {
            throw new PresenceError(JORNADA_CON_FICHAJES, "La jornada ya tiene fichajes y conserva su planificación original.");
        }
        planning.addException(exception, clock.instant());
        return exception;
    }

    @Override
    public synchronized Current current(String code) {
        Person person = person(code);
        Instant now = clock.instant();
        var plans = calendar.load(person.code());
        Punch last = punches.latest(person.code()).orElse(null);
        boolean inside = last != null && last.kind() == Punch.Kind.ENTRADA;
        LocalDate day = inside ? last.workDay() : workDay(now, plans);
        return new Current(person, summarize(day, plans, punches.events(person.code(), day, day), now), last, inside);
    }

    @Override
    public synchronized Punch punch(String code, Punch.Kind kind, Instant time, Punch.Origin origin) {
        Person person = person(code);
        if (kind == null || time == null || origin == null) throw new IllegalArgumentException("Indica el tipo y la fecha del fichaje.");
        if (time.isAfter(clock.instant())) throw new IllegalArgumentException("La fecha de fichaje no puede estar en el futuro.");

        var plans = calendar.load(person.code());
        Punch last = punches.latest(person.code()).orElse(null);
        boolean inside = last != null && last.kind() == Punch.Kind.ENTRADA;
        if (last != null && time.isBefore(last.time())) {
            throw new PresenceError(FICHAJE_FUERA_DE_ORDEN, "El fichaje debe ser posterior al último registrado.");
        }
        if (last != null && time.equals(last.time())) {
            throw new PresenceError(FICHAJE_DUPLICADO, "Ya existe un fichaje de esta persona en ese instante.");
        }
        if (inside && kind == Punch.Kind.ENTRADA) {
            throw new PresenceError(FICHAJE_DUPLICADO, "Ya hay una entrada abierta. Registra primero la salida.");
        }
        if (!inside && kind == Punch.Kind.SALIDA) {
            throw new PresenceError(SALIDA_SIN_ENTRADA, "Registra una entrada antes de fichar la salida.");
        }

        LocalDate day = inside ? last.workDay() : workDay(time, plans);
        var plan = plans.on(day);
        if (!plan.assigned()) {
            if (plans.assignments().isEmpty()) throw new PresenceError(SIN_HORARIO, "La persona todavía no tiene horario asignado.");
            throw new PresenceError(FUERA_PERIODO, "La fecha queda fuera del periodo de asignación.");
        }
        if (plan.windows().isEmpty()) throw new PresenceError(DIA_LIBRE, "Ese día no tiene tramos programados.");
        if (inside && Duration.between(last.time(), time).compareTo(MAX_OPEN_INTERVAL) > 0) {
            throw new PresenceError(SALIDA_DE_OTRA_JORNADA, "La salida supera 24 horas desde la entrada. Revisa la jornada.");
        }

        return punches.append(new Punch(0, person.code(), day, time, kind, origin));
    }

    @Override
    public synchronized List<Daily> report(String person, LocalDate from, LocalDate to) {
        String code = person(person).code();
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 92) {
            throw new IllegalArgumentException("Elige un periodo de consulta de 1 a 93 días.");
        }
        var plans = calendar.load(code);
        var events = punches.events(code, from, to).stream().collect(Collectors.groupingBy(Punch::workDay));
        Instant now = clock.instant();
        var days = from.datesUntil(to.plusDays(1)).toList();
        // El cálculo de cada día es independiente. Las consultas a SQLite ya terminaron.
        var stream = days.size() >= 28 ? days.parallelStream() : days.stream();
        return stream.map(day -> summarize(day, plans, events.getOrDefault(day, List.of()), now)).toList();
    }

    private LocalDate workDay(Instant time, WorkCalendar.Calendar plans) {
        LocalDate day = time.atZone(zone()).toLocalDate();
        LocalDate yesterday = day.minusDays(1);
        boolean withinPreviousShift = plans.on(yesterday).windows().stream()
                .anyMatch(window -> !time.isBefore(window.start()) && time.isBefore(window.end()));
        return withinPreviousShift ? yesterday : day;
    }

    private Daily summarize(LocalDate day, WorkCalendar.Calendar plans, List<Punch> events, Instant now) {
        var plan = plans.on(day);
        return calculator.calculate(day, plan.label(), plan.assigned(), plan.windows(), plan.grace(), events, now);
    }

    private Person person(String code) {
        return planning.person(Person.normalizeCode(code)).orElseThrow(() ->
                new PresenceError(PERSONA_INEXISTENTE, "No existe esa persona."));
    }

    private void checkSchedule(long id) {
        if (planning.schedule(id).isEmpty()) throw new PresenceError(HORARIO_INEXISTENTE, "No existe ese horario.");
    }
}
