package software.ulpgc.presencia.backend.application.port.out;

import software.ulpgc.presencia.core.model.Punch;

import java.util.List;

/** Fichajes confirmados en la base de datos y pendientes de publicar. */
public interface PunchEventOutbox {
    List<Event> pending(int limit);
    void acknowledge(String eventId);

    record Event(String id, Punch punch) {}
}
