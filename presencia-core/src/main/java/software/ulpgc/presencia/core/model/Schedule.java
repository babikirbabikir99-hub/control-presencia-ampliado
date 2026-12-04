package software.ulpgc.presencia.core.model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public record Schedule(long id, String name, Kind kind, Set<DayOfWeek> days, List<Span> spans, int grace) {
    public enum Kind { CORRIDO, PARTIDO, TURNO, GUARDIA }

    public Schedule {
        name = Person.required(name, "nombre de horario", 60);
        if (kind == null || days == null || days.isEmpty() || spans == null || spans.isEmpty()
                || days.stream().anyMatch(day -> day == null) || spans.stream().anyMatch(span -> span == null)) {
            throw new IllegalArgumentException("Indica un tipo, los días activos y los tramos.");
        }
        if (grace < 0 || grace > 60) throw new IllegalArgumentException("La tolerancia debe estar entre 0 y 60 minutos.");
        days = Set.copyOf(days);
        spans = spans.stream().sorted(Comparator.comparing(Span::start)).toList();

        switch (kind) {
            case CORRIDO -> {
                if (spans.size() != 1 || spans.getFirst().overnight()) {
                    throw new IllegalArgumentException("Un horario corrido tiene un tramo en el mismo día.");
                }
            }
            case PARTIDO -> {
                if (spans.size() != 2 || spans.stream().anyMatch(Span::overnight)
                        || !spans.getFirst().end().isBefore(spans.getLast().start())) {
                    throw new IllegalArgumentException("Un horario partido tiene dos tramos del mismo día separados por una pausa.");
                }
            }
            case TURNO, GUARDIA -> {
                if (spans.size() != 1) throw new IllegalArgumentException("Un turno o guardia tiene un tramo, que puede cruzar medianoche.");
            }
        }
    }

    public boolean runsOn(LocalDate day) {
        return days.contains(day.getDayOfWeek());
    }

    public List<Span.Window> windows(LocalDate day, ZoneId zone) {
        return spans.stream().map(span -> span.on(day, zone))
                .filter(window -> window.start().isBefore(window.end())).toList();
    }

    public Schedule withId(long newId) {
        return new Schedule(newId, name, kind, days, spans, grace);
    }
}
