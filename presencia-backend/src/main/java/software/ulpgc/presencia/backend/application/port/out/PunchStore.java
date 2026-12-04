package software.ulpgc.presencia.backend.application.port.out;

import software.ulpgc.presencia.core.model.Punch;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PunchStore {
    Optional<Punch> latest(String person);
    List<Punch> events(String person, LocalDate from, LocalDate to);
    Punch append(Punch punch);
}
