package software.ulpgc.presencia.backend.config;

import com.sun.net.httpserver.HttpServer;
import software.ulpgc.presencia.backend.adapter.in.web.PresenceHttpHandler;
import software.ulpgc.presencia.backend.adapter.out.persistence.SqlitePresenceStore;
import software.ulpgc.presencia.backend.application.service.PresenceService;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.util.concurrent.Executors;

public final class BackendMain {
    private BackendMain() {}

    public static void main(String[] args) throws IOException {
        start();
    }

    public static HttpServer start() throws IOException {
        var env = System.getenv();
        String host = env.getOrDefault("PRESENCE_BACKEND_HOST", "127.0.0.1");
        int port = Integer.parseInt(env.getOrDefault("PRESENCE_BACKEND_PORT", "8091"));
        String origin = env.getOrDefault("PRESENCE_FRONTEND_ORIGIN", "http://localhost:5181");
        ZoneId zone = ZoneId.of(env.getOrDefault("PRESENCE_ZONE", "Atlantic/Canary"));
        boolean demo = Boolean.parseBoolean(env.getOrDefault("PRESENCE_DEMO", "true"));
        Path database = Path.of(env.getOrDefault("PRESENCE_DB", "data/presencia.db"));
        var store = new SqlitePresenceStore(database);
        var clock = Clock.system(zone);
        var app = new PresenceService(store, store, clock);
        if (demo) DemoData.seed(app);

        HttpServer server = HttpServer.create(new InetSocketAddress(host, port), 0);
        server.createContext("/api/", new PresenceHttpHandler(app, clock, origin, demo));
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        System.out.printf("API de presencia en http://%s:%d · SQLite en %s%n",
                host, server.getAddress().getPort(), database.toAbsolutePath().normalize());
        return server;
    }
}
