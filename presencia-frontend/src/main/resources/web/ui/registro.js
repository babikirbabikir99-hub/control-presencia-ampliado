import { id, tell, submitting, labels, tone, formatMinutes, eventRow, dateLabel } from "./shared.js";

export function clockModule(app, meta) {
    const select = id("clock-person");
    const form = id("clock-form");
    const feedback = id("clock-feedback");
    let sequence = 0;
    id("simulation").hidden = !meta.demo;

    async function refresh() {
        const ticket = ++sequence;
        const code = select.value;
        const status = id("clock-status");
        try {
            const state = code ? await app.current(code) : null;
            if (ticket !== sequence) return;
            const day = state?.daily;
            const latestDay = state?.last?.workDay;
            const recent = latestDay && latestDay !== day.day
                ? (await app.report(code, latestDay, latestDay))[0]
                : day;
            if (ticket !== sequence) return;
            status.textContent = labels[day?.status] ?? "Sin seleccionar";
            status.className = "badge " + tone(day?.status);
            id("clock-day").textContent = day ? "Jornada asignada · " + dateLabel(day.day) : "Jornada asignada";
            id("clock-schedule").textContent = day?.schedule ?? "—";
            id("clock-worked").textContent = day ? formatMinutes(day.worked) : "—";
            id("clock-expected").textContent = day ? formatMinutes(day.expected) : "—";
            id("clock-deviation").textContent = day ? formatMinutes(day.deviation, true) : "—";
            const events = recent?.punches ?? [];
            id("events-empty").hidden = events.length > 0;
            id("events-date").textContent = recent ? dateLabel(recent.day) : "";
            id("clock-events").replaceChildren(...events.slice(-8).reverse().map(punch => eventRow(punch, meta.zone, true)));
        } catch (error) {
            if (ticket === sequence) tell(feedback, error.message, true);
        }
    }

    select.addEventListener("change", () => { tell(feedback); refresh(); });
    submitting(form, async (data, kind) => {
        tell(feedback);
        const punch = { person: data.get("person"), kind: kind ?? "ENTRADA" };
        if (meta.demo && id("simulation").open && data.get("at")) punch.at = data.get("at");
        try {
            const saved = await app.punch(punch);
            tell(feedback, labels[saved.kind] + " registrada para la jornada del " + dateLabel(saved.workDay) + ".");
            await refresh();
        } catch (error) {
            tell(feedback, error.message, true);
        }
    });

    return refresh;
}
