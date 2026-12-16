package software.ulpgc.presencia.backend;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import software.ulpgc.presencia.backend.adapter.in.web.PresenceHttpHandler;
import software.ulpgc.presencia.backend.adapter.out.persistence.SqlitePresenceStore;
import software.ulpgc.presencia.backend.application.service.PresenceService;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

final class PresenceHttpHandlerTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();
    private HttpServer server;
    private URI base;

    @BeforeEach
    void start(@TempDir Path directory) throws IOException {
        var store = new SqlitePresenceStore(directory.resolve("turnos.db"));
        var clock = Clock.systemUTC();
        var service = new PresenceService(store, store, clock);
        var handler = new PresenceHttpHandler(service, clock, "http://localhost:5181", false);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/health", handler);
        server.createContext("/api/", handler);
        server.start();
        base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
        client.close();
    }

    @Test
    void exposesHealthAndNode() throws Exception {
        var response = send("/health", null);
        assertEquals(200, response.statusCode());
        assertFalse(response.headers().firstValue("X-Node").orElseThrow().isBlank());
        assertEquals("OK", json.readTree(response.body()).get("status").asText());
    }

    @Test
    void storesThePersonOnceAndReportsConflictAsJson() throws Exception {
        String body = """
                {"code":"of-01","name":"María","team":"Oficina"}
                """;
        var created = send("/api/people", body);
        assertEquals(201, created.statusCode());
        assertEquals("OF-01", json.readTree(created.body()).get("code").asText());
        var duplicate = send("/api/people", body);
        assertEquals(409, duplicate.statusCode());
        assertEquals("PERSONA_DUPLICADA", json.readTree(duplicate.body()).get("code").asText());
        var people = json.readTree(send("/api/people", null).body());
        assertEquals(1, people.size());
        assertEquals("María", people.get(0).get("name").asText());
    }

    @ParameterizedTest
    @CsvSource({
            "/api/people, {, 400, JSON_INVALIDO",
            "/api/people, null, 400, DATOS_INVALIDOS",
            "/api/presence?person=AA&person=BB, , 400, DATOS_INVALIDOS",
            "/api/presence?person=AA, , 404, PERSONA_INEXISTENTE",
            "/api/unknown, , 404, RUTA_INEXISTENTE",
            "/health, {}, 405, METODO_NO_PERMITIDO"
    })
    void returnsStructuredErrors(String path, String body, int status, String code) throws Exception {
        var response = send(path, body);
        assertEquals(status, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
        assertEquals(code, json.readTree(response.body()).get("code").asText());
    }

    private HttpResponse<String> send(String path, String body) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(5));
        if (body != null) {
            request.header("Content-Type", "application/json");
            request.POST(HttpRequest.BodyPublishers.ofString(body));
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
