// Pruebas del conector con orders-service usando un orders-service falso en memoria.
import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import express from "express";
import { createApp } from "./index.ts";
import { supportText, type AppTicket } from "./flashdrop.ts";

// Valores de prueba generados en cada corrida: no hay credenciales fijas en el repo.
const password = "QA-" + randomUUID();
const API_KEY = randomUUID();

function ticket(id: number, overrides: Partial<AppTicket> = {}): AppTicket {
  return {
    id, code: "SOP-" + id, orderId: 40 + id, orderCode: "FD-" + (40 + id), orderStatus: "En camino",
    reporterUserId: 7, reporterRole: "CLIENTE", category: "DEMORA", status: "ABIERTO", priority: "MEDIA",
    immediateRisk: false, assignedTo: null, description: "El pedido lleva mucho rato sin llegar",
    resolutionSummary: null, createdAt: "2026-12-11T12:00:00Z", updatedAt: "2026-12-11T12:00:0" + (id % 10) + "Z",
    lastUserMessageAt: null, lastSupportMessageAt: null, resolvedAt: null, closedAt: null, version: 0,
    messages: [], ...overrides,
  };
}

/** orders-service falso: guarda lo que recibe y responde como el real. */
async function fakeOrders(t: test.TestContext) {
  const tickets = new Map<number, AppTicket>([[1, ticket(1)], [2, ticket(2)], [3, ticket(3)]]);
  const calls: { method: string; path: string; key?: string; actor?: string; body?: unknown }[] = [];
  let failWith: number | null = null;
  const app = express();
  app.use(express.json());
  app.use((req, res, next) => {
    calls.push({ method: req.method, path: req.originalUrl, key: req.get("X-Internal-Api-Key"), actor: req.get("X-Support-Actor"), body: req.body });
    if (req.get("X-Internal-Api-Key") !== API_KEY) return void res.status(403).json({ message: "forbidden" });
    if (failWith) return void res.status(failWith).json({ message: "falla simulada " + failWith });
    next();
  });
  // Como el real: cursor (updatedAt, id) y resúmenes SIN mensajes; la conversación solo viene en el detalle.
  app.get("/api/internal/support/tickets", (req, res) => {
    const since = String(req.query.since ?? "");
    const afterId = Number(req.query.afterId ?? 0);
    const limit = Number(req.query.limit ?? 100);
    const page = [...tickets.values()]
      .filter((item) => item.updatedAt > since || (item.updatedAt === since && item.id > afterId))
      .sort((a, b) => a.updatedAt.localeCompare(b.updatedAt) || a.id - b.id)
      .slice(0, limit);
    const last = page.at(-1);
    res.json({
      tickets: page.map((item) => ({ ...item, messages: [] })),
      nextSince: last?.updatedAt ?? (since || null), nextAfterId: last?.id ?? afterId,
    });
  });
  app.get("/api/internal/support/tickets/:id", (req, res) => {
    const item = tickets.get(Number(req.params.id));
    if (!item) return void res.status(404).json({ message: "No existe" });
    res.json(item);
  });
  app.post("/api/internal/support/tickets/:id/messages", (req, res) => {
    const item = tickets.get(Number(req.params.id))!;
    const next = {
      ...item, status: "ESPERANDO_USUARIO" as const, version: item.version + 1, assignedTo: item.assignedTo ?? req.get("X-Support-Actor")!,
      messages: [...item.messages, { id: item.messages.length + 1, authorType: "SOPORTE" as const, author: req.get("X-Support-Actor")!, body: req.body.body, createdAt: "2026-12-11T13:00:00Z" }],
    };
    tickets.set(item.id, next);
    res.status(201).json(next);
  });
  app.patch("/api/internal/support/tickets/:id", (req, res) => {
    const item = tickets.get(Number(req.params.id))!;
    if (req.body.version !== item.version) return void res.status(409).json({ status: 409, error: "CONFLICT", message: "Otro agente modificó el reporte. Recarga y reintenta." });
    const next = {
      ...item, version: item.version + 1,
      status: req.body.status ?? item.status, priority: req.body.priority ?? item.priority,
      assignedTo: req.body.assignedTo ?? item.assignedTo, resolutionSummary: req.body.resolutionSummary ?? item.resolutionSummary,
    };
    tickets.set(item.id, next);
    res.json(next);
  });
  const server = app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => new Promise<void>((done) => server.close(() => done())));
  const address = server.address() as { port: number };
  return {
    url: "http://127.0.0.1:" + address.port, tickets, calls,
    fail(status: number | null) { failWith = status; },
  };
}

async function portal(t: test.TestContext, flashdrop: { baseUrl: string; apiKey: string } | null) {
  const setupToken = randomUUID();
  const instance = createApp({ databasePath: ":memory:", setupToken, flashdrop: flashdrop && { ...flashdrop, pageSize: 2 } });
  const server = instance.app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(async () => {
    await new Promise<void>((done) => server.close(() => done()));
    instance.store.db.close();
  });
  const base = "http://127.0.0.1:" + (server.address() as { port: number }).port;
  type Login = { cookie: string; csrf: string };
  async function call(path: string, method = "GET", body?: unknown, login?: Login, key?: string) {
    const response = await fetch(base + path, {
      method,
      headers: {
        ...(method === "GET" ? {} : { "Content-Type": "application/json" }),
        ...(login ? { Cookie: login.cookie, "X-FlashDrop-CSRF": login.csrf } : {}),
        ...(key ? { "Idempotency-Key": key } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    return { status: response.status, data: await response.json(), cookie: response.headers.get("set-cookie")?.split(";")[0] };
  }
  const setup = await call("/api/setup", "POST", { setupToken, name: "QA Admin", email: "admin@qa.test", password });
  assert.equal(setup.status, 201);
  const admin = { cookie: setup.cookie!, csrf: setup.data.csrf };
  async function userWithRole(role: string) {
    const snapshot = await call("/api/snapshot", "GET", undefined, admin);
    const created = await call("/api/commands", "POST", {
      action: "user_create", revision: snapshot.data.revision,
      payload: { reason: "Alta de cuenta para QA del conector", name: "QA " + role, email: role + "@qa.test", password, role },
    }, admin, randomUUID());
    assert.equal(created.status, 200, JSON.stringify(created.data));
    const login = await call("/api/login", "POST", { email: role + "@qa.test", password });
    return { cookie: login.cookie!, csrf: login.data.csrf };
  }
  return { ...instance, call, admin, userWithRole };
}

test("Sin configuración, la sección de reportes de la app queda desactivada sin romper el portal", async (t) => {
  const p = await portal(t, null);
  const list = await p.call("/api/app-tickets", "GET", undefined, p.admin);
  assert.equal(list.status, 200);
  assert.deepEqual({ enabled: list.data.enabled, tickets: list.data.tickets }, { enabled: false, tickets: [] });
  const sync = await p.call("/api/app-tickets/sync", "POST", {}, p.admin);
  assert.equal(sync.status, 503);
});

test("La sincronización recorre páginas con cursor y envía la clave interna", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { baseUrl: orders.url, apiKey: API_KEY });
  const sync = await p.call("/api/app-tickets/sync", "POST", {}, p.admin);
  assert.equal(sync.status, 200, JSON.stringify(sync.data));
  assert.equal(sync.data.received, 3);
  const list = await p.call("/api/app-tickets", "GET", undefined, p.admin);
  assert.equal(list.data.enabled, true);
  assert.deepEqual(list.data.tickets.map((item: AppTicket) => item.id).sort(), [1, 2, 3]);
  assert.equal(list.data.lastError, null);
  // Página de 2: la segunda llamada sigue desde el último id recibido.
  const syncCalls = orders.calls.filter((call) => call.path.startsWith("/api/internal/support/tickets?"));
  assert.equal(syncCalls.length, 2);
  assert.match(syncCalls[1].path, /afterId=2/);
  assert.ok(orders.calls.every((call) => call.key === API_KEY));
  // Una segunda sincronización parte del cursor guardado y no repite lo ya recibido.
  orders.tickets.set(4, ticket(4));
  const again = await p.call("/api/app-tickets/sync", "POST", {}, p.admin);
  assert.equal(again.data.received, 1);
});

test("Responder y tomar un reporte usan el correo del agente y actualizan la copia local", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { baseUrl: orders.url, apiKey: API_KEY });
  const agent = await p.userWithRole("atencion");
  await p.call("/api/app-tickets/sync", "POST", {}, agent);

  const taken = await p.call("/api/app-tickets/1/changes", "POST", { version: 0, status: "EN_ATENCION", assignToMe: true }, agent);
  assert.equal(taken.status, 200, JSON.stringify(taken.data));
  assert.equal(taken.data.assignedTo, "atencion@qa.test");
  const patch = orders.calls.find((call) => call.method === "PATCH")!;
  assert.equal(patch.actor, "atencion@qa.test");
  assert.deepEqual(patch.body, { version: 0, status: "EN_ATENCION", assignedTo: "atencion@qa.test" });

  const reply = await p.call("/api/app-tickets/1/messages", "POST", { body: "  Hola, estamos revisando tu pedido.  " }, agent);
  assert.equal(reply.status, 201, JSON.stringify(reply.data));
  assert.equal(reply.data.status, "ESPERANDO_USUARIO");
  assert.equal(reply.data.messages.at(-1).body, "Hola, estamos revisando tu pedido.");

  const list = await p.call("/api/app-tickets", "GET", undefined, agent);
  const cached = list.data.tickets.find((item: AppTicket) => item.id === 1);
  assert.equal(cached.version, 2);
  assert.equal(cached.messages.length, 1);

  const audit = (await p.call("/api/snapshot", "GET", undefined, p.admin)).data.audit.map((item: { action: string }) => item.action);
  assert.ok(audit.includes("app_ticket_reply") && audit.includes("app_ticket_update"));
});

test("Sincronizar no borra la conversación y trae la respuesta del usuario", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { baseUrl: orders.url, apiKey: API_KEY });
  await p.call("/api/app-tickets/sync", "POST", {}, p.admin);
  const reply = await p.call("/api/app-tickets/1/messages", "POST", { body: "Hola, ¿ves esta respuesta?" }, p.admin);
  assert.equal(reply.status, 201, JSON.stringify(reply.data));

  // El usuario contesta desde la app: el ticket cambia en orders y entra en la siguiente página de sync.
  const current = orders.tickets.get(1)!;
  orders.tickets.set(1, {
    ...current, status: "EN_ATENCION", version: current.version + 1, updatedAt: "2026-12-11T14:00:00Z",
    messages: [...current.messages, { id: 2, authorType: "USUARIO", author: null, body: "Sí, la veo", createdAt: "2026-12-11T14:00:00Z" }],
  } as AppTicket);
  const sync = await p.call("/api/app-tickets/sync", "POST", {}, p.admin);
  assert.equal(sync.status, 200, JSON.stringify(sync.data));
  assert.equal(sync.data.received, 1);

  const cached = (await p.call("/api/app-tickets", "GET", undefined, p.admin)).data.tickets.find((item: AppTicket) => item.id === 1);
  assert.equal(cached.status, "EN_ATENCION");
  assert.deepEqual(cached.messages.map((m: { body: string }) => m.body), ["Hola, ¿ves esta respuesta?", "Sí, la veo"]);
});

test("Un conflicto de versión devuelve 409 y deja la copia local al día", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { baseUrl: orders.url, apiKey: API_KEY });
  await p.call("/api/app-tickets/sync", "POST", {}, p.admin);
  orders.tickets.set(2, { ...orders.tickets.get(2)!, version: 5, priority: "ALTA" });
  const stale = await p.call("/api/app-tickets/2/changes", "POST", { version: 0, priority: "BAJA" }, p.admin);
  assert.equal(stale.status, 409);
  assert.match(stale.data.error, /Otro agente/);
  const list = await p.call("/api/app-tickets", "GET", undefined, p.admin);
  const cached = list.data.tickets.find((item: AppTicket) => item.id === 2);
  assert.equal(cached.version, 5);
  assert.equal(cached.priority, "ALTA");
});

test("Se validan permisos, datos y fallas de FlashDrop sin exponer detalles internos", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { baseUrl: orders.url, apiKey: API_KEY });
  const finance = await p.userWithRole("finanzas");
  assert.equal((await p.call("/api/app-tickets", "GET", undefined, finance)).status, 403);
  assert.equal((await p.call("/api/app-tickets/1/messages", "POST", { body: "hola hola" }, finance)).status, 403);

  const before = orders.calls.length;
  assert.equal((await p.call("/api/app-tickets/1/messages", "POST", { body: "<script>x</script>" }, p.admin)).status, 400);
  assert.equal((await p.call("/api/app-tickets/abc/messages", "POST", { body: "hola hola" }, p.admin)).status, 404);
  assert.equal((await p.call("/api/app-tickets/1/changes", "POST", { version: 0, status: "BORRADO" }, p.admin)).status, 400);
  assert.equal((await p.call("/api/app-tickets/1/changes", "POST", { version: 0, assignedTo: "otro@qa.test" }, p.admin)).status, 400);
  assert.equal((await p.call("/api/app-tickets/1/changes", "POST", { status: "RESUELTO" }, p.admin)).status, 400);
  assert.equal(orders.calls.length, before, "ninguna de esas solicitudes debe llegar a FlashDrop");

  orders.fail(500);
  const down = await p.call("/api/app-tickets/sync", "POST", {}, p.admin);
  assert.equal(down.status, 502);
  assert.doesNotMatch(JSON.stringify(down.data), /falla simulada|127\.0\.0\.1/);
  const status = await p.call("/api/app-tickets", "GET", undefined, p.admin);
  assert.ok(status.data.lastError);

  orders.fail(null);
  const wrongKey = await portal(t, { baseUrl: orders.url, apiKey: randomUUID() });
  const unauthorized = await wrongKey.call("/api/app-tickets/sync", "POST", {}, wrongKey.admin);
  assert.equal(unauthorized.status, 502);
  assert.match(unauthorized.data.error, /clave interna/);

  const unreachable = await portal(t, { baseUrl: "http://127.0.0.1:9", apiKey: API_KEY });
  const offline = await unreachable.call("/api/app-tickets/sync", "POST", {}, unreachable.admin);
  assert.equal(offline.status, 502);
  assert.match(offline.data.error, /no responde/);
});

test("El texto acepta mayúsculas, tildes y saltos de línea, y rechaza marcas y caracteres de control", () => {
  assert.equal(supportText("  Pedido RESUELTO: el Local confirmó.\nGracias  ", "Respuesta", 2), "Pedido RESUELTO: el Local confirmó.\nGracias");
  assert.equal(supportText("ABCDEFGHIJKLMNOPQRSTUVWXYZ @[]^_ ÁÉÍÓÚÑ", "Respuesta", 2), "ABCDEFGHIJKLMNOPQRSTUVWXYZ @[]^_ ÁÉÍÓÚÑ");
  assert.equal(supportText("con\ttabulación", "Respuesta", 2), "con\ttabulación");
  for (const code of [0x00, 0x01, 0x08, 0x0b, 0x0c, 0x0e, 0x1f, 0x7f]) {
    assert.throws(() => supportText("hola" + String.fromCharCode(code) + "chao", "Respuesta", 2), /caracteres de control/, "código " + code);
  }
  assert.throws(() => supportText("<b>hola</b>", "Respuesta", 2), /< >/);
});
