package software.ulpgc.presencia.backend.config;

import com.sun.net.httpserver.HttpServer;
import software.ulpgc.presencia.backend.adapter.in.web.PresenceHttpHandler;
import software.ulpgc.presencia.backend.adapter.out.messaging.ActiveMqPunchPublisher;
import software.ulpgc.presencia.backend.adapter.out.persistence.SqlitePresenceStore;
import software.ulpgc.presencia.backend.application.service.PresenceService;
import software.ulpgc.presencia.backend.application.service.PublishPunchEvents;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class BackendMain {
    private BackendMain() {}

    public static void main(String[] args) throws IOException {
        Running backend = start();
        Runtime.getRuntime().addShutdownHook(new Thread(backend::close, "presence-backend-shutdown"));
    }

    public static Running start() throws IOException {
        var env = System.getenv();
        String host = env.getOrDefault("PRESENCE_BACKEND_HOST", "127.0.0.1");
        int port = Integer.parseInt(env.getOrDefault("PRESENCE_BACKEND_PORT", "8091"));
        String origin = env.getOrDefault("PRESENCE_FRONTEND_ORIGIN", "http://localhost:5181");
        ZoneId zone = ZoneId.of(env.getOrDefault("PRESENCE_ZONE", "Atlantic/Canary"));
        boolean demo = Boolean.parseBoolean(env.getOrDefault("PRESENCE_DEMO", "true"));
        Path database = Path.of(env.getOrDefault("PRESENCE_DB", "data/presencia.db"));
        String brokerUrl = env.getOrDefault("PRESENCE_BROKER_URL", "").trim();
        var store = new SqlitePresenceStore(database, !brokerUrl.isEmpty());
        var clock = Clock.system(zone);
        var app = new PresenceService(store, store, clock);
        if (demo) DemoData.seed(app);

        HttpServer server = HttpServer.create(new InetSocketAddress(host, port), 0);
        var handler = new PresenceHttpHandler(app, clock, origin, demo);
        server.createContext("/api/", handler);
        server.createContext("/health", handler);
        var requests = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(requests);
        server.start();
        System.out.printf("API de presencia en http://%s:%d · SQLite en %s%n",
                host, server.getAddress().getPort(), database.toAbsolutePath().normalize());
        if (brokerUrl.isEmpty()) return new Running(server, requests, () -> {});
        try {
            var publisher = new ActiveMqPunchPublisher(brokerUrl, env.get("PRESENCE_BROKER_USER"),
                    env.get("PRESENCE_BROKER_PASSWORD"));
            var relay = new PublishPunchEvents(store, publisher);
            var worker = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform()
                    .daemon().name("presence-outbox").factory());
            worker.scheduleWithFixedDelay(() -> publish(relay), 0, 3, TimeUnit.SECONDS);
            System.out.printf("Publicación ActiveMQ habilitada en la cola %s%n", ActiveMqPunchPublisher.QUEUE);
            return new Running(server, requests, worker::shutdownNow);
        } catch (RuntimeException error) {
            server.stop(0);
            requests.shutdownNow();
            throw error;
        }
    }

    private static void publish(PublishPunchEvents relay) {
        try {
            relay.publishPending();
        } catch (RuntimeException error) {
            System.getLogger(BackendMain.class.getName()).log(System.Logger.Level.WARNING,
                    "El envío a ActiveMQ está pendiente. Se volverá a intentar.");
        }
    }

    public record Running(HttpServer http, ExecutorService requests, Runnable stopPublisher) implements AutoCloseable {
        @Override public void close() {
            http.stop(0);
            requests.shutdownNow();
            stopPublisher.run();
        }
    }
}
