import { HttpPresence } from "./adapter/http-presence.js";
import { Presence } from "./application/presence.js";
import { clockModule } from "./ui/registro.js";
import { reportModule } from "./ui/consulta.js";
import { planningModule } from "./ui/horarios.js";
import { id, element, tell, fillSelect, dateLabel } from "./ui/shared.js";

const pages = {
    registro: ["Control de presencia", "Registra la entrada o salida y consulta el estado de la jornada."],
    consulta: ["Consulta de presencia", "Revisa las jornadas y sus incidencias por persona y periodo."],
    horarios: ["Planificación de horarios", "Define jornadas, asigna periodos y gestiona excepciones."],
};

async function initialize() {
    const config = await fetch("/config");
    if (!config.ok) throw new Error("No se pudo leer la configuración del frontend.");
    const app = new Presence(new HttpPresence((await config.text()).trim()));
    const meta = await app.meta();

    id("today").textContent = dateLabel(meta.today);
    id("zone").textContent = meta.zone;
    id("environment").textContent = meta.demo ? "Datos y fichajes de demostración disponibles" : "";
    id("connection").replaceChildren(element("i"), document.createTextNode(" API conectada"));

    async function reloadPeople() {
        const people = await app.people();
        const labels = people.map(person => [person.code, person.name + " · " + person.code]);
        for (const name of ["clock", "report", "assign", "exception"]) {
            fillSelect(id(name + "-person"), labels, "Elige una persona", meta.demo ? "OFI-01" : "");
        }
    }

    const refreshClock = clockModule(app, meta);
    reportModule(app, meta);
    const refreshPlanning = planningModule(app, meta, reloadPeople);
    await reloadPeople();

    async function route() {
        const candidate = location.hash.slice(1);
        const page = Object.hasOwn(pages, candidate) ? candidate : "registro";
        for (const key of Object.keys(pages)) id(key).hidden = key !== page;
        for (const link of document.querySelectorAll("nav a")) {
            if (link.hash === "#" + page) link.setAttribute("aria-current", "page");
            else link.removeAttribute("aria-current");
        }
        id("page-title").textContent = pages[page][0];
        id("page-description").textContent = pages[page][1];
        tell(id("startup-error"));
        try {
            if (page === "registro") await refreshClock();
            if (page === "horarios") await refreshPlanning();
        } catch (error) {
            tell(id("startup-error"), error.message, true);
        }
    }
    addEventListener("hashchange", route);
    await route();
}

initialize().catch(error => {
    id("connection").classList.add("offline");
    id("connection").replaceChildren(element("i"), document.createTextNode(" Sin conexión"));
    tell(id("startup-error"), error.message, true);
});
