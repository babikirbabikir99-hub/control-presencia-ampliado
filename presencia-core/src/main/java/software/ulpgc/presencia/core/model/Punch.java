package software.ulpgc.presencia.core.model;

import java.time.Instant;
import java.time.LocalDate;

public record Punch(long id, String person, LocalDate workDay, Instant time, Kind kind, Origin origin) {
    public enum Kind { ENTRADA, SALIDA }
    public enum Origin { WEB, SIMULACION }
}
