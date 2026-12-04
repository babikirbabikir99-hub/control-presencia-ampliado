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
        let response;
        try {
            response = await fetch(this.base + path, { ...options, signal: AbortSignal.timeout(6000) });
        } catch {
            throw new Error("No se pudo conectar con el servidor de presencia.");
        }
        const data = await response.json();
        if (!response.ok) throw new Error(data.message ?? "No se pudo completar la operación.");
        return data;
    }
}
