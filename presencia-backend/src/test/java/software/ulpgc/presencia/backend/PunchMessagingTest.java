package software.ulpgc.presencia.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.broker.BrokerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import software.ulpgc.presencia.backend.adapter.out.messaging.ActiveMqPunchPublisher;
import software.ulpgc.presencia.backend.adapter.out.persistence.SqlitePresenceStore;
import software.ulpgc.presencia.backend.application.service.PublishPunchEvents;
import software.ulpgc.presencia.core.model.Person;
import software.ulpgc.presencia.core.model.Punch;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

final class PunchMessagingTest {
    @Test @Timeout(25)
    void sqliteRetainsPendingEventAndActiveMqReceivesItAfterRetry(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("presence.db");
        var now = Instant.parse("2026-01-19T09:00:00Z");
        var day = LocalDate.of(2026, 1, 19);
        var writer = new SqlitePresenceStore(file, true);
        writer.addPerson(new Person("TEST-01", "Persona de prueba", "Pruebas"), now);
        var punch = writer.append(new Punch(0, "TEST-01", day, now, Punch.Kind.ENTRADA, Punch.Origin.SIMULACION));
        var event = writer.pending(10).getFirst();
        assertThrows(IllegalStateException.class, () -> new PublishPunchEvents(writer, value -> {
            throw new IllegalStateException("Broker temporalmente inaccesible");
        }).publishPending());
        assertThrows(IllegalStateException.class, () -> writer.append(punch));

        var store = new SqlitePresenceStore(file, true);
        assertEquals(punch, store.latest("TEST-01").orElseThrow());
        assertEquals(event, store.pending(10).getFirst());
        var broker = new BrokerService();
        broker.setBrokerName("presence-messaging-test");
        broker.setPersistent(false);
        broker.setUseJmx(false);
        var connector = broker.addConnector("tcp://127.0.0.1:0");
        try {
            broker.start();
            assertTrue(broker.waitUntilStarted());
            String url = connector.getPublishableConnectString();
            var relay = new PublishPunchEvents(store, new ActiveMqPunchPublisher(url, null, null));
            relay.publishPending();
            relay.publishPending();
            assertTrue(store.pending(10).isEmpty());

            var factory = new ActiveMQConnectionFactory(url);
            try (var connection = factory.createConnection();
                 var session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
                 var consumer = session.createConsumer(session.createQueue(ActiveMqPunchPublisher.QUEUE))) {
                connection.start();
                var delivered = assertInstanceOf(TextMessage.class, consumer.receive(3000));
                assertEquals(event.id(), delivered.getJMSCorrelationID());
                var payload = new ObjectMapper().readTree(delivered.getText());
                assertEquals("PunchRecorded", payload.get("type").asText());
                assertEquals(punch.id(), payload.get("punchId").asLong());
                assertNull(consumer.receive(150));
            }
        } finally {
            broker.stop();
            broker.waitUntilStopped();
        }
    }
}
