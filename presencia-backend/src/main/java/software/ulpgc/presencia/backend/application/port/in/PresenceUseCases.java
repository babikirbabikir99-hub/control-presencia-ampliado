package software.ulpgc.presencia.backend.application.port.in;

import software.ulpgc.presencia.core.model.*;
import software.ulpgc.presencia.core.rules.PresenceCalculator.Daily;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

public interface PresenceUseCases {
    List<Person> people();
    Person createPerson(Person person);
    List<Schedule> schedules();
    Schedule createSchedule(Schedule schedule);
    List<Assignment> assignments(String person);
    Assignment assign(Assignment assignment);
    List<CalendarException> exceptions(String person);
    CalendarException addException(CalendarException exception);
    Current current(String person);
    Punch punch(String person, Punch.Kind kind, Instant time, Punch.Origin origin);
    List<Daily> report(String person, LocalDate from, LocalDate to);
    ZoneId zone();
    LocalDate today();

    record Current(Person person, Daily daily, Punch last, boolean inside) {}
}
