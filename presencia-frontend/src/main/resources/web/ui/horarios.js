import { id, element, labels, badge, dateLabel, addDays, fillSelect, tell, submitting } from "./shared.js";

const days = [["MONDAY", "Lu"], ["TUESDAY", "Ma"], ["WEDNESDAY", "Mi"], ["THURSDAY", "Ju"],
    ["FRIDAY", "Vi"], ["SATURDAY", "Sá"], ["SUNDAY", "Do"]];
const timeLabel = value => value.slice(0, 5);

export function planningModule(app, meta, reloadPeople) {
    const scheduleSelect = id("assign-schedule");
    const exceptionSelect = id("exception-schedule");
    const scheduleForm = id("schedule-form");
    let schedules = [];
    let plansRequest = 0;
    id("assign-start").value = meta.today;
    id("assign-end").value = addDays(meta.today, 30);
    id("exception-day").value = meta.today;

    for (const [index, [value, label]] of days.entries()) {
        const node = element("label");
        const check = document.createElement("input");
        check.type = "checkbox";
        check.name = "days";
        check.value = value;
        check.defaultChecked = index < 5;
        node.append(check, element("span", label));
        id("week").append(node);
    }

    function showSpans() {
        const split = id("schedule-kind").value === "PARTIDO";
        id("second-span").hidden = !split;
        id("span-start-two").required = split;
        id("span-end-two").required = split;
    }
    id("schedule-kind").addEventListener("change", showSpans);

    async function refreshSchedules() {
        schedules = await app.schedules();
        const options = schedules.map(value => [value.id, value.name]);
        fillSelect(scheduleSelect, options, "Elige un horario");
        fillSelect(exceptionSelect, options, "Día libre");
        id("schedule-list").replaceChildren(...schedules.map(scheduleTile));
        if (!schedules.length) id("schedule-list").append(element("p", "Todavía no hay horarios.", "empty"));
    }

    async function refreshRecords() {
        const ticket = ++plansRequest;
        const assignedPerson = id("assign-person").value;
        const exemptPerson = id("exception-person").value;
        const [assignments, exceptions] = await Promise.all([
            assignedPerson ? app.assignments(assignedPerson) : [],
            exemptPerson ? app.exceptions(exemptPerson) : [],
        ]);
        if (ticket !== plansRequest) return;
        const name = key => schedules.find(value => value.id === key)?.name ?? "Horario";
        id("assignments").replaceChildren(...assignments.map(entry =>
            element("p", name(entry.scheduleId) + " · " + dateLabel(entry.from) + " a " + dateLabel(entry.to))));
        id("exceptions").replaceChildren(...exceptions.map(entry =>
            element("p", dateLabel(entry.day) + " · " + (entry.scheduleId ? name(entry.scheduleId) : "Día libre") + " · " + entry.reason)));
    }

    function bind(form, action) {
        const feedback = form.querySelector(".notice");
        submitting(form, async data => {
            tell(feedback);
            try {
                const message = await action(data);
                tell(feedback, message);
            } catch (error) {
                tell(feedback, error.message, true);
            }
        });
    }

    bind(scheduleForm, async data => {
        const kind = data.get("kind");
        const spans = [{ start: data.get("start"), end: data.get("end") }];
        if (kind === "PARTIDO") spans.push({ start: data.get("startTwo"), end: data.get("endTwo") });
        const saved = await app.createSchedule({
            name: data.get("name"), kind, days: data.getAll("days"), spans, grace: Number(data.get("grace")),
        });
        scheduleForm.reset();
        showSpans();
        await refreshSchedules();
        scheduleSelect.value = saved.id;
        return "Horario creado.";
    });

    bind(id("assignment-form"), async data => {
        await app.assign({ person: data.get("person"), scheduleId: Number(data.get("scheduleId")),
            from: data.get("from"), to: data.get("to") });
        await refreshRecords();
        return "Asignación guardada.";
    });

    bind(id("exception-form"), async data => {
        const schedule = data.get("scheduleId");
        await app.addException({ person: data.get("person"), day: data.get("day"),
            scheduleId: schedule ? Number(schedule) : null, reason: data.get("reason") });
        id("exception-reason").value = "";
        await refreshRecords();
        return "Excepción guardada.";
    });

    bind(id("person-form"), async data => {
        const person = await app.createPerson({ code: data.get("code"), name: data.get("name"), team: data.get("team") });
        id("person-form").reset();
        await reloadPeople();
        id("assign-person").value = person.code;
        id("exception-person").value = person.code;
        await refreshRecords();
        return "Persona registrada.";
    });

    for (const [section, form] of [["assign", "assignment"], ["exception", "exception"]]) {
        id(section + "-person").addEventListener("change", async () => {
            const feedback = id(form + "-form").querySelector(".notice");
            tell(feedback);
            try {
                await refreshRecords();
            } catch (error) {
                tell(feedback, error.message, true);
            }
        });
    }

    return async () => {
        await refreshSchedules();
        await refreshRecords();
    };
}

function scheduleTile(schedule) {
    const tile = element("div", "", "schedule-tile");
    const hours = schedule.spans.map(span =>
        timeLabel(span.start) + "–" + timeLabel(span.end) + (span.end < span.start ? " (+1 día)" : "")).join(" · ");
    tile.append(badge(schedule.kind), element("strong", schedule.name),
        element("span", hours, "hours"), element("small",
            days.filter(([day]) => schedule.days.includes(day)).map(([, label]) => label).join(" · ")
            + " · Tolerancia " + schedule.grace + " min"));
    return tile;
}
