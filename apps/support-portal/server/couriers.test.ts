// Pruebas de la sección Repartidores con un delivery-service y un orders-service falsos en memoria.
import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import express from "express";
import { createApp } from "./index.ts";
import { toCourier } from "./couriers.ts";
import { courierActionLabel, failedLabel, orderRisk } from "../src/v1/courierStory.ts";

// Valores de prueba generados en cada corrida: no hay credenciales fijas en el repo.
const password = "QA-" + randomUUID();
const API_KEY = randomUUID();
const REASON = "Tres reclamos por pedidos no entregados";
const BASE = "/api/internal/support/delivery-persons";

async function listen(t: test.TestContext, app: express.Express) {
  const server = app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => new Promise<void>((done) => server.close(() => done())));
  return "http://127.0.0.1:" + (server.address() as { port: number }).port;
}

/** delivery-service falso: mismo formato, errores e idempotencia que el real. */
async function fakeDelivery(t: test.TestContext) {
  const people = new Map<number, Record<string, any>>([
    [3, { id: 3, userId: "21", nombre: "Marco P.", estado: "ACTIVO", entregas30d: 40, cancelaciones7d: 2, orderId: null, activeBlock: null, telefono: "+56911111111",
      recentFailedDeliveries: [{ orderId: 41, fecha: "2026-12-11T15:40:00Z", motivo: "Cancelado" }, { orderId: 42, fecha: "2026-12-10T15:40:00Z", motivo: "Rechazado" }] }],
    [4, { id: 4, userId: "22", nombre: "", estado: "ACTIVO", entregas30d: 0, cancelaciones7d: 0, orderId: 77, activeBlock: null, recentFailedDeliveries: [] }],
  ]);
  const calls: { method: string; path: string; actor?: string; key?: string; requestId?: string; traceId?: string; body: any }[] = [];
  const events = new Set<string>();
  let failAfterApplying = false;
  let failWith: number | null = null;
  const app = express();
  app.use(express.json());
  app.use((req, res, next) => {
    calls.push({ method: req.method, path: req.originalUrl, actor: req.get("X-Support-Actor"), key: req.get("Idempotency-Key"), requestId: req.get("X-Request-Id"), traceId: req.get("X-Trace-Id"), body: req.body });
    if (req.get("X-Internal-Api-Key") !== API_KEY) return void res.status(403).json({ message: "forbidden" });
    if (failWith) return void res.status(failWith).json({ message: "auth-service timeout at 10.0.0.5" });
    next();
  });
  const ok = (res: express.Response, data: unknown) => res.json({ success: true, message: null, data });
  app.get(BASE, (req, res) => {
    const q = String(req.query.q ?? "").toLowerCase(), page = Number(req.query.page), size = Number(req.query.size);
    const found = [...people.values()].filter((item) => !q || String(item.id) === q || item.nombre.toLowerCase().includes(q));
    ok(res, { items: found.slice(page * size, (page + 1) * size), page, size, totalElements: found.length, totalPages: Math.ceil(found.length / size) });
  });
  app.get(BASE + "/:id", (req, res) => {
    const item = people.get(Number(req.params.id));
    if (!item) return void res.status(404).json({ status: 404, message: "Delivery person not found" });
    ok(res, item);
  });
  for (const kind of ["block", "unblock"]) app.post(BASE + "/:id/" + kind, (req, res) => {
    const item = people.get(Number(req.params.id));
    if (!item) return void res.status(404).json({ status: 404, message: "Delivery person not found" });
    const event = kind + req.params.id + req.get("Idempotency-Key"), target = kind === "block" ? "BLOQUEADO" : "ACTIVO";
    if (!events.has(event)) {
      if (item.estado === target) return void res.status(409).json({ status: 409, message: "Delivery person is already blocked", currentState: item });
      if (kind === "block" && item.orderId && !req.body.force) return void res.status(409).json({ status: 409, message: "Active route", orderId: item.orderId });
      events.add(event);
      item.estado = target;
      item.activeBlock = kind === "block" ? { reason: req.body.reason, blockedAt: "2026-12-21T15:00:00Z", actor: req.get("X-Support-Actor") } : null;
    }
    if (failAfterApplying) {
      failAfterApplying = false;
      return void res.status(503).json({ message: "se aplicó pero la respuesta se perdió" });
    }
    ok(res, item);
  });
  return { url: await listen(t, app), people, calls, events, fail(status: number | null) { failWith = status; }, loseNextAnswer() { failAfterApplying = true; } };
}

async function portal(t: test.TestContext, options: { delivery?: string; orders?: string }) {
  const setupToken = randomUUID();
  const config = (baseUrl?: string) => (baseUrl ? { baseUrl, apiKey: API_KEY } : null);
  const instance = createApp({ databasePath: ":memory:", setupToken, flashdrop: config(options.orders), delivery: config(options.delivery), totpRoles: [] });
  const base = await listen(t, instance.app);
  t.after(() => instance.store.db.close());
  type Login = { cookie: string; csrf: string };
  async function call(path: string, login?: Login, method = "GET", body?: unknown, key?: string) {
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
  const setup = await call("/api/setup", undefined, "POST", { setupToken, name: "QA Admin", email: "admin@qa.test", password });
  const admin = { cookie: setup.cookie!, csrf: setup.data.csrf };
  async function userWithRole(role: string) {
    const { revision } = (await call("/api/snapshot", admin)).data;
    const created = await call("/api/commands", admin, "POST", { action: "user_create", revision, payload: { reason: "Alta de cuenta para QA", name: "QA " + role, email: role + "@qa.test", password, role } }, randomUUID());
    assert.equal(created.status, 200, JSON.stringify(created.data));
    const login = await call("/api/login", undefined, "POST", { email: role + "@qa.test", password });
    return { cookie: login.cookie!, csrf: login.data.csrf };
  }
  const audits = () => instance.store.auditRows().filter((item) => item.entity.startsWith("Repartidor "));
  return { ...instance, call, admin, userWithRole, audits };
}

test("Sin la URL de delivery la sección queda desactivada y el portal sigue funcionando", async (t) => {
  const p = await portal(t, {});
  const list = await p.call("/api/couriers", p.admin);
  assert.deepEqual([list.status, list.data.enabled, list.data.items], [200, false, []]);
  assert.equal((await p.call("/api/couriers/3", p.admin)).status, 503);
  assert.equal((await p.call("/api/couriers/3/block", p.admin, "POST", { reason: REASON }, randomUUID())).status, 503);
});

test("Buscar y abrir la ficha entrega solo los campos conocidos y manda el código de referencia", async (t) => {
  const delivery = await fakeDelivery(t);
  const p = await portal(t, { delivery: delivery.url });
  const atencion = await p.userWithRole("atencion");
  const all = await p.call("/api/couriers", atencion);
  assert.deepEqual([all.status, all.data.total, all.data.totalPages], [200, 2, 1]);
  assert.deepEqual(all.data.items[0], { id: 3, userId: "21", name: "Marco P.", blocked: false, delivered30d: 40, cancelled7d: 2, orderId: null });
  assert.equal(all.data.items[1].name, null);
  const found = await p.call("/api/couriers?q=" + encodeURIComponent(" marco ") + "&page=0", atencion);
  assert.deepEqual(found.data.items.map((item: { id: number }) => item.id), [3]);
  assert.match(delivery.calls.at(-1)!.path, /\?page=0&size=20&q=marco$/);

  const detail = await p.call("/api/couriers/3", atencion);
  assert.deepEqual(detail.data.courier.failed, [
    { orderId: 41, at: "2026-12-11T15:40:00Z", status: "Cancelado" }, { orderId: 42, at: "2026-12-10T15:40:00Z", status: "Rechazado" },
  ]);
  assert.deepEqual(detail.data.history, []);
  assert.ok(!JSON.stringify(detail.data).includes("+569"), "no se reenvían datos personales de más");
  const last = delivery.calls.at(-1)!;
  assert.match(last.requestId!, /^[0-9A-F]{10}$/);
  assert.equal(last.traceId, last.requestId);
  const missing = await p.call("/api/couriers/999", atencion);
  assert.deepEqual([missing.status, missing.data.error], [404, "No existe un repartidor con ese id."]);
});

test("Una búsqueda inválida se rechaza sin llamar a delivery", async (t) => {
  const delivery = await fakeDelivery(t);
  const p = await portal(t, { delivery: delivery.url });
  for (const query of ["q=a", "q=" + "a".repeat(61), "q=ab%00c", "q=ab&q=cd", "page=-1", "page=1.5", "page=x"])
    assert.equal((await p.call("/api/couriers?" + query, p.admin)).status, 400, query);
  for (const id of ["0", "abc", "1e3", "-1"]) assert.equal((await p.call("/api/couriers/" + id, p.admin)).status, 404, id);
  assert.equal(delivery.calls.length, 0);
});

test("Supervisión bloquea y desbloquea con motivo, y queda en la ficha y en la auditoría", async (t) => {
  const delivery = await fakeDelivery(t);
  const p = await portal(t, { delivery: delivery.url });
  const supervision = await p.userWithRole("supervision");
  const key = randomUUID();
  const blocked = await p.call("/api/couriers/3/block", supervision, "POST", { reason: "  " + REASON + " " }, key);
  assert.equal(blocked.status, 200, JSON.stringify(blocked.data));
  assert.equal(blocked.data.courier.blocked, true);
  assert.deepEqual(blocked.data.courier.block, { reason: REASON, at: "2026-12-21T15:00:00Z", actor: "supervision@qa.test" });
  const sent = delivery.calls.at(-1)!;
  assert.deepEqual([sent.actor, sent.key, sent.body], ["supervision@qa.test", key, { reason: REASON, force: false }]);

  const unblocked = await p.call("/api/couriers/3/unblock", supervision, "POST", { reason: "Se aclararon los tres reclamos" }, randomUUID());
  assert.equal(unblocked.data.courier.blocked, false);
  assert.deepEqual(unblocked.data.history.map((item: any) => [item.action, item.actor, item.reason]), [
    ["repartidor_desbloqueado", "QA supervision", "Se aclararon los tres reclamos"], ["repartidor_bloqueado", "QA supervision", REASON],
  ]);
  assert.deepEqual((await p.call("/api/couriers/4", supervision)).data.history, [], "cada ficha muestra solo su historial");
});

test("Repetir la misma operación no la ejecuta ni la audita dos veces", async (t) => {
  const delivery = await fakeDelivery(t);
  const p = await portal(t, { delivery: delivery.url });
  const key = randomUUID();
  const send = (body: unknown) => p.call("/api/couriers/3/block", p.admin, "POST", body, key);
  const double = await Promise.all([send({ reason: REASON }), send({ reason: REASON })]);
  assert.deepEqual(double.map((item) => item.status), [200, 200]);
  assert.equal((await send({ reason: REASON })).status, 200);
  assert.deepEqual([delivery.events.size, p.audits().length], [1, 1]);
  const other = await send({ reason: "Otro motivo con la misma clave" });
  assert.equal(other.status, 409);
  assert.equal(p.audits().length, 1);
});

test("Atención, Operaciones, Finanzas y Análisis no pueden bloquear aunque llamen directo al servidor", async (t) => {
  const delivery = await fakeDelivery(t);
  const p = await portal(t, { delivery: delivery.url });
  for (const role of ["atencion", "operaciones", "finanzas", "analisis"]) {
    const user = await p.userWithRole(role);
    for (const kind of ["block", "unblock"])
      assert.equal((await p.call("/api/couriers/3/" + kind, user, "POST", { reason: REASON }, randomUUID())).status, 403, role + " " + kind);
    assert.equal((await p.call("/api/couriers", user)).status, ["atencion", "operaciones"].includes(role) ? 200 : 403, role);
  }
  assert.equal((await p.call("/api/couriers")).status, 401);
  assert.equal((await p.call("/api/couriers/3/block", { ...p.admin, csrf: "otro" }, "POST", { reason: REASON }, randomUUID())).status, 403);
  assert.ok(delivery.calls.every((call) => call.method === "GET"));
  assert.equal(p.audits().length, 0);
});

test("Un motivo, una clave o un force inválidos se rechazan antes de llamar a delivery", async (t) => {
  const delivery = await fakeDelivery(t);
  const p = await portal(t, { delivery: delivery.url });
  const send = (body: unknown, key?: string) => p.call("/api/couriers/3/block", p.admin, "POST", body, key);
  for (const reason of [undefined, "corto", "         a", "x".repeat(501), "motivo con <b>marcas</b>", "motivo con \u0007 control"])
    assert.equal((await send({ reason }, randomUUID())).status, 400, String(reason));
  assert.equal((await send({ reason: REASON })).status, 400);
  assert.equal((await send({ reason: REASON }, "clave-que-no-es-uuid")).status, 400);
  assert.equal((await send({ reason: REASON, force: "true" }, randomUUID())).status, 400);
  assert.equal(delivery.calls.length, 0);
});

test("Con un pedido en curso se pide confirmar y solo entonces se bloquea", async (t) => {
  const delivery = await fakeDelivery(t);
  const p = await portal(t, { delivery: delivery.url });
  const first = await p.call("/api/couriers/4/block", p.admin, "POST", { reason: REASON }, randomUUID());
  assert.deepEqual(first, { status: 409, cookie: undefined, data: { error: "El repartidor tiene un pedido en curso (FD-77).", conflict: "active_order", orderId: 77 } });
  assert.equal(p.audits().length, 0);
  const forced = await p.call("/api/couriers/4/block", p.admin, "POST", { reason: REASON, force: true }, randomUUID());
  assert.equal(forced.data.courier.blocked, true);
  assert.equal(p.audits()[0].reason, REASON + " (se bloqueó aunque tenía un pedido en curso)");
  const again = await p.call("/api/couriers/4/block", p.admin, "POST", { reason: REASON }, randomUUID());
  assert.deepEqual([again.status, again.data], [409, { error: "El repartidor ya estaba bloqueado.", conflict: "state" }]);
});

test("Si se pierde la respuesta queda auditado sin confirmar, y reintentar lo confirma sin repetirlo", async (t) => {
  const delivery = await fakeDelivery(t);
  const p = await portal(t, { delivery: delivery.url });
  const key = randomUUID();
  delivery.loseNextAnswer();
  const lost = await p.call("/api/couriers/3/block", p.admin, "POST", { reason: REASON }, key);
  assert.equal(lost.status, 502);
  assert.match(lost.data.reference, /^[0-9A-F]{10}$/);
  assert.ok(!JSON.stringify(lost.data).includes("se perdió"), "el detalle técnico no llega al navegador");
  assert.equal(p.audits()[0].action, "bloqueo_sin_confirmar");
  assert.ok(p.audits()[0].reason.includes(lost.data.reference));
  const retry = await p.call("/api/couriers/3/block", p.admin, "POST", { reason: REASON }, key);
  assert.deepEqual([retry.status, delivery.events.size], [200, 1]);
  assert.deepEqual(p.audits().map((item) => item.action), ["repartidor_bloqueado", "bloqueo_sin_confirmar"]);
  delivery.fail(503);
  const down = await p.call("/api/couriers", p.admin);
  assert.deepEqual([down.status, JSON.stringify(down.data).includes("10.0.0.5")], [502, false]);
});

test("El pedido se abre por id para los perfiles de soporte", async (t) => {
  const app = express();
  app.get("/api/internal/support/orders/:id", (req, res) =>
    req.params.id === "41" ? void res.json({ id: 41, code: "FD-41", status: "Cancelado", createdAt: "2026-12-11T15:00:00Z", deliveryCode: "4321" }) : void res.status(404).json({ message: "Pedido no encontrado" }));
  const p = await portal(t, { orders: await listen(t, app) });
  const order = await p.call("/api/app-orders/41", await p.userWithRole("atencion"));
  assert.deepEqual([order.status, order.data.code, "deliveryCode" in order.data], [200, "FD-41", false]);
  assert.equal((await p.call("/api/app-orders/99", p.admin)).status, 404);
  assert.equal((await p.call("/api/app-orders/1e1", p.admin)).status, 404);
  assert.equal((await p.call("/api/app-orders/41", await p.userWithRole("finanzas"))).status, 403);
});

test("Un estado desconocido no se muestra como activo, y los textos explican el riesgo", () => {
  assert.equal(toCourier({ id: 1, estado: "SUSPENDIDO" }), null);
  assert.equal(toCourier(null), null);
  assert.match(orderRisk(5, "Retirado"), /trabado/);
  assert.match(orderRisk(5, "En camino"), /trabado/);
  assert.match(orderRisk(5, "Listo para retiro"), /se libera/);
  assert.match(orderRisk(5, null), /no pudimos consultar/);
  assert.match(failedLabel("Rechazado"), /comercio/);
  assert.equal(failedLabel("Cancelado"), "Cancelado");
  assert.equal(courierActionLabel("repartidor_bloqueado").text, "Bloqueado");
});
