export const id = (name) => document.getElementById(name);

export function element(tag, value = "", className = "") {
    const node = document.createElement(tag);
    node.textContent = value;
    node.className = className;
    return node;
}

export const labels = {
    LIBRE: "Día libre",
    SIN_HORARIO: "Sin horario",
    PENDIENTE: "Pendiente",
    PRESENTE: "Presente",
    COMPLETADO: "Completada",
    INCIDENCIA: "Con incidencias",
    AUSENTE: "Ausente",
    RETRASO: "Retraso",
    SALIDA_TEMPRANA: "Salida temprana",
    TRAMO_SIN_FICHAJE: "Tramo sin fichaje",
    AUSENCIA: "Ausencia",
    SALIDA_PENDIENTE: "Salida pendiente",
    ENTRADA: "Entrada",
    SALIDA: "Salida",
    CORRIDO: "Corrido",
    PARTIDO: "Partido",
    TURNO: "Turno",
    GUARDIA: "Guardia",
};

export function badge(value) {
    return element("span", labels[value] ?? value, "badge " + tone(value));
}

export function tone(value) {
    if (["PRESENTE", "COMPLETADO"].includes(value)) return "good";
    if (["AUSENTE", "SALIDA_PENDIENTE", "INCIDENCIA"].includes(value)) return "warn";
    return "";
}

export function formatMinutes(value, signed = false) {
    const minutes = Math.abs(value);
    const sign = value < 0 ? "−" : value > 0 && signed ? "+" : "";
    return sign + Math.floor(minutes / 60) + " h " + String(minutes % 60).padStart(2, "0") + " min";
}

export function dateLabel(iso) {
    return new Intl.DateTimeFormat("es", {
        dateStyle: "medium", timeZone: "UTC",
    }).format(new Date(iso + "T12:00:00Z"));
}

export function addDays(iso, days) {
    const date = new Date(iso + "T12:00:00Z");
    date.setUTCDate(date.getUTCDate() + days);
    return date.toISOString().slice(0, 10);
}

export function fillSelect(select, options, placeholder, initial = "") {
    const previous = select.value;
    select.replaceChildren(new Option(placeholder, ""), ...options.map(([value, name]) => new Option(name, value)));
    if (options.some(([value]) => String(value) === previous)) select.value = previous;
    else if (options.some(([value]) => String(value) === initial)) select.value = initial;
}

export function tell(node, message = "", negative = false) {
    node.textContent = message;
    node.classList.toggle("negative", negative);
    node.hidden = !message;
}

export function submitting(form, action) {
    form.addEventListener("submit", async event => {
        event.preventDefault();
        const buttons = [...form.querySelectorAll("button[type=submit]")];
        if (buttons.some(button => button.disabled)) return;
        buttons.forEach(button => button.disabled = true);
        try {
            await action(new FormData(form), event.submitter?.value);
        } finally {
            buttons.forEach(button => button.disabled = false);
        }
    });
}

export function eventRow(punch, zone, showDay = false) {
    const row = element("li");
    const entry = punch.kind === "ENTRADA";
    const icon = element("span", entry ? "↳" : "↗", entry ? "event-marker" : "event-marker out");
    icon.setAttribute("aria-hidden", "true");
    const detail = element("div", "", "event-detail");
    detail.append(element("strong", labels[punch.kind]), element("small",
        (punch.origin === "SIMULACION" ? "Simulación" : "Fichaje web") + (showDay ? " · " + dateLabel(punch.workDay) : "")));
    const time = new Intl.DateTimeFormat("es", { timeZone: zone, hour: "2-digit", minute: "2-digit" })
        .format(new Date(punch.time));
    row.append(icon, detail, element("span", time, "event-time"));
    return row;
}
