import assert from "node:assert/strict";
import { once } from "node:events";
import { createServer } from "node:http";
import { json } from "node:stream/consumers";
import { test } from "node:test";
import { HttpPresence } from "../../main/resources/web/adapter/http-presence.js";

async function client(t, handler) {
    const server = createServer(handler).listen(0, "127.0.0.1");
    await once(server, "listening");
    t.after(() => server.close());
    return new HttpPresence(`http://127.0.0.1:${server.address().port}/`);
}

test("consulta el informe codificando sus parámetros", async t => {
    let path;
    const api = await client(t, (request, response) => {
        path = request.url;
        response.end('[{"worked":442}]');
    });
    const result = await api.get("/report", { person: "OFI-01", from: "2026-03-02", to: "2026-03-02" });
    assert.equal(path, "/api/report?person=OFI-01&from=2026-03-02&to=2026-03-02");
    assert.deepEqual(result, [{ worked: 442 }]);
});

test("envía un fichaje JSON y lee el objeto creado con HTTP 201", async t => {
    let sent;
    const api = await client(t, async (request, response) => {
        sent = [request.method, request.url, request.headers["content-type"], await json(request)];
        response.writeHead(201).end('{"id":7}');
    });
    const punch = { person: "OFI-01", kind: "ENTRADA" };
    assert.deepEqual(await api.post("/punches", punch), { id: 7 });
    assert.deepEqual(sent, ["POST", "/api/punches", "application/json", punch]);
});

for (const [status, body, message] of [
    [409, '{"code":"FICHAJE_DUPLICADO","message":"Ya hay una entrada abierta."}', /Ya hay una entrada abierta/],
    [503, "<html>Unavailable</html>", /HTTP 503/],
    [200, "{", /JSON inválido/],
    [200, "null", /datos inesperados/],
    [200, "{}", /datos inesperados/],
]) {
    test(`gestiona HTTP ${status} con ${body}`, async t => {
        const api = await client(t, (_, response) => response.writeHead(status).end(body));
        await assert.rejects(api.get("/people"), message);
    });
}

test("informa de una conexión interrumpida", async t => {
    const api = await client(t, request => request.destroy());
    await assert.rejects(api.get("/meta"), /No se pudo conectar/);
});
