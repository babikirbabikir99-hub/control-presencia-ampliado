/**
 * @typedef {object} PresenceGateway Puerto que sustituye al adaptador HTTP en pruebas.
 * @property {(path: string, parameters?: object) => Promise<object>} get
 * @property {(path: string, body: object) => Promise<object>} post
 */

export class Presence {
    /** @param {PresenceGateway} gateway */
    constructor(gateway) {
        this.gateway = gateway;
    }

    meta() { return this.gateway.get("/meta"); }
    people() { return this.gateway.get("/people"); }
    schedules() { return this.gateway.get("/schedules"); }
    current(person) { return this.gateway.get("/presence", { person }); }
    report(person, from, to) { return this.gateway.get("/report", { person, from, to }); }
    assignments(person) { return this.gateway.get("/assignments", { person }); }
    exceptions(person) { return this.gateway.get("/exceptions", { person }); }
    createPerson(person) { return this.gateway.post("/people", person); }
    createSchedule(schedule) { return this.gateway.post("/schedules", schedule); }
    assign(assignment) { return this.gateway.post("/assignments", assignment); }
    addException(exception) { return this.gateway.post("/exceptions", exception); }
    punch(punch) { return this.gateway.post("/punches", punch); }
}
