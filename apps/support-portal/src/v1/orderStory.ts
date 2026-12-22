// Arma la línea de tiempo «Qué pasó» y el diagnóstico del pedido de un reporte, a partir del detalle
// que entrega orders-service. Sin React: se prueba con node --test (server/orderStory.test.ts).
import type { SupportOrder } from "../../server/flashdrop.ts";

export type Tone = "ok" | "info" | "warn" | "bad";
export interface StoryStep {
  at: string | null;
  tone: Tone;
  title: string;
  detail?: string;
}
export interface Diagnosis {
  tone: Tone;
  text: string;
}

/** Mismos códigos que CancellationReason de orders-service, con el texto que ve el ejecutivo. */
export const CANCEL_REASON: Record<string, string> = {
  NO_COURIER: "no se encontró un repartidor a tiempo",
  NO_STORE_RESPONSE: "el restaurante no respondió a tiempo",
  SIN_STOCK: "sin stock",
  LOCAL_CERRADO: "el restaurante estaba cerrado",
  ALTA_DEMANDA: "alta demanda en el restaurante",
  FUERA_COBERTURA: "fuera de la zona de despacho",
  OTRO: "otro motivo",
  // Sin sujeto: también lo puede anular soporte, y la lista y las métricas no traen quién fue.
  ANULADO_TRAS_RETIRO: "anulado después del retiro",
  CODIGO_AGOTADO: "no se pudo verificar el código de entrega (intentos agotados)",
  PAGO_VENCIDO: "venció el plazo para pagar",
};
const REFUND_REASON: Record<string, string> = {
  RECHAZO: "rechazo del restaurante",
  CANCELACION: "cancelación",
  VENCIMIENTO: "nadie atendió el pedido a tiempo",
  F17: "anulado después del retiro",
  F18: "código de entrega agotado",
  CLIENTE_AUSENTE: "cliente ausente",
};
const REFUND_STATUS: Record<string, string> = { PENDIENTE: "en proceso", HECHO: "hecho", FALLIDO: "falló" };
const ACTOR: Record<string, string> = {
  REPARTIDOR: "repartidor", DELIVERY: "repartidor", CLIENTE: "cliente", CLIENT: "cliente",
  RESTAURANTE: "restaurante", RESTAURANT: "restaurante", ADMIN: "administración", SOPORTE: "soporte", SYSTEM: "sistema", SISTEMA: "sistema",
};
const EVENT: Record<string, string> = {
  RELEASE: "liberó el pedido",
  CANCEL_AFTER_PICKUP: "anuló el pedido después de retirarlo",
};
/** Quién hizo la operación. Sin dato, es el repartidor: así eran todas antes de que soporte pudiera hacerlas. */
const EVENT_SUBJECT: Record<string, string> = { SOPORTE: "Soporte", ADMIN: "Administración", SYSTEM: "El sistema", SISTEMA: "El sistema" };
function eventTitle(type: string, role: string | null) {
  return EVENT[type] ? (EVENT_SUBJECT[role?.toUpperCase() ?? ""] ?? "El repartidor") + " " + EVENT[type] : "Operación de reparto " + type;
}
const IN_PROGRESS = ["Nuevo pedido", "Preparando", "Listo para retiro", "Retirado", "En camino"];

export const clp = (value: number | null) =>
  value === null ? "—" : new Intl.NumberFormat("es-CL", { style: "currency", currency: "CLP", maximumFractionDigits: 0 }).format(value);

/** Estados en el orden del flujo, con el color de su etiqueta. */
export const ORDER_STATUS_BADGE: Record<string, string> = {
  "Pendiente de pago": "amber", "Nuevo pedido": "", Preparando: "", "Listo para retiro": "", Retirado: "", "En camino": "", Entregado: "green", Cancelado: "red", Rechazado: "red",
};
export function cancelText(order: Pick<SupportOrder, "cancelReason" | "cancelReasonText">) {
  const reason = order.cancelReason ? CANCEL_REASON[order.cancelReason] ?? order.cancelReason.toLowerCase() : null;
  return [reason, order.cancelReasonText].filter(Boolean).join(": ") || null;
}
function actor(role: string | null) {
  return role ? ACTOR[role.toUpperCase()] ?? role.toLowerCase() : null;
}

/** Título de un cambio de estado del historial. */
function statusStep(order: SupportOrder, change: SupportOrder["statusHistory"][number]): StoryStep {
  const who = actor(change.actorRole);
  const finalStep = change.status === "Cancelado" || change.status === "Rechazado";
  const title =
    change.status === "Entregado" ? "Pedido entregado"
      : change.status === "Rechazado" ? "El restaurante rechazó el pedido"
        : change.status === "Cancelado" ? "Pedido cancelado"
          : change.status === "Preparando" && change.previousStatus === "Nuevo pedido" ? "El restaurante aceptó el pedido"
            : "Pasó a «" + change.status.toLowerCase() + "»";
  return {
    at: change.at,
    tone: change.status === "Entregado" ? "ok" : finalStep ? "bad" : "info",
    title,
    detail: [finalStep && cancelText(order) && "Motivo: " + cancelText(order), who && "Hecho por: " + who].filter(Boolean).join(" · ") || undefined,
  };
}

/** Pasos ordenados por hora. Los que no traen hora (estado actual) van al final. */
export function orderTimeline(order: SupportOrder): StoryStep[] {
  const steps: StoryStep[] = [
    { at: order.createdAt, tone: "info", title: "Pedido creado", detail: order.restaurantName ? "En " + order.restaurantName : undefined },
  ];
  // Con historial, cada cambio de estado sale de ahí. Los pedidos anteriores se arman con las fechas sueltas.
  const history = order.statusHistory.filter((change) => change.previousStatus !== null);
  for (const change of history) steps.push(statusStep(order, change));
  if (!history.length && order.acceptedAt) steps.push({ at: order.acceptedAt, tone: "ok", title: "El restaurante aceptó el pedido" });
  if (!history.length && order.deliveredAt) steps.push({ at: order.deliveredAt, tone: "ok", title: "Pedido entregado" });
  for (const event of order.deliveryEvents) {
    const failed = event.state === "FAILED";
    const pending = event.state === "PENDING";
    const who = actor(event.actorRole);
    const change = event.previousStatus && event.resultingStatus ? event.previousStatus + " → " + event.resultingStatus : null;
    steps.push({
      at: event.createdAt,
      tone: failed ? "bad" : pending ? "warn" : "info",
      title: eventTitle(event.type, event.actorRole) + (failed ? " (no se completó)" : pending ? " (en proceso)" : ""),
      detail: [event.reason && "Motivo: " + event.reason, who && "Hecho por: " + who, change].filter(Boolean).join(" · ") || undefined,
    });
  }
  if (order.cancelledAt && !history.some((change) => change.status === order.status)) {
    const rejected = order.status === "Rechazado";
    steps.push({
      at: order.cancelledAt,
      tone: "bad",
      title: rejected ? "El restaurante rechazó el pedido" : "Pedido cancelado",
      detail: cancelText(order) ? "Motivo: " + cancelText(order) : undefined,
    });
  }
  for (const refund of order.refunds) {
    steps.push({
      at: refund.createdAt,
      tone: refund.status === "FALLIDO" ? "bad" : refund.status === "HECHO" ? "ok" : "warn",
      title: "Reembolso " + (refund.type === "PARCIAL" ? "parcial" : "total") + " de " + clp(refund.amount) + ": " + (REFUND_STATUS[refund.status] ?? refund.status.toLowerCase()),
      detail: refund.reason ? "Por " + (REFUND_REASON[refund.reason] ?? refund.reason.toLowerCase()) : undefined,
    });
  }
  steps.sort((a, b) => (a.at && b.at ? Date.parse(a.at) - Date.parse(b.at) : a.at ? -1 : b.at ? 1 : 0));
  // El último cambio del historial ya dice el estado actual.
  if (history.at(-1)?.status === order.status) return steps;
  if (order.status === "Entregado") {
    if (!order.deliveredAt) steps.push({ at: null, tone: "ok", title: "Estado actual: entregado" });
  } else if (!order.cancelledAt) steps.push({ at: null, tone: "info", title: "Estado actual: " + order.status.toLowerCase() });
  return steps;
}

/** Una frase para que el ejecutivo entienda el caso sin leer toda la línea de tiempo. */
export function orderDiagnosis(order: SupportOrder, ticketCategory?: string): Diagnosis {
  const parts: string[] = [];
  let tone: Tone = "info";
  const refunded = order.refunds.filter((refund) => refund.status === "HECHO").reduce((sum, refund) => sum + (refund.amount ?? 0), 0);
  const failedRefund = order.refunds.some((refund) => refund.status === "FALLIDO");
  const pendingRefund = order.refunds.some((refund) => refund.status === "PENDIENTE");
  const failedOps = order.deliveryEvents.filter((event) => event.state === "FAILED");

  if (order.status === "Rechazado" || order.status === "Cancelado") {
    tone = "warn";
    parts.push((order.status === "Rechazado" ? "El restaurante rechazó el pedido" : "El pedido se canceló") + (cancelText(order) ? ": " + cancelText(order) : "") + ".");
  } else if (order.status === "Entregado") {
    tone = "ok";
    parts.push("El pedido figura como entregado.");
    if (ticketCategory === "PEDIDO_NO_LLEGA" || ticketCategory === "PEDIDO_INCORRECTO") {
      tone = "warn";
      parts.push("El cliente reporta un problema con la entrega: revisa con el repartidor antes de responder.");
    }
  } else if (order.status === "Pendiente de pago") {
    parts.push("El pago todavía no se confirma: el restaurante y los repartidores aún no ven el pedido.");
  } else if (IN_PROGRESS.includes(order.status)) {
    parts.push("El pedido sigue en curso (" + order.status.toLowerCase() + ").");
    if (!order.courierId && ["Listo para retiro", "Preparando", "Nuevo pedido"].includes(order.status)) parts.push("Todavía no tiene repartidor asignado.");
  } else {
    parts.push("Estado del pedido: " + order.status + ".");
  }
  if (failedOps.length) {
    tone = "bad";
    parts.push("Hubo " + (failedOps.length === 1 ? "una operación de reparto que falló" : failedOps.length + " operaciones de reparto que fallaron") + (failedOps[0].reason ? " (" + failedOps[0].reason + ")" : "") + ".");
  }
  if (failedRefund) {
    tone = "bad";
    parts.push("Un reembolso falló; el sistema lo reintenta solo. Si sigue fallando, escala a desarrollo.");
  } else if (pendingRefund) parts.push("Hay un reembolso en proceso.");
  if (refunded > 0) parts.push("Ya se devolvieron " + clp(refunded) + (order.total !== null && refunded >= order.total ? " (el total del pedido)." : "."));
  else if (order.cancelReason === "PAGO_VENCIDO") parts.push("El pago nunca se confirmó, así que no corresponde reembolso.");
  else if ((order.status === "Rechazado" || order.status === "Cancelado") && !order.refunds.length) {
    tone = tone === "bad" ? "bad" : "warn";
    parts.push("No aparece un reembolso registrado: revisa si el pedido alcanzó a pagarse.");
  }
  return { tone, text: parts.join(" ") };
}
