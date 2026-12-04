package software.ulpgc.presencia.core.rules;

import software.ulpgc.presencia.core.model.Punch;
import software.ulpgc.presencia.core.model.Span.Window;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class PresenceCalculator {
    public enum Status { LIBRE, SIN_HORARIO, PENDIENTE, PRESENTE, AUSENTE, SALIDA_PENDIENTE, COMPLETADO, INCIDENCIA }
    public enum Incident { RETRASO, SALIDA_TEMPRANA, TRAMO_SIN_FICHAJE, AUSENCIA, SALIDA_PENDIENTE }

    public record Daily(LocalDate day, String schedule, Status status, long expected, long worked, long deviation,
                        Set<Incident> incidents, List<Punch> punches) {}

    public Daily calculate(LocalDate day, String label, boolean assigned, List<Window> planned, int grace,
                           List<Punch> punches, Instant now) {
        if (planned.isEmpty()) {
            return new Daily(day, label, assigned ? Status.LIBRE : Status.SIN_HORARIO, 0, 0, 0, Set.of(), punches);
        }

        List<Window> closed = closedIntervals(punches);
        long expected = minutes(planned);
        long worked = minutes(closed);
        boolean open = !punches.isEmpty() && punches.getLast().kind() == Punch.Kind.ENTRADA;
        boolean dayEnded = !now.isBefore(planned.getLast().end());
        EnumSet<Incident> incidents = EnumSet.noneOf(Incident.class);

        if (punches.isEmpty() && dayEnded) incidents.add(Incident.AUSENCIA);
        if (open && dayEnded) incidents.add(Incident.SALIDA_PENDIENTE);
        if (!punches.isEmpty()) {
            List<Window> activity = new ArrayList<>(closed);
            if (open) activity.add(new Window(punches.getLast().time(), now));
            for (Window span : planned) {
                inspectSpan(span, activity, grace, now, incidents);
            }
        }

        Status status = status(punches.isEmpty(), open, dayEnded, incidents);
        return new Daily(day, label, status, expected, worked, worked - expected, Set.copyOf(incidents), punches);
    }

    private void inspectSpan(Window plan, List<Window> activity, int grace, Instant now, Set<Incident> incidents) {
        List<Window> overlaps = activity.stream()
                .filter(punch -> punch.end().isAfter(plan.start()) && punch.start().isBefore(plan.end())).toList();
        if (overlaps.isEmpty()) {
            if (!now.isBefore(plan.end())) incidents.add(Incident.TRAMO_SIN_FICHAJE);
            return;
        }

        if (overlaps.getFirst().start().isAfter(plan.start().plus(Duration.ofMinutes(grace)))) {
            incidents.add(Incident.RETRASO);
        }
        // La salida temprana se determina una vez vencido el tramo. Así una pausa temporal puede recuperarse.
        if (!now.isBefore(plan.end()) && overlaps.getLast().end().isBefore(plan.end().minus(Duration.ofMinutes(grace)))) {
            incidents.add(Incident.SALIDA_TEMPRANA);
        }
    }

    private Status status(boolean empty, boolean open, boolean ended, Set<Incident> incidents) {
        if (empty) return ended ? Status.AUSENTE : Status.PENDIENTE;
        if (open) return ended ? Status.SALIDA_PENDIENTE : Status.PRESENTE;
        if (!incidents.isEmpty()) return Status.INCIDENCIA;
        return ended ? Status.COMPLETADO : Status.PENDIENTE;
    }

    private List<Window> closedIntervals(List<Punch> punches) {
        List<Window> closed = new ArrayList<>();
        for (int i = 1; i < punches.size(); i += 2) {
            closed.add(new Window(punches.get(i - 1).time(), punches.get(i).time()));
        }
        return closed;
    }

    private long minutes(List<Window> windows) {
        return windows.stream().mapToLong(span -> Duration.between(span.start(), span.end()).getSeconds()).sum() / 60;
    }
}
