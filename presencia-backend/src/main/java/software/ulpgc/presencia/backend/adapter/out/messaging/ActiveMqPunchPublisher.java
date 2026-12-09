package software.ulpgc.presencia.backend.adapter.out.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.jms.DeliveryMode;
import jakarta.jms.JMSException;
import jakarta.jms.Session;
import org.apache.activemq.ActiveMQConnectionFactory;
import software.ulpgc.presencia.backend.application.port.out.PunchEventOutbox;
import software.ulpgc.presencia.backend.application.port.out.PunchEventPublisher;

import java.util.Map;

public final class ActiveMqPunchPublisher implements PunchEventPublisher {
    public static final String QUEUE = "presence.punch-recorded";
    private final ObjectMapper json = new ObjectMapper();
    private final ActiveMQConnectionFactory factory;

    public ActiveMqPunchPublisher(String url, String user, String password) {
        factory = new ActiveMQConnectionFactory(user, password, url);
        factory.setConnectResponseTimeout(3000);
        factory.setSendTimeout(3000);
        factory.setCloseTimeout(1000);
        factory.setAlwaysSyncSend(true);
    }

    @Override public void publish(PunchEventOutbox.Event event) {
        var punch = event.punch();
        try (var connection = factory.createConnection();
             var session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
             var producer = session.createProducer(session.createQueue(QUEUE))) {
            String body = json.writeValueAsString(Map.of(
                    "type", "PunchRecorded", "eventId", event.id(), "punchId", punch.id(),
                    "personCode", punch.person(), "workDay", punch.workDay().toString(),
                    "recordedAt", punch.time().toString(), "kind", punch.kind().name(),
                    "origin", punch.origin().name()));
            var message = session.createTextMessage(body);
            message.setJMSCorrelationID(event.id());
            producer.send(message, DeliveryMode.PERSISTENT, 4, 0);
        } catch (JMSException | JsonProcessingException error) {
            throw new IllegalStateException("El evento de fichaje sigue pendiente.", error);
        }
    }
}
