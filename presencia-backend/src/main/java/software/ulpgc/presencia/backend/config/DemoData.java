package software.ulpgc.presencia.backend.config;

import software.ulpgc.presencia.backend.application.port.in.PresenceUseCases;
import software.ulpgc.presencia.core.model.*;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

final class DemoData {
    private DemoData() {}

    static void seed(PresenceUseCases app) {
        if (!app.people().isEmpty()) return;
        var weekdays = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
        add(app, new Person("OFI-01", "Demo Oficina", "Administración"),
                new Schedule(0, "Oficina · jornada continua", Schedule.Kind.CORRIDO, weekdays,
                        List.of(span("08:00", "16:00")), 5));
        add(app, new Person("RES-01", "Demo Restaurante", "Restauración"),
                new Schedule(0, "Restaurante · jornada partida", Schedule.Kind.PARTIDO, weekdays,
                        List.of(span("09:00", "13:00"), span("16:00", "20:00")), 5));
        add(app, new Person("HOS-01", "Demo Hospital", "Guardias"),
                new Schedule(0, "Hospital · guardia nocturna", Schedule.Kind.GUARDIA, Set.of(DayOfWeek.values()),
                        List.of(span("22:00", "06:00")), 10));
        app.createPerson(new Person("LIB-01", "Demo Sin asignar", "Pruebas"));
    }

    private static void add(PresenceUseCases app, Person person, Schedule schedule) {
        app.createPerson(person);
        var saved = app.createSchedule(schedule);
        app.assign(new Assignment(person.code(), saved.id(), app.today().minusYears(1), app.today().plusYears(1)));
    }

    private static Span span(String start, String end) {
        return new Span(LocalTime.parse(start), LocalTime.parse(end));
    }
}
