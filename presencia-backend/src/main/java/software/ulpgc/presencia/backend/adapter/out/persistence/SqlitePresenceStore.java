package software.ulpgc.presencia.backend.adapter.out.persistence;

import software.ulpgc.presencia.backend.application.port.out.PlanningStore;
import software.ulpgc.presencia.backend.application.port.out.PunchEventOutbox;
import software.ulpgc.presencia.backend.application.port.out.PunchStore;
import software.ulpgc.presencia.core.model.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

public final class SqlitePresenceStore implements PlanningStore, PunchStore, PunchEventOutbox {
    private final String url;
    private final boolean publishEvents;

    public SqlitePresenceStore(Path database) throws IOException {
        this(database, false);
    }

    public SqlitePresenceStore(Path database, boolean publishEvents) throws IOException {
        this.publishEvents = publishEvents;
        Path file = database.toAbsolutePath().normalize();
        Files.createDirectories(file.getParent());
        url = "jdbc:sqlite:" + file;
        try (var resource = SqlitePresenceStore.class.getResourceAsStream("/schema.sql")) {
            if (resource == null) throw new IOException("No se encontró el esquema SQL.");
            String schema = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            try (var connection = open(); var statement = connection.createStatement()) {
                for (String command : schema.split(";")) {
                    if (!command.isBlank()) statement.executeUpdate(command);
                }
            } catch (SQLException error) {
                throw storageError(error);
            }
        }
    }

    private Connection open() throws SQLException {
        var connection = DriverManager.getConnection(url);
        try (var config = connection.createStatement()) {
            config.execute("PRAGMA foreign_keys = ON");
            config.execute("PRAGMA busy_timeout = 5000");
            return connection;
        } catch (SQLException error) {
            connection.close();
            throw error;
        }
    }

    @Override public List<Person> people() {
        return query("SELECT code, name, team FROM person ORDER BY code", this::personRow);
    }

    @Override public Optional<Person> person(String code) {
        return query("SELECT code, name, team FROM person WHERE code = ?", this::personRow, code).stream().findFirst();
    }

    @Override public void addPerson(Person person, Instant createdAt) {
        update("INSERT INTO person(code,name,team,created_at) VALUES (?,?,?,?)",
                person.code(), person.name(), person.team(), createdAt.toString());
    }

    @Override public List<Schedule> schedules() {
        return readSchedules("SELECT id,name,kind,days,grace FROM schedule ORDER BY id");
    }

    @Override public Optional<Schedule> schedule(long id) {
        return readSchedules("SELECT id,name,kind,days,grace FROM schedule WHERE id = ?", id).stream().findFirst();
    }

    private List<Schedule> readSchedules(String sql, Object... args) {
        try (var connection = open()) {
            return query(connection, sql, row -> scheduleRow(connection, row), args);
        } catch (SQLException error) {
            throw storageError(error);
        }
    }

    @Override public Schedule addSchedule(Schedule schedule, Instant createdAt) {
        try (var connection = open()) {
            connection.setAutoCommit(false);
            try {
                String days = schedule.days().stream().sorted().map(Enum::name).collect(Collectors.joining(","));
                long id = query(connection,
                        "INSERT INTO schedule(name,kind,days,grace,created_at) VALUES (?,?,?,?,?) RETURNING id",
                        row -> row.getLong(1), schedule.name(), schedule.kind().name(), days, schedule.grace(), createdAt.toString()).getFirst();
                int index = 0;
                for (Span span : schedule.spans()) {
                    try (var statement = prepare(connection, "INSERT INTO span VALUES (?,?,?,?)",
                            id, ++index, span.start().toString(), span.end().toString())) {
                        statement.executeUpdate();
                    }
                }
                connection.commit();
                return schedule.withId(id);
            } catch (SQLException error) {
                try { connection.rollback(); } catch (SQLException rollback) { error.addSuppressed(rollback); }
                throw error;
            }
        } catch (SQLException error) {
            throw storageError(error);
        }
    }

    @Override public List<Assignment> assignments(String person) {
        return query("SELECT * FROM assignment WHERE person = ? ORDER BY day_from", row ->
                new Assignment(row.getString("person"), row.getLong("schedule_id"),
                        LocalDate.parse(row.getString("day_from")), LocalDate.parse(row.getString("day_to"))), person);
    }

    @Override public void addAssignment(Assignment a, Instant createdAt) {
        update("INSERT INTO assignment(person,schedule_id,day_from,day_to,created_at) VALUES (?,?,?,?,?)",
                a.person(), a.scheduleId(), a.from().toString(), a.to().toString(), createdAt.toString());
    }

    @Override public List<CalendarException> exceptions(String person) {
        return query("SELECT * FROM calendar_exception WHERE person = ? ORDER BY day", row -> {
            long id = row.getLong("schedule_id");
            Long scheduleId = row.wasNull() ? null : id;
            return new CalendarException(row.getString("person"), LocalDate.parse(row.getString("day")),
                    scheduleId, row.getString("reason"));
        }, person);
    }

    @Override public void addException(CalendarException e, Instant createdAt) {
        update("INSERT INTO calendar_exception(person,day,schedule_id,reason,created_at) VALUES (?,?,?,?,?)",
                e.person(), e.day().toString(), e.scheduleId(), e.reason(), createdAt.toString());
    }

    @Override public Optional<Punch> latest(String person) {
        return query("SELECT * FROM punch WHERE person = ? ORDER BY id DESC LIMIT 1", this::punchRow, person)
                .stream().findFirst();
    }

    @Override public List<Punch> events(String person, LocalDate from, LocalDate to) {
        return query("SELECT * FROM punch WHERE person = ? AND work_day BETWEEN ? AND ? ORDER BY id",
                this::punchRow, person, from.toString(), to.toString());
    }

    @Override public Punch append(Punch punch) {
        try (var connection = open()) {
            connection.setAutoCommit(false);
            try {
                Punch saved = query(connection, """
                        INSERT INTO punch(person,work_day,event_at,kind,origin)
                        VALUES (?,?,?,?,?) RETURNING *
                        """, this::punchRow, punch.person(), punch.workDay().toString(), punch.time().toString(),
                        punch.kind().name(), punch.origin().name()).getFirst();
                if (publishEvents) {
                    try (var insert = prepare(connection, "INSERT INTO punch_outbox(event_id,punch_id) VALUES (?,?)",
                            UUID.randomUUID().toString(), saved.id())) {
                        insert.executeUpdate();
                    }
                }
                connection.commit();
                return saved;
            } catch (SQLException | RuntimeException error) {
                try { connection.rollback(); } catch (SQLException rollback) { error.addSuppressed(rollback); }
                throw error;
            }
        } catch (SQLException error) {
            throw storageError(error);
        }
    }

    @Override public List<Event> pending(int limit) {
        return query("""
                SELECT p.*, o.event_id FROM punch_outbox o JOIN punch p ON p.id = o.punch_id
                ORDER BY p.id LIMIT ?
                """, row -> new Event(row.getString("event_id"), punchRow(row)), limit);
    }

    @Override public void acknowledge(String eventId) {
        update("DELETE FROM punch_outbox WHERE event_id = ?", eventId);
    }

    private Person personRow(ResultSet row) throws SQLException {
        return new Person(row.getString("code"), row.getString("name"), row.getString("team"));
    }

    private Schedule scheduleRow(Connection connection, ResultSet row) throws SQLException {
        long id = row.getLong("id");
        var days = EnumSet.noneOf(DayOfWeek.class);
        Arrays.stream(row.getString("days").split(",")).map(DayOfWeek::valueOf).forEach(days::add);
        var spans = query(connection, "SELECT start_time,end_time FROM span WHERE schedule_id = ? ORDER BY ordinal",
                span -> new Span(LocalTime.parse(span.getString(1)), LocalTime.parse(span.getString(2))), id);
        return new Schedule(id, row.getString("name"), Schedule.Kind.valueOf(row.getString("kind")),
                days, spans, row.getInt("grace"));
    }

    private Punch punchRow(ResultSet row) throws SQLException {
        return new Punch(row.getLong("id"), row.getString("person"), LocalDate.parse(row.getString("work_day")),
                Instant.parse(row.getString("event_at")), Punch.Kind.valueOf(row.getString("kind")),
                Punch.Origin.valueOf(row.getString("origin")));
    }

    private void update(String sql, Object... args) {
        try (var connection = open(); var statement = prepare(connection, sql, args)) {
            statement.executeUpdate();
        } catch (SQLException error) {
            throw storageError(error);
        }
    }

    private <T> List<T> query(String sql, Row<T> mapper, Object... args) {
        try (var connection = open()) {
            return query(connection, sql, mapper, args);
        } catch (SQLException error) {
            throw storageError(error);
        }
    }

    private <T> List<T> query(Connection connection, String sql, Row<T> mapper, Object... args) throws SQLException {
        List<T> values = new ArrayList<>();
        try (var statement = prepare(connection, sql, args); var rows = statement.executeQuery()) {
            while (rows.next()) values.add(mapper.read(rows));
        }
        return values;
    }

    private PreparedStatement prepare(Connection connection, String sql, Object... args) throws SQLException {
        var statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
            return statement;
        } catch (SQLException error) {
            statement.close();
            throw error;
        }
    }

    private IllegalStateException storageError(SQLException error) {
        return new IllegalStateException("No se pudo acceder al registro de presencia.", error);
    }

    @FunctionalInterface
    private interface Row<T> {
        T read(ResultSet row) throws SQLException;
    }
}
