const collections = new Set(["/people", "/schedules", "/assignments", "/exceptions", "/report"]);

export class HttpPresence {
    constructor(url) {
        this.base = url.replace(/\/$/, "") + "/api";
    }

    async get(path, parameters = {}) {
        const query = new URLSearchParams(parameters).toString();
        return this.request(path + (query ? "?" + query : ""));
    }

    async post(path, body) {
        return this.request(path, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(body),
        });
    }

    async request(path, options = {}) {
        let response, body;
        try {
            response = await fetch(this.base + path, { ...options, signal: AbortSignal.timeout(6000) });
            body = await response.text();
        } catch {
            throw new Error("No se pudo conectar con el servidor de presencia.");
        }

        let data;
        try {
            data = JSON.parse(body);
        } catch {
            if (response.ok) throw new Error("El servidor de presencia devolvió JSON inválido.");
        }
        if (!response.ok) {
            const message = typeof data?.message === "string" && data.message.trim();
            throw new Error(message || `No se pudo completar la operación (HTTP ${response.status}).`);
        }
        const expectsList = (options.method ?? "GET") === "GET" && collections.has(path.split("?")[0]);
        if (data === null || typeof data !== "object" || Array.isArray(data) !== expectsList) {
            throw new Error("El servidor de presencia devolvió datos inesperados.");
        }
        return data;
    }
}
