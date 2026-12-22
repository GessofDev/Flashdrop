// Pruebas de la sección Repartidores con un delivery-service y un orders-service falsos en memoria.
import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import express from "express";
import { API_KEY, listen, portal } from "./test-portal.ts";
import { toCourier } from "./couriers.ts";
import { courierActionLabel, failedLabel, orderRisk, pendingOrderWarning } from "../src/v1/courierStory.ts";

const REASON = "Tres reclamos por pedidos no entregados";
const BASE = "/api/internal/support/delivery-persons";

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
  // Como orders hoy: la liberación que pide delivery al bloquear con force falla con este status.
  let releaseFails: number | null = null;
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
    // Ya bloqueado, con force y un pedido sin retirar: delivery solo reintenta la liberación.
    if (kind === "block" && item.estado === "BLOQUEADO" && req.body.force && item.orderId && item.orderId !== 78) {
      if (releaseFails) return void res.status(releaseFails).json({ status: releaseFails, message: "orders release failed" });
      item.orderId = null;
      return void ok(res, item);
    }
    if (!events.has(event)) {
      if (item.estado === target) return void res.status(409).json({ status: 409, message: "Delivery person is already blocked", currentState: item });
      if (kind === "block" && item.orderId && !req.body.force) return void res.status(409).json({ status: 409, message: "Active route", orderId: item.orderId });
      events.add(event);
      item.estado = target;
      item.activeBlock = kind === "block" ? { reason: req.body.reason, blockedAt: "2026-12-21T15:00:00Z", actor: req.get("X-Support-Actor") } : null;
      if (kind === "block" && req.body.force && item.orderId) {
        if (releaseFails) return void res.status(releaseFails).json({ status: releaseFails, message: "orders release failed" });
        if (item.orderId !== 78) item.orderId = null;
      }
    }
    if (failAfterApplying) {
      failAfterApplying = false;
      return void res.status(503).json({ message: "se aplicó pero la respuesta se perdió" });
    }
    ok(res, item);
  });
  return { url: await listen(t, app), people, calls, events, fail(status: number | null) { failWith = status; }, failRelease(status: number | null) { releaseFails = status; }, loseNextAnswer() { failAfterApplying = true; } };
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

test("Si orders no libera el pedido, el bloqueo igual se informa y se audita, y se puede reintentar la liberación", async (t) => {
  for (const status of [400, 404, 409, 429, 503]) {
    const delivery = await fakeDelivery(t);
    const p = await portal(t, { delivery: delivery.url });
    delivery.failRelease(status);
    const blocked = await p.call("/api/couriers/4/block", p.admin, "POST", { reason: REASON, force: true }, randomUUID());
    assert.equal(blocked.status, 200, status + " " + JSON.stringify(blocked.data));
    assert.deepEqual([blocked.data.courier.blocked, blocked.data.courier.orderId], [true, 77]);
    assert.deepEqual(p.audits().map((item) => [item.action, item.reason]), [["repartidor_bloqueado", REASON + " (quedó bloqueado, pero FlashDrop no pudo liberar el pedido en curso)"]]);

    const stillFailing = await p.call("/api/couriers/4/release", p.admin, "POST", { reason: "Reintento de liberar el pedido" }, randomUUID());
    assert.equal(stillFailing.status, 502);
    assert.match(stillFailing.data.error, /todavía no pudo liberar el pedido FD-77/);
    assert.equal(p.audits()[0].action, "liberacion_sin_confirmar");

    delivery.failRelease(null);
    const released = await p.call("/api/couriers/4/release", p.admin, "POST", { reason: "Reintento de liberar el pedido" }, randomUUID());
    assert.deepEqual([released.status, released.data.courier.orderId, released.data.history[0].action], [200, null, "liberacion_reintentada"]);
    const nothingLeft = await p.call("/api/couriers/4/release", p.admin, "POST", { reason: "Reintento de liberar el pedido" }, randomUUID());
    assert.deepEqual([nothingLeft.status, nothingLeft.data.error], [409, "El repartidor ya no tiene un pedido pendiente de liberar."]);
  }
});

test("Un bloqueo hecho por otra persona a la vez no se audita como propio cuando delivery responde error", async (t) => {
  const expected: [number, number, string[]][] = [[400, 400, []], [404, 409, []], [409, 409, []], [429, 429, []], [503, 502, ["bloqueo_sin_confirmar"]]];
  for (const [status, answered, audited] of expected) {
    const delivery = await fakeDelivery(t);
    const p = await portal(t, { delivery: delivery.url });
    Object.assign(delivery.people.get(4)!, { estado: "BLOQUEADO", activeBlock: { reason: "Bloqueado por otra persona", blockedAt: "2026-12-21T15:00:00Z", actor: "otra@qa.test" } });
    delivery.failRelease(status);
    const result = await p.call("/api/couriers/4/block", p.admin, "POST", { reason: REASON, force: true }, randomUUID());
    assert.equal(result.status, answered, status + " " + JSON.stringify(result.data));
    assert.doesNotMatch(result.data.error, /No existe un repartidor/);
    assert.deepEqual(p.audits().map((item) => item.action), audited, "status " + status);
  }
});

test("Reintentar liberar: solo Supervisión y Administración, y explica cuando el pedido ya fue retirado", async (t) => {
  const delivery = await fakeDelivery(t);
  const p = await portal(t, { delivery: delivery.url });
  delivery.people.get(4)!.orderId = 78;
  await p.call("/api/couriers/4/block", p.admin, "POST", { reason: REASON, force: true }, randomUUID());
  const atencion = await p.userWithRole("atencion");
  assert.equal((await p.call("/api/couriers/4/release", atencion, "POST", { reason: "Reintento de liberar el pedido" }, randomUUID())).status, 403);
  const pickedUp = await p.call("/api/couriers/4/release", p.admin, "POST", { reason: "Reintento de liberar el pedido" }, randomUUID());
  assert.equal(pickedUp.status, 409);
  assert.match(pickedUp.data.error, /FD-78 ya no se puede liberar/);
  // Sin force y sin pedido, un error de delivery no se confunde con un bloqueo parcial.
  delivery.fail(503);
  assert.equal((await p.call("/api/couriers/3/block", p.admin, "POST", { reason: REASON }, randomUUID())).status, 502);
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
  assert.match(pendingOrderWarning({ blocked: true, orderId: 5 }) ?? "", /FD-5 sigue asignado/);
  assert.equal(pendingOrderWarning({ blocked: true, orderId: null }), null);
  assert.equal(pendingOrderWarning({ blocked: false, orderId: 5 }), null);
  assert.match(failedLabel("Rechazado"), /restaurante/);
  assert.equal(failedLabel("Cancelado"), "Cancelado");
  assert.equal(courierActionLabel("repartidor_bloqueado").text, "Bloqueado");
});
