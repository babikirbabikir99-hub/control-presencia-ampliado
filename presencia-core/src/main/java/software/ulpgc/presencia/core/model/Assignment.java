package software.ulpgc.presencia.core.model;

import java.time.LocalDate;

public record Assignment(String person, long scheduleId, LocalDate from, LocalDate to) {
    public Assignment {
        person = Person.normalizeCode(person);
        if (scheduleId <= 0 || from == null || to == null || to.isBefore(from)) {
            throw new IllegalArgumentException("Elige un horario y un periodo de asignación válido.");
        }
    }
}
