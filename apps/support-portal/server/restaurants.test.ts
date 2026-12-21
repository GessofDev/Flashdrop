// Pruebas de la sección Restaurantes con un catalog-service falso en memoria.
import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import express from "express";
import { API_KEY, listen, portal } from "./test-portal.ts";
import { toRestaurant } from "./restaurants.ts";
import { pauseLimit, pauseTitle, weekHours } from "../src/v1/restaurantStory.ts";

const REASON = "Rechaza todos los pedidos y no contesta";
const BASE = "/api/internal/support/restaurants";

/** catalog-service falso: mismo formato (sin envoltorio), errores e idempotencia que el real. */
async function fakeCatalog(t: test.TestContext) {
  const store = (id: number, name: string, extra = {}) => ({
    id, name, address: "Av. Siempre Viva " + id, status: "ABIERTO", pausedUntil: null as string | null, pauseReason: null as string | null, ownerEmail: "dueno@privado.test",
    hours: [{ day: 1, opensAt: "18:00", closesAt: "23:00" }, { day: 1, opensAt: "12:00", closesAt: "15:00" }], pauseHistory: [] as any[], ...extra,
  });
  const stores = new Map([[9, store(9, "Sushi Prueba")], [10, store(10, "Pizza Sin Horario", { hours: [], status: "CERRADO" })]]);
  const calls: { method: string; path: string; actor?: string; key?: string; traceId?: string; body: any }[] = [];
  const operations = new Map<string, string>();
  let loseAnswer = false;
  const app = express();
  app.use(express.json());
  app.use((req, res, next) => {
    calls.push({ method: req.method, path: req.originalUrl, actor: req.get("X-Support-Actor"), key: req.get("Idempotency-Key"), traceId: req.get("X-Trace-Id"), body: req.body });
    if (req.get("X-Internal-Api-Key") !== API_KEY) return void res.status(403).json({ message: "forbidden" });
    next();
  });
  app.get(BASE, (req, res) => {
    const q = String(req.query.q ?? "").toLowerCase(), page = Number(req.query.page), size = Number(req.query.size);
    const found = [...stores.values()].filter((item) => item.name.toLowerCase().includes(q) || String(item.id) === q);
    res.json({ items: found.slice(page * size, (page + 1) * size), page, size, totalElements: found.length, totalPages: Math.ceil(found.length / size) });
  });
  app.get(BASE + "/:id", (req, res) => {
    const item = stores.get(Number(req.params.id));
    if (!item) return void res.status(404).json({ message: "Restaurant not found with id" });
    res.json(item);
  });
  for (const kind of ["pause", "resume"]) app.post(BASE + "/:id/" + kind, (req, res) => {
    const item = stores.get(Number(req.params.id));
    if (!item) return void res.status(404).json({ message: "Restaurant not found with id" });
    const key = req.get("Idempotency-Key")!, content = JSON.stringify([kind, item.id, req.body]);
    if (operations.has(key) && operations.get(key) !== content) return void res.status(409).json({ status: 409, message: "Idempotency-Key ya se uso", currentState: item });
    if (!operations.has(key)) {
      const paused = item.status === "PAUSADO";
      if (paused === (kind === "pause")) return void res.status(409).json({ status: 409, message: "estado incompatible", currentState: item });
      if (req.body.duration === "UNTIL_CLOSE" && !item.hours.length) return void res.status(400).json({ message: "No hay un cierre proximo configurado; usa ONE_HOUR o INDEFINITE" });
      operations.set(key, content);
      const until = req.body.duration === "ONE_HOUR" ? "2026-12-21T16:00:00-03:00" : null;
      Object.assign(item, kind === "pause" ? { status: "PAUSADO", pausedUntil: until, pauseReason: req.body.reason } : { status: "ABIERTO", pausedUntil: null, pauseReason: null });
      item.pauseHistory.push({ id: item.pauseHistory.length + 1, restaurantId: item.id, action: kind.toUpperCase(), actor: req.get("X-Support-Actor"), occurredAt: "2026-12-21T15:00:00-03:00", reason: req.body.reason, duration: req.body.duration ?? null, pausedUntil: until, idempotencyKey: key });
    }
    if (loseAnswer) {
      loseAnswer = false;
      return void res.status(500).json({ message: "se perdió la respuesta" });
    }
    res.json(item);
  });
  return { url: await listen(t, app), stores, calls, operations, loseNextAnswer() { loseAnswer = true; } };
}

test("Sin la URL de catalog la sección queda desactivada y el portal sigue funcionando", async (t) => {
  const p = await portal(t, {});
  const list = await p.call("/api/restaurants", p.admin);
  assert.deepEqual([list.status, list.data.enabled], [200, false]);
  assert.equal((await p.call("/api/restaurants/9", p.admin)).status, 503);
});

test("Buscar y abrir la ficha entrega solo los campos conocidos", async (t) => {
  const catalog = await fakeCatalog(t);
  const p = await portal(t, { catalog: catalog.url });
  const atencion = await p.userWithRole("atencion");
  const found = await p.call("/api/restaurants?q=sushi", atencion);
  assert.deepEqual([found.data.total, found.data.items], [1, [{ id: 9, name: "Sushi Prueba", address: "Av. Siempre Viva 9", status: "ABIERTO", pausedUntil: null, pauseReason: null }]]);
  const detail = await p.call("/api/restaurants/9", atencion);
  assert.deepEqual([detail.data.hours.length, detail.data.history], [2, []]);
  assert.ok(!JSON.stringify(detail.data).includes("privado"), "no se reenvían datos del dueño");
  assert.match(catalog.calls.at(-1)!.traceId!, /^[0-9A-F]{10}$/);
  assert.equal((await p.call("/api/restaurants/99", atencion)).data.error, "No existe un restaurante con ese id.");
  const before = catalog.calls.length;
  for (const query of ["q=" + "a".repeat(101), "q=%3Cb%3E", "page=-1"]) assert.equal((await p.call("/api/restaurants?" + query, atencion)).status, 400, query);
  assert.equal((await p.call("/api/restaurants/abc", atencion)).status, 404);
  assert.equal(catalog.calls.length, before);
});

test("Supervisión pausa y reanuda, y queda en la ficha y en la auditoría", async (t) => {
  const catalog = await fakeCatalog(t);
  const p = await portal(t, { catalog: catalog.url });
  const supervision = await p.userWithRole("supervision");
  const key = randomUUID();
  const paused = await p.call("/api/restaurants/9/pause", supervision, "POST", { reason: REASON, duration: "ONE_HOUR" }, key);
  assert.deepEqual([paused.status, paused.data.status, paused.data.pauseReason], [200, "PAUSADO", REASON]);
  const sent = catalog.calls.at(-1)!;
  assert.deepEqual([sent.actor, sent.key, sent.body], ["supervision@qa.test", key, { reason: REASON, duration: "ONE_HOUR" }]);
  const again = await p.call("/api/restaurants/9/pause", supervision, "POST", { reason: REASON, duration: "INDEFINITE" }, randomUUID());
  assert.deepEqual([again.status, again.data], [409, { error: "El restaurante ya estaba pausado.", conflict: "state" }]);
  const resumed = await p.call("/api/restaurants/9/resume", supervision, "POST", { reason: "El dueño ya respondió" }, randomUUID());
  assert.deepEqual([resumed.data.status, resumed.data.history.map((item: any) => item.action)], ["ABIERTO", ["RESUME", "PAUSE"]]);
  const twice = await p.call("/api/restaurants/9/resume", supervision, "POST", { reason: "El dueño ya respondió" }, randomUUID());
  assert.equal(twice.data.error, "El restaurante no tenía una pausa vigente.");
  assert.deepEqual(p.audits().map((item) => [item.action, item.entity, item.reason]), [
    ["restaurante_reanudado", "Restaurante 9", "El dueño ya respondió"], ["restaurante_pausado", "Restaurante 9", REASON + " (por 1 hora)"],
  ]);
});

test("Los demás perfiles no pueden pausar aunque llamen directo al servidor", async (t) => {
  const catalog = await fakeCatalog(t);
  const p = await portal(t, { catalog: catalog.url });
  for (const role of ["atencion", "operaciones", "finanzas", "analisis"]) {
    const user = await p.userWithRole(role);
    for (const kind of ["pause", "resume"])
      assert.equal((await p.call("/api/restaurants/9/" + kind, user, "POST", { reason: REASON, duration: "ONE_HOUR" }, randomUUID())).status, 403, role + " " + kind);
    assert.equal((await p.call("/api/restaurants", user)).status, ["atencion", "operaciones"].includes(role) ? 200 : 403, role);
  }
  assert.ok(catalog.calls.every((call) => call.method === "GET"));
  assert.equal(p.audits().length, 0);
});

test("Datos inválidos se rechazan antes de llamar, y sin cierre próximo se pide otra duración", async (t) => {
  const catalog = await fakeCatalog(t);
  const p = await portal(t, { catalog: catalog.url });
  const pause = (id: number, body: unknown, key?: string) => p.call("/api/restaurants/" + id + "/pause", p.admin, "POST", body, key);
  for (const body of [{ reason: REASON }, { reason: REASON, duration: "TWO_DAYS" }, { reason: "corto", duration: "ONE_HOUR" }, { reason: "motivo con <b>", duration: "ONE_HOUR" }])
    assert.equal((await pause(9, body, randomUUID())).status, 400, JSON.stringify(body));
  assert.equal((await pause(9, { reason: REASON, duration: "ONE_HOUR" })).status, 400);
  assert.equal(catalog.calls.length, 0);
  const closing = await pause(10, { reason: REASON, duration: "UNTIL_CLOSE" }, randomUUID());
  assert.deepEqual([closing.status, closing.data.error], [400, "Este restaurante no tiene un cierre próximo en su horario. Elige una hora o sin plazo."]);
  assert.equal(p.audits().length, 0);
});

test("Si se pierde la respuesta queda sin confirmar, y reintentar no pausa ni audita dos veces", async (t) => {
  const catalog = await fakeCatalog(t);
  const p = await portal(t, { catalog: catalog.url });
  const key = randomUUID();
  const send = (duration = "INDEFINITE") => p.call("/api/restaurants/9/pause", p.admin, "POST", { reason: REASON, duration }, key);
  catalog.loseNextAnswer();
  const lost = await send();
  assert.equal(lost.status, 502);
  assert.ok(p.audits()[0].reason.includes(lost.data.reference));
  assert.deepEqual((await Promise.all([send(), send()])).map((item) => item.status), [200, 200]);
  assert.deepEqual([catalog.operations.size, p.audits().map((item) => item.action)], [1, ["restaurante_pausado", "pausa_sin_confirmar"]]);
  assert.equal((await send("ONE_HOUR")).status, 409, "la misma clave con otra duración se rechaza");
});

test("Los textos muestran todos los tramos del día y el límite de la pausa", () => {
  const week = weekHours([{ day: 1, opensAt: "18:00", closesAt: "23:00" }, { day: 1, opensAt: "12:00", closesAt: "15:00" }]);
  assert.deepEqual([week[0], week[6]], [{ name: "Lunes", text: "12:00 a 15:00 y 18:00 a 23:00" }, { name: "Domingo", text: "Cerrado" }]);
  assert.equal(pauseLimit(null), "sin plazo");
  assert.match(pauseLimit("2026-12-21T16:00:00-03:00"), /^hasta el 21-12/);
  assert.equal(pauseTitle({ id: 1, action: "RESUME", actor: "a@b.cl", at: null, reason: null, duration: null, pausedUntil: null }), "Reanudado por a@b.cl");
  assert.equal(toRestaurant({ id: 1, status: "OTRO" }), null);
});
