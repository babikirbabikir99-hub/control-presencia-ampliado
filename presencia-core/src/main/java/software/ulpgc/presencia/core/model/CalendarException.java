package software.ulpgc.presencia.core.model;

import java.time.LocalDate;

public record CalendarException(String person, LocalDate day, Long scheduleId, String reason) {
    public CalendarException {
        person = Person.normalizeCode(person);
        reason = Person.required(reason, "motivo", 100);
        if (day == null || (scheduleId != null && scheduleId <= 0)) {
            throw new IllegalArgumentException("Indica una fecha y un horario válido para la excepción.");
        }
    }
}
