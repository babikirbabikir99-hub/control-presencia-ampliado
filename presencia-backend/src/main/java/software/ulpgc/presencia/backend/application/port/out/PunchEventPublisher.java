package software.ulpgc.presencia.backend.application.port.out;

@FunctionalInterface
public interface PunchEventPublisher {
    /** Devuelve el control una vez que el broker ha aceptado el mensaje persistente. */
    void publish(PunchEventOutbox.Event event);
}
