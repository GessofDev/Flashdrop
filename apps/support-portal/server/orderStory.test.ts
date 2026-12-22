// Línea de tiempo «Qué pasó» y diagnóstico del pedido de un reporte.
import test from "node:test";
import assert from "node:assert/strict";
import { toSupportOrder, type SupportOrder } from "./flashdrop.ts";
import { orderDiagnosis, orderTimeline } from "../src/v1/orderStory.ts";

function order(overrides: Partial<SupportOrder> = {}): SupportOrder {
  return {
    id: 41, code: "FD-41", status: "En camino", receptionMode: "SEGURO",
    createdAt: "2026-12-11T15:00:00Z", acceptedAt: "2026-12-11T15:02:00Z", cancelledAt: null,
    cancelReason: null, cancelReasonText: null, address: "Av. Siempre Viva 123", commune: "Ñuñoa",
    restaurantId: 9, restaurantName: "Sushi Prueba", clientId: 7, clientName: "Cliente P.", courierId: 3,
    subtotal: 12000, deliveryFee: 2000, total: 14000,
    items: [{ name: "Roll", quantity: 2, unitPrice: 6000, lineTotal: 12000 }],
    deliveryEvents: [], refunds: [], paymentMethod: "Tarjeta", deliveredAt: null, statusHistory: [], ...overrides,
  };
}

test("Pedido en curso: línea de tiempo en orden y estado actual al final", () => {
  const steps = orderTimeline(order());
  assert.deepEqual(steps.map((step) => step.title), ["Pedido creado", "El restaurante aceptó el pedido", "Estado actual: en camino"]);
  assert.equal(steps.at(-1)!.at, null);
  assert.match(orderDiagnosis(order()).text, /sigue en curso \(en camino\)/);
});

test("Anulado después del retiro: muestra la operación, el motivo, quién y el reembolso F17", () => {
  const cancelled = order({
    status: "Cancelado", cancelledAt: "2026-12-11T15:40:00Z", cancelReason: "ANULADO_TRAS_RETIRO",
    deliveryEvents: [{
      type: "CANCEL_AFTER_PICKUP", state: "SUCCEEDED", actorRole: "REPARTIDOR", reason: "Accidente en el camino",
      previousStatus: "En camino", resultingStatus: "Cancelado", createdAt: "2026-12-11T15:39:00Z",
    }],
    refunds: [{ type: "TOTAL", amount: 14000, reason: "F17", status: "HECHO", createdAt: "2026-12-11T15:41:00Z" }],
  });
  const steps = orderTimeline(cancelled);
  assert.deepEqual(steps.map((step) => step.title), [
    "Pedido creado",
    "El restaurante aceptó el pedido",
    "El repartidor anuló el pedido después de retirarlo",
    "Pedido cancelado",
    "Reembolso total de $14.000: hecho",
  ]);
  assert.equal(steps[2].detail, "Motivo: Accidente en el camino · Hecho por: repartidor · En camino → Cancelado");
  assert.equal(steps[3].detail, "Motivo: anulado después del retiro");
  assert.equal(steps[4].detail, "Por anulado después del retiro");
  const diagnosis = orderDiagnosis(cancelled);
  assert.equal(diagnosis.tone, "warn");
  assert.match(diagnosis.text, /se canceló: anulado después del retiro.*Ya se devolvieron \$14\.000 \(el total del pedido\)/);
});

test("Lo que hizo soporte no se le atribuye al repartidor", () => {
  const event = { state: "SUCCEEDED", actorRole: "SOPORTE", reason: "Repartidor bloqueado", previousStatus: null, resultingStatus: null, createdAt: "2026-12-11T15:10:00Z" };
  const released = orderTimeline(order({ deliveryEvents: [{ ...event, type: "RELEASE" }] }));
  assert.ok(released.some((step) => step.title === "Soporte liberó el pedido"));
  const cancelled = order({
    status: "Cancelado", cancelledAt: "2026-12-11T15:11:00Z", cancelReason: "ANULADO_TRAS_RETIRO", cancelReasonText: "Repartidor bloqueado",
    deliveryEvents: [{ ...event, type: "CANCEL_AFTER_PICKUP" }],
  });
  const steps = orderTimeline(cancelled);
  assert.ok(steps.some((step) => step.title === "Soporte anuló el pedido después de retirarlo"));
  assert.doesNotMatch(JSON.stringify(steps) + orderDiagnosis(cancelled).text, /el repartidor anuló/i);
});

test("Rechazo del restaurante sin reembolso registrado pide revisar el pago", () => {
  const rejected = order({ status: "Rechazado", acceptedAt: null, cancelledAt: "2026-12-11T15:03:00Z", cancelReason: "SIN_STOCK", cancelReasonText: "Sin salmón" });
  assert.equal(orderTimeline(rejected).at(-1)!.title, "El restaurante rechazó el pedido");
  assert.equal(orderTimeline(rejected).at(-1)!.detail, "Motivo: sin stock: Sin salmón");
  const diagnosis = orderDiagnosis(rejected);
  assert.equal(diagnosis.tone, "warn");
  assert.match(diagnosis.text, /El restaurante rechazó el pedido: sin stock: Sin salmón\. No aparece un reembolso registrado/);
});

test("Pago vencido no sugiere un reembolso que no corresponde", () => {
  const expired = order({ status: "Cancelado", acceptedAt: null, cancelledAt: "2026-12-11T15:20:00Z", cancelReason: "PAGO_VENCIDO" });
  const text = orderDiagnosis(expired).text;
  assert.match(text, /venció el plazo para pagar.*no corresponde reembolso/);
  assert.doesNotMatch(text, /revisa si el pedido alcanzó a pagarse/);
});

test("Operaciones o reembolsos fallidos marcan el caso en rojo", () => {
  const failing = order({
    deliveryEvents: [{ type: "RELEASE", state: "FAILED", actorRole: "REPARTIDOR", reason: "delivery-service no respondió", previousStatus: null, resultingStatus: null, createdAt: "2026-12-11T15:10:00Z" }],
    refunds: [{ type: "PARCIAL", amount: 3000, reason: "CLIENTE_AUSENTE", status: "FALLIDO", createdAt: "2026-12-11T15:30:00Z" }],
  });
  const steps = orderTimeline(failing);
  assert.equal(steps[2].tone, "bad");
  assert.equal(steps[2].title, "El repartidor liberó el pedido (no se completó)");
  assert.equal(steps[3].title, "Reembolso parcial de $3.000: falló");
  const diagnosis = orderDiagnosis(failing);
  assert.equal(diagnosis.tone, "bad");
  assert.match(diagnosis.text, /una operación de reparto que falló \(delivery-service no respondió\).*Un reembolso falló/);
});

test("Entregado pero el cliente dice que no llegó: el diagnóstico pide revisar con el repartidor", () => {
  const delivered = order({ status: "Entregado" });
  assert.equal(orderDiagnosis(delivered).tone, "ok");
  const claim = orderDiagnosis(delivered, "PEDIDO_NO_LLEGA");
  assert.equal(claim.tone, "warn");
  assert.match(claim.text, /figura como entregado\. El cliente reporta un problema/);
  assert.equal(orderTimeline(delivered).at(-1)!.title, "Estado actual: entregado");
});

test("Listo para retiro sin repartidor lo dice en el diagnóstico", () => {
  assert.match(orderDiagnosis(order({ status: "Listo para retiro", courierId: null })).text, /Todavía no tiene repartidor asignado/);
});

test("Con historial de estados, la línea de tiempo usa cada cambio con quién lo hizo, sin repetir pasos", () => {
  const delivered = order({
    status: "Entregado", deliveredAt: "2026-12-11T15:40:00Z",
    statusHistory: [
      { previousStatus: null, status: "Nuevo pedido", at: "2026-12-11T15:00:00Z", actorRole: "CLIENTE" },
      { previousStatus: "Nuevo pedido", status: "Preparando", at: "2026-12-11T15:02:00Z", actorRole: "RESTAURANTE" },
      { previousStatus: "Preparando", status: "Listo para retiro", at: "2026-12-11T15:20:00Z", actorRole: "RESTAURANTE" },
      { previousStatus: "Listo para retiro", status: "Entregado", at: "2026-12-11T15:40:00Z", actorRole: "REPARTIDOR" },
    ],
  });
  const steps = orderTimeline(delivered);
  assert.deepEqual(steps.map((step) => [step.title, step.detail]), [
    ["Pedido creado", "En Sushi Prueba"],
    ["El restaurante aceptó el pedido", "Hecho por: restaurante"],
    ["Pasó a «listo para retiro»", "Hecho por: restaurante"],
    ["Pedido entregado", "Hecho por: repartidor"],
  ]);
  const cancelled = orderTimeline(order({
    status: "Cancelado", cancelledAt: "2026-12-11T15:10:00Z", cancelReason: "NO_COURIER",
    statusHistory: [{ previousStatus: "Preparando", status: "Cancelado", at: "2026-12-11T15:10:00Z", actorRole: "SISTEMA" }],
  }));
  assert.deepEqual(cancelled.map((step) => step.title), ["Pedido creado", "Pedido cancelado"]);
  assert.equal(cancelled[1].detail, "Motivo: no se encontró un repartidor a tiempo · Hecho por: sistema");
  // En curso: el último cambio ya dice el estado, no se agrega «Estado actual».
  const preparing = orderTimeline(order({ status: "Preparando", statusHistory: [{ previousStatus: "Nuevo pedido", status: "Preparando", at: "2026-12-11T15:02:00Z", actorRole: "RESTAURANTE" }] }));
  assert.deepEqual(preparing.map((step) => step.title), ["Pedido creado", "El restaurante aceptó el pedido"]);
});

test("Pedido anterior al historial: entregado con su hora y sin pasos repetidos", () => {
  const steps = orderTimeline(order({ status: "Entregado", deliveredAt: "2026-12-11T15:40:00Z" }));
  assert.deepEqual(steps.map((step) => step.title), ["Pedido creado", "El restaurante aceptó el pedido", "Pedido entregado"]);
  assert.deepEqual(orderTimeline(order({ status: "Entregado" })).map((step) => step.title).at(-1), "Estado actual: entregado");
});

test("El detalle de orders se copia solo con los campos conocidos y montos como enteros", () => {
  const parsed = toSupportOrder({
    ...order(), deliveryCode: "1234", clientPhone: "+56911111111", subtotal: "12000.00", total: 14000.4,
    items: [{ productId: 1, name: "Roll", quantity: 2, unitPrice: "6000.00", lineTotal: "12000.00", secret: "x" }],
  });
  assert.ok(parsed);
  assert.equal(parsed.subtotal, 12000);
  assert.equal(parsed.total, 14000);
  assert.deepEqual(parsed.items, [{ name: "Roll", quantity: 2, unitPrice: 6000, lineTotal: 12000 }]);
  const json = JSON.stringify(parsed);
  assert.doesNotMatch(json, /deliveryCode|1234|clientPhone|secret/);
  const withHistory = toSupportOrder({
    ...order(), paymentMethod: "Tarjeta", deliveredAt: "2026-12-11T15:40:00Z", actorUserId: 99,
    statusHistory: [{ previousStatus: null, status: "Nuevo pedido", at: "2026-12-11T15:00:00Z", actorRole: "CLIENTE", actorUserId: 99 }, { status: "Sin fecha" }, null],
  });
  assert.deepEqual([withHistory?.paymentMethod, withHistory?.deliveredAt, withHistory?.statusHistory], ["Tarjeta", "2026-12-11T15:40:00Z", [{ previousStatus: null, status: "Nuevo pedido", at: "2026-12-11T15:00:00Z", actorRole: "CLIENTE" }]]);
  assert.doesNotMatch(JSON.stringify(withHistory), /actorUserId/);
  const old = toSupportOrder({ id: 1, code: "FD-1", status: "Entregado", createdAt: "2026-12-11T15:00:00Z" });
  assert.deepEqual([old?.paymentMethod, old?.deliveredAt, old?.statusHistory], [null, null, []]);
  assert.equal(toSupportOrder({ code: "FD-1" }), null);
  assert.equal(toSupportOrder(null), null);
  assert.equal(toSupportOrder([]), null);
});
