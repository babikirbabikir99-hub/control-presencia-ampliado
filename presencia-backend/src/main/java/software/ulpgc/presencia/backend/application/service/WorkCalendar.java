package software.ulpgc.presencia.backend.application.service;

import software.ulpgc.presencia.backend.application.port.out.PlanningStore;
import software.ulpgc.presencia.core.model.Assignment;
import software.ulpgc.presencia.core.model.CalendarException;
import software.ulpgc.presencia.core.model.Schedule;
import software.ulpgc.presencia.core.model.Span.Window;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

final class WorkCalendar {
    private final PlanningStore store;
    private final ZoneId zone;

    WorkCalendar(PlanningStore store, ZoneId zone) {
        this.store = store;
        this.zone = zone;
    }

    Calendar load(String person) {
        return new Calendar(store.assignments(person), store.exceptions(person), store.schedules(), zone);
    }

    record Calendar(List<Assignment> assignments, List<CalendarException> exceptions,
                    List<Schedule> schedules, ZoneId zone) {
        Optional<Assignment> assignmentOn(LocalDate day) {
            return assignments.stream().filter(a -> !day.isBefore(a.from()) && !day.isAfter(a.to())).findFirst();
        }

        DayPlan on(LocalDate day) {
            var assignment = assignmentOn(day);
            if (assignment.isEmpty()) return new DayPlan(false, "Sin horario", List.of(), 0);

            var exception = exceptions.stream().filter(e -> e.day().equals(day)).findFirst();
            if (exception.isPresent()) {
                CalendarException special = exception.get();
                if (special.scheduleId() == null) return new DayPlan(true, special.reason(), List.of(), 0);
                Schedule schedule = schedule(special.scheduleId());
                // Una sustitución explícita se aplica ese día aunque no coincida su patrón semanal.
                return new DayPlan(true, schedule.name(), schedule.windows(day, zone), schedule.grace());
            }

            Schedule schedule = schedule(assignment.get().scheduleId());
            return new DayPlan(true, schedule.name(),
                    schedule.runsOn(day) ? schedule.windows(day, zone) : List.of(), schedule.grace());
        }

        private Schedule schedule(long id) {
            return schedules.stream().filter(value -> value.id() == id).findFirst().orElseThrow();
        }
    }

    record DayPlan(boolean assigned, String label, List<Window> windows, int grace) {}
}
