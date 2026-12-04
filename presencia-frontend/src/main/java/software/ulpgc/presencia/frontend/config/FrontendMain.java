package software.ulpgc.presencia.frontend.config;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;

public final class FrontendMain {
    private static final Map<String, String> MIME = Map.of(
            "html", "text/html", "css", "text/css", "js", "text/javascript");

    private FrontendMain() {}

    public static void main(String[] args) throws IOException {
        start();
    }

    public static HttpServer start() throws IOException {
        var env = System.getenv();
        String host = env.getOrDefault("PRESENCE_FRONTEND_HOST", "127.0.0.1");
        int port = Integer.parseInt(env.getOrDefault("PRESENCE_FRONTEND_PORT", "5181"));
        URI api = URI.create(env.getOrDefault("PRESENCE_API_URL", "http://localhost:8091"));
        if (api.getHost() == null || !("http".equals(api.getScheme()) || "https".equals(api.getScheme()))) {
            throw new IllegalArgumentException("PRESENCE_API_URL debe ser una URL HTTP o HTTPS.");
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(host, port), 0);
        server.createContext("/", exchange -> serve(exchange, api.toASCIIString()));
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        System.out.printf("Panel de presencia en http://%s:%d%n",
                host.equals("127.0.0.1") ? "localhost" : host, server.getAddress().getPort());
        return server;
    }

    private static void serve(HttpExchange exchange, String api) throws IOException {
        try (exchange) {
            if (!exchange.getRequestMethod().equals("GET")) {
                exchange.getResponseHeaders().set("Allow", "GET");
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            String path = exchange.getRequestURI().getPath();
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            if (path.equals("/config")) {
                send(exchange, "text/plain", api.getBytes(StandardCharsets.UTF_8));
                return;
            }
            if (path.equals("/")) path = "/index.html";
            if (!path.matches("/[a-z/-]+\\.(html|css|js)")) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            try (var asset = FrontendMain.class.getResourceAsStream("/web" + path)) {
                if (asset == null) {
                    exchange.sendResponseHeaders(404, -1);
                    return;
                }
                send(exchange, MIME.get(path.substring(path.lastIndexOf('.') + 1)), asset.readAllBytes());
            }
        }
    }

    private static void send(HttpExchange exchange, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
