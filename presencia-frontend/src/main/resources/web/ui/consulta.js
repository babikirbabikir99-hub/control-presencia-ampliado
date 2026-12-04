import { id, element, tell, submitting, labels, badge, dateLabel, addDays, formatMinutes, eventRow } from "./shared.js";

export function reportModule(app, meta) {
    const form = id("report-form");
    const filter = id("report-filter");
    const feedback = id("report-feedback");
    let result = null;
    id("report-from").value = addDays(meta.today, -6);
    id("report-to").value = meta.today;

    const filtered = () => result?.days.filter(day =>
        !filter.value || (filter.value === "all" ? day.incidents.length > 0 : day.incidents.includes(filter.value))) ?? [];

    function render() {
        const days = filtered();
        const totals = (field) => days.reduce((sum, day) => sum + day[field], 0);
        id("report-worked").textContent = result ? formatMinutes(totals("worked")) : "—";
        id("report-expected").textContent = result ? formatMinutes(totals("expected")) : "—";
        id("report-deviation").textContent = result ? formatMinutes(totals("deviation"), true) : "—";
        id("report-incidents").textContent = result ? days.filter(day => day.incidents.length).length : "—";
        id("report-empty").hidden = days.length > 0;
        id("report-empty").textContent = result ? "Ninguna jornada coincide con el filtro." : "Selecciona una persona y un periodo.";
        id("export").disabled = days.length === 0;
        id("report-days").replaceChildren(...[...days].reverse().map(day => renderDay(day, meta.zone)));
    }

    submitting(form, async (data) => {
        tell(feedback);
        result = null;
        render();
        const person = data.get("person");
        try {
            const days = await app.report(person, data.get("from"), data.get("to"));
            result = { person, days };
            render();
        } catch (error) {
            tell(feedback, error.message, true);
        }
    });

    filter.addEventListener("change", render);
    id("export").addEventListener("click", () => {
        if (result) exportReport(result.person, filtered());
    });
}

function renderDay(day, zone) {
    const details = element("details", "", "report-day");
    const heading = element("summary");
    heading.append(element("strong", dateLabel(day.day)), element("span", day.schedule, "day-schedule"),
        badge(day.status), element("span", formatMinutes(day.worked)));
    const content = element("div", "", "day-summary");
    content.append(element("p", formatMinutes(day.expected) + " previstas · " + formatMinutes(day.deviation, true) + " de desviación"));
    if (day.incidents.length) content.append(element("p", day.incidents.map(value => labels[value]).join(" · "), "incidents"));
    if (!day.punches.length) content.append(element("p", "Sin fichajes.", "empty"));
    else {
        const list = element("ol", "", "timeline");
        list.append(...day.punches.map(punch => eventRow(punch, zone)));
        content.append(list);
    }
    details.append(heading, content);
    return details;
}

function exportReport(person, days) {
    const rows = [
        ["Persona", "Jornada", "Horario", "Estado", "Minutos previstos", "Minutos trabajados", "Desviación", "Incidencias"],
        ...days.map(day => [person, day.day, day.schedule, labels[day.status], day.expected,
            day.worked, day.deviation, day.incidents.map(value => labels[value]).join(", ")]),
    ];
    // Protege los valores escritos por el usuario cuando el CSV se abre en una hoja de cálculo.
    const cell = value => {
        let text = String(value);
        if (typeof value === "string" && /^[\s]*[=+@-]/.test(text)) text = "'" + text;
        return '"' + text.replaceAll('"', '""') + '"';
    };
    const blob = new Blob(["\uFEFF", rows.map(row => row.map(cell).join(";")).join("\r\n")], { type: "text/csv;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = "asistencia-" + person + ".csv";
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
}
