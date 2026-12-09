package software.ulpgc.presencia.backend.application.service;

import software.ulpgc.presencia.backend.application.port.out.PunchEventOutbox;
import software.ulpgc.presencia.backend.application.port.out.PunchEventPublisher;

public final class PublishPunchEvents {
    private static final int BATCH_SIZE = 25;
    private final PunchEventOutbox outbox;
    private final PunchEventPublisher publisher;

    public PublishPunchEvents(PunchEventOutbox outbox, PunchEventPublisher publisher) {
        this.outbox = outbox;
        this.publisher = publisher;
    }

    public void publishPending() {
        for (var event : outbox.pending(BATCH_SIZE)) {
            if (Thread.currentThread().isInterrupted()) return;
            publisher.publish(event);
            outbox.acknowledge(event.id());
        }
    }
}
