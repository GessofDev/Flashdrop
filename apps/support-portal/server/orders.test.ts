// Pruebas del buscador de pedidos con un orders-service falso que sigue el contrato acordado.
import test from "node:test";
import assert from "node:assert/strict";
import express from "express";
import { API_KEY, listen, portal } from "./test-portal.ts";
import { ORDER_STATUSES, parseOrderSearch, toOrderSummary, toRestaurantMetrics } from "./orders.ts";
import { cancelText, ORDER_STATUS_BADGE } from "../src/v1/orderStory.ts";
import { percent, reasonLabel } from "../src/v1/restaurantStory.ts";

const BASE = "/api/internal/support/orders";

async function fakeOrders(t: test.TestContext) {
  const orders = Array.from({ length: 45 }, (_, index) => ({
    id: index + 1, code: "FD-" + (index + 1), status: index === 40 ? "Cancelado" : "Entregado", createdAt: "2026-12-11T15:00:00Z",
    restaurantId: 9, restaurantName: "Sushi Prueba", clientName: index % 2 ? "Ana P." : "Luis T.", commune: "Ñuñoa", courierId: 3, total: "14000.00",
    cancelReason: index === 40 ? "OTRO" : null, cancelReasonText: index === 40 ? "Se cayó el pedido" : null, clientPhone: "+56911111111",
  }));
  const calls: { query: Record<string, unknown>; requestId?: string }[] = [];
  const state: { status: number; body: unknown } = { status: 200, body: null };
  const app = express();
  app.get("/api/internal/support/restaurants/:id/metrics", (req, res) => {
    calls.push({ query: { id: req.params.id, ...req.query }, requestId: req.get("X-Request-Id") });
    if (state.status !== 200) return void res.status(state.status).json({ message: "auth-service timeout at 10.0.0.5" });
    if (state.body) return void res.json(state.body);
    res.json({
      restaurantId: Number(req.params.id), from: req.query.from, to: req.query.to, totalOrders: 120, rejectedOrders: 18, cancelledOrders: 6, rejectionRate: 0.15,
      rejectionReasons: [{ reason: "SIN_MOTIVO", count: 7 }, { reason: "SIN_STOCK", count: 11 }], cancelReasons: [{ reason: "NO_STORE_RESPONSE", count: 4 }, { reason: "NO_COURIER", count: 2 }], ownerEmail: "dueno@privado.test",
    });
  });
  app.get(BASE, (req, res) => {
    calls.push({ query: req.query, requestId: req.get("X-Request-Id") });
    if (req.get("X-Internal-Api-Key") !== API_KEY) return void res.status(403).json({ message: "forbidden" });
    if (state.status !== 200) return void res.status(state.status).json({ message: "auth-service timeout at 10.0.0.5" });
    if (state.body) return void res.json(state.body);
    const q = String(req.query.q ?? "").toLowerCase(), page = Number(req.query.page), size = Number(req.query.size);
    const found = orders.filter((item) => (!q || item.code.toLowerCase() === q || item.clientName.toLowerCase().includes(q)) && (!req.query.status || item.status === req.query.status));
    res.json({ items: found.slice(page * size, (page + 1) * size), page, size, totalElements: found.length, totalPages: Math.ceil(found.length / size) });
  });
  return { url: await listen(t, app), calls, state };
}

test("Sin la URL de orders el buscador queda desactivado", async (t) => {
  const p = await portal(t, {});
  const list = await p.call("/api/app-orders", p.admin);
  assert.deepEqual([list.status, list.data.enabled, list.data.items], [200, false, []]);
});

test("Buscar por código entrega solo los campos conocidos y manda el código de referencia", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { orders: orders.url });
  const found = await p.call("/api/app-orders?q=fd41", await p.userWithRole("atencion"));
  assert.equal(found.status, 200, JSON.stringify(found.data));
  assert.deepEqual(found.data.items, [{
    id: 41, code: "FD-41", status: "Cancelado", createdAt: "2026-12-11T15:00:00Z", restaurantId: 9, restaurantName: "Sushi Prueba", clientName: "Luis T.",
    commune: "Ñuñoa", courierId: 3, total: 14000, cancelReason: "OTRO", cancelReasonText: "Se cayó el pedido",
  }]);
  assert.equal(orders.calls[0].query.q, "FD-41");
  assert.ok(orders.calls[0].requestId);
});

test("Las páginas y los filtros viajan a orders, con las fechas como días completos de Chile", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { orders: orders.url });
  const last = await p.call("/api/app-orders?page=2", p.admin);
  assert.deepEqual([last.data.items.length, last.data.page, last.data.totalPages, last.data.total], [5, 2, 3, 45]);
  await p.call("/api/app-orders?" + new URLSearchParams({ q: "ana", status: "Entregado", restaurantId: "9", courierId: "3", from: "2026-12-01", to: "2026-12-11" }), p.admin);
  assert.deepEqual({ ...orders.calls[1].query }, {
    page: "0", size: "20", q: "ana", status: "Entregado", restaurantId: "9", courierId: "3", from: "2026-12-01T03:00:00.000Z", to: "2026-12-12T03:00:00.000Z",
  });
});

test("Una búsqueda inválida se rechaza sin llamar a orders", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { orders: orders.url });
  for (const query of ["q=a", "q=%3Cb%3E", "q=" + "a".repeat(61), "status=Inventado", "status=Cancelado&status=Entregado", "restaurantId=x", "courierId=0", "page=-1", "from=2026-02-31", "from=2026-12-11&to=2026-12-01"])
    assert.equal((await p.call("/api/app-orders?" + query, p.admin)).status, 400, query);
  assert.equal(orders.calls.length, 0);
});

test("Finanzas y Análisis no pueden buscar pedidos, ni quien no ha iniciado sesión", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { orders: orders.url });
  for (const role of ["finanzas", "analisis"]) assert.equal((await p.call("/api/app-orders", await p.userWithRole(role))).status, 403, role);
  assert.equal((await p.call("/api/app-orders")).status, 401);
  assert.equal(orders.calls.length, 0);
});

test("Si orders falla o aún no trae el buscador, se explica sin mostrar una lista vacía ni detalles técnicos", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { orders: orders.url });
  orders.state.status = 503;
  const down = await p.call("/api/app-orders?q=ana", p.admin);
  assert.equal(down.status, 502);
  assert.ok(down.data.reference);
  assert.doesNotMatch(JSON.stringify(down.data), /10\.0\.0\.5|auth-service/);
  orders.state.status = 404;
  const missing = await p.call("/api/app-orders", p.admin);
  assert.equal(missing.status, 503);
  assert.match(missing.data.error, /todavía no está disponible/);
  Object.assign(orders.state, { status: 200, body: { items: [{ id: 1 }], totalPages: 1 } });
  assert.equal((await p.call("/api/app-orders", p.admin)).status, 502);
});

test("Métricas del restaurante: periodo, campos conocidos, permisos y errores", async (t) => {
  const orders = await fakeOrders(t);
  const p = await portal(t, { orders: orders.url });
  const before = Date.now();
  const metrics = await p.call("/api/restaurants/9/metrics?days=7", await p.userWithRole("operaciones"));
  assert.equal(metrics.status, 200, JSON.stringify(metrics.data));
  assert.deepEqual(metrics.data.rejectionReasons, [{ reason: "SIN_STOCK", count: 11 }, { reason: "SIN_MOTIVO", count: 7 }], "ordenados de más a menos");
  assert.deepEqual([metrics.data.enabled, metrics.data.days, metrics.data.totalOrders, metrics.data.rejectionRate], [true, 7, 120, 0.15]);
  assert.doesNotMatch(JSON.stringify(metrics.data), /ownerEmail|privado/);
  const sent = orders.calls[0].query as Record<string, string>;
  assert.equal(sent.id, "9");
  assert.ok(Math.abs(Date.parse(sent.to) - Date.parse(sent.from) - 7 * 86_400_000) < 1000 && Date.parse(sent.to) >= before - 1000);
  assert.equal((await p.call("/api/restaurants/9/metrics", p.admin)).data.days, 30);
  for (const query of ["days=31", "days=abc", "days=7&days=30"]) assert.equal((await p.call("/api/restaurants/9/metrics?" + query, p.admin)).status, 400, query);
  assert.equal((await p.call("/api/restaurants/0/metrics", p.admin)).status, 404);
  assert.equal((await p.call("/api/restaurants/9/metrics", await p.userWithRole("finanzas"))).status, 403);
  orders.state.status = 404;
  const missing = await p.call("/api/restaurants/9/metrics", p.admin);
  assert.deepEqual([missing.status, /todavía no están disponibles/.test(missing.data.error)], [503, true]);
  orders.state.status = 503;
  const down = await p.call("/api/restaurants/9/metrics", p.admin);
  assert.deepEqual([down.status, JSON.stringify(down.data).includes("10.0.0.5")], [502, false]);
  Object.assign(orders.state, { status: 200, body: { totalOrders: 3, rejectedOrders: 1, cancelledOrders: 0, rejectionRate: 1.5, rejectionReasons: [], cancelReasons: [] } });
  assert.equal((await p.call("/api/restaurants/9/metrics", p.admin)).status, 502);
  const off = await portal(t, {});
  assert.deepEqual((await off.call("/api/restaurants/9/metrics", off.admin)).data, { enabled: false });
});

test("Datos opcionales vacíos, textos del motivo y estados", () => {
  const summary = toOrderSummary({ id: 5, code: "FD-5", status: "Nuevo pedido", createdAt: "2026-12-11T15:00:00Z" });
  assert.deepEqual([summary?.clientName, summary?.restaurantName, summary?.courierId, summary?.total], [null, null, null, null]);
  assert.equal(toOrderSummary(null), null);
  assert.equal(parseOrderSearch({ q: " 41 " }).filter.q, "FD-41");
  assert.equal(parseOrderSearch({ q: "Ana" }).filter.q, "Ana");
  assert.equal(cancelText({ cancelReason: "OTRO", cancelReasonText: "Se cayó" }), "otro motivo: Se cayó");
  assert.equal(cancelText({ cancelReason: null, cancelReasonText: null }), null);
  assert.equal(toRestaurantMetrics({ totalOrders: 0, rejectedOrders: 0, cancelledOrders: 0, rejectionRate: 0, rejectionReasons: [], cancelReasons: [] })?.totalOrders, 0);
  assert.equal(toRestaurantMetrics({ totalOrders: -1, rejectedOrders: 0, cancelledOrders: 0, rejectionRate: 0, rejectionReasons: [], cancelReasons: [] }), null);
  assert.deepEqual([reasonLabel("SIN_STOCK"), reasonLabel("SIN_MOTIVO"), reasonLabel("NUEVO_CODIGO")], ["Sin stock", "Sin motivo indicado", "Nuevo codigo"]);
  assert.equal(percent(0.15).replace(/\s/g, ""), "15%");
  // El selector de la vista ofrece los mismos estados que acepta el servidor.
  assert.deepEqual(Object.keys(ORDER_STATUS_BADGE), [...ORDER_STATUSES]);
});
