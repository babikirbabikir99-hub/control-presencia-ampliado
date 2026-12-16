package software.ulpgc.presencia.backend.adapter.in.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.exc.ValueInstantiationException;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import software.ulpgc.presencia.backend.application.port.in.PresenceUseCases;
import software.ulpgc.presencia.backend.application.service.PresenceError;
import software.ulpgc.presencia.core.model.*;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class PresenceHttpHandler implements HttpHandler {
    private static final int MAX_BODY = 8192;
    private final PresenceUseCases app;
    private final Clock clock;
    private final String origin;
    private final boolean demo;
    private final String node = System.getenv().getOrDefault("PRESENCE_NODE", "presencia");
    private final ObjectMapper json = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public PresenceHttpHandler(PresenceUseCases app, Clock clock, String origin, boolean demo) {
        this.app = app;
        this.clock = clock;
        this.origin = origin;
        this.demo = demo;
    }

    @Override public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            var response = exchange.getResponseHeaders();
            response.set("Cache-Control", "no-store");
            response.set("X-Node", node);
            response.set("Vary", "Origin");
            String requestOrigin = exchange.getRequestHeaders().getFirst("Origin");
            if (requestOrigin != null && !requestOrigin.equals(origin)) {
                error(exchange, 403, "ORIGEN_NO_PERMITIDO", "Abre el frontend en el origen configurado.");
                return;
            }
            if (origin.equals(requestOrigin)) {
                response.set("Access-Control-Allow-Origin", origin);
                response.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
                response.set("Access-Control-Allow-Headers", "Content-Type");
            }
            if (exchange.getRequestURI().getPath().equals("/health")) {
                if (exchange.getRequestMethod().equals("GET")) {
                    send(exchange, 200, Map.of("status", "OK"));
                } else {
                    response.set("Allow", "GET");
                    error(exchange, 405, "METODO_NO_PERMITIDO", "Método no permitido.");
                }
                return;
            }
            String method = exchange.getRequestMethod();
            if (method.equals("OPTIONS")) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            try {
                switch (method) {
                    case "GET" -> get(exchange);
                    case "POST" -> post(exchange);
                    default -> error(exchange, 405, "METODO_NO_PERMITIDO", "Método no permitido.");
                }
            } catch (PresenceError domain) {
                int status = switch (domain.code()) {
                    case PERSONA_INEXISTENTE, HORARIO_INEXISTENTE -> 404;
                    default -> 409;
                };
                error(exchange, status, domain.code().name(), domain.getMessage());
            } catch (ValueInstantiationException invalid) {
                if (invalid.getCause() instanceof IllegalArgumentException validation) {
                    error(exchange, 400, "DATOS_INVALIDOS", validation.getMessage());
                } else {
                    error(exchange, 400, "JSON_INVALIDO", "Revisa los valores de la petición.");
                }
            } catch (JsonProcessingException malformed) {
                error(exchange, 400, "JSON_INVALIDO", "Revisa los nombres de los campos, los valores y el formato JSON.");
            } catch (IllegalArgumentException | DateTimeException invalid) {
                error(exchange, 400, "DATOS_INVALIDOS", invalid.getMessage());
            } catch (IllegalStateException storage) {
                System.getLogger(getClass().getName()).log(System.Logger.Level.ERROR, "Error de persistencia", storage);
                error(exchange, 500, "ERROR_PERSISTENCIA", "No se pudo acceder al registro de presencia.");
            }
        }
    }

    private void get(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        Map<String, String> query = parameters(exchange.getRequestURI().getRawQuery());
        Object result = switch (path) {
            case "/api/meta" -> Map.of("zone", app.zone().getId(), "today", app.today(), "demo", demo);
            case "/api/people" -> app.people();
            case "/api/schedules" -> app.schedules();
            case "/api/assignments" -> app.assignments(query.get("person"));
            case "/api/exceptions" -> app.exceptions(query.get("person"));
            case "/api/presence" -> app.current(query.get("person"));
            case "/api/report" -> app.report(query.get("person"), date(query.get("from")), date(query.get("to")));
            default -> null;
        };
        if (result == null) error(exchange, 404, "RUTA_INEXISTENTE", "Esa ruta no existe.");
        else send(exchange, 200, result);
    }

    private void post(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        Object result = switch (path) {
            case "/api/people" -> app.createPerson(body(exchange, Person.class));
            case "/api/schedules" -> {
                var value = body(exchange, ScheduleInput.class);
                if (value.grace() == null) throw new IllegalArgumentException("Indica la tolerancia en minutos.");
                yield app.createSchedule(new Schedule(0, value.name(), value.kind(), value.days(), value.spans(), value.grace()));
            }
            case "/api/assignments" -> app.assign(body(exchange, Assignment.class));
            case "/api/exceptions" -> app.addException(body(exchange, CalendarException.class));
            case "/api/punches" -> {
                var value = body(exchange, PunchInput.class);
                boolean simulated = value.at() != null;
                if (simulated && !demo) throw new IllegalArgumentException("La fecha manual solo está disponible en modo de demostración.");
                yield app.punch(value.person(), value.kind(), simulated ? manualTime(value.at()) : clock.instant(),
                        simulated ? Punch.Origin.SIMULACION : Punch.Origin.WEB);
            }
            default -> null;
        };
        if (result == null) error(exchange, 404, "RUTA_INEXISTENTE", "Esa ruta no existe.");
        else send(exchange, 201, result);
    }

    private Instant manualTime(LocalDateTime local) {
        var offsets = app.zone().getRules().getValidOffsets(local);
        if (offsets.size() != 1) {
            throw new IllegalArgumentException("La hora local es inexistente o ambigua por el cambio horario.");
        }
        return local.toInstant(offsets.getFirst());
    }

    private LocalDate date(String text) {
        return text == null ? null : LocalDate.parse(text);
    }

    private <T> T body(HttpExchange exchange, Class<T> type) throws IOException {
        String content = exchange.getRequestHeaders().getFirst("Content-Type");
        if (content == null || !content.split(";", 2)[0].strip().equalsIgnoreCase("application/json")) {
            throw new IllegalArgumentException("Envía la petición como application/json.");
        }
        byte[] data = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
        if (data.length > MAX_BODY) throw new IllegalArgumentException("La petición excede el tamaño permitido.");
        T request = json.readValue(data, type);
        if (request == null) throw new IllegalArgumentException("La petición necesita un objeto JSON.");
        return request;
    }

    private Map<String, String> parameters(String query) {
        Map<String, String> result = new HashMap<>();
        if (query == null || query.isEmpty()) return result;
        for (String item : query.split("&")) {
            String[] pair = item.split("=", 2);
            if (pair.length != 2) throw new IllegalArgumentException("Parámetro de consulta incompleto.");
            String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
            if (result.putIfAbsent(key, URLDecoder.decode(pair[1], StandardCharsets.UTF_8)) != null) {
                throw new IllegalArgumentException("Parámetro de consulta duplicado.");
            }
        }
        return result;
    }

    private void error(HttpExchange exchange, int status, String code, String message) throws IOException {
        send(exchange, status, Map.of("code", code, "message", message == null ? "Solicitud inválida." : message));
    }

    private void send(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = json.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private record ScheduleInput(String name, Schedule.Kind kind, Set<DayOfWeek> days, java.util.List<Span> spans, Integer grace) {}
    private record PunchInput(String person, Punch.Kind kind, LocalDateTime at) {}
}
