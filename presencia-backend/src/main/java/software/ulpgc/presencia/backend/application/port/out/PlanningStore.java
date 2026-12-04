package software.ulpgc.presencia.backend.application.port.out;

import software.ulpgc.presencia.core.model.Assignment;
import software.ulpgc.presencia.core.model.CalendarException;
import software.ulpgc.presencia.core.model.Person;
import software.ulpgc.presencia.core.model.Schedule;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PlanningStore {
    List<Person> people();
    Optional<Person> person(String code);
    void addPerson(Person person, Instant createdAt);
    List<Schedule> schedules();
    Optional<Schedule> schedule(long id);
    Schedule addSchedule(Schedule schedule, Instant createdAt);
    List<Assignment> assignments(String person);
    void addAssignment(Assignment assignment, Instant createdAt);
    List<CalendarException> exceptions(String person);
    void addException(CalendarException exception, Instant createdAt);
}
