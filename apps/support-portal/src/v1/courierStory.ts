// Textos de la ficha del repartidor. Sin React: se prueba con node --test (server/couriers.test.ts).
import type { Tone } from "./orderStory.ts";

const ACTIONS: Record<string, { text: string; tone: Tone }> = {
  repartidor_bloqueado: { text: "Bloqueado", tone: "bad" },
  repartidor_desbloqueado: { text: "Desbloqueado", tone: "ok" },
  liberacion_reintentada: { text: "Pedido liberado al reintentar", tone: "ok" },
  liberacion_sin_confirmar: { text: "Intento de liberar el pedido sin confirmar", tone: "warn" },
  bloqueo_sin_confirmar: { text: "Intento de bloqueo sin confirmar", tone: "warn" },
  desbloqueo_sin_confirmar: { text: "Intento de desbloqueo sin confirmar", tone: "warn" },
};
export function courierActionLabel(action: string) {
  return ACTIONS[action] ?? { text: action.replaceAll("_", " "), tone: "info" as Tone };
}

/** delivery incluye también los rechazos del restaurante: no son una falla del repartidor y se dice claro. */
export function failedLabel(status: string | null) {
  if (status?.toLowerCase() === "rechazado") return "Lo rechazó el restaurante (no es falla del repartidor)";
  if (status?.toLowerCase() === "cancelado") return "Cancelado";
  return status ?? "Sin estado";
}

/** Bloqueado y con un pedido todavía asignado: alguien tiene que resolverlo. null si no hay nada pendiente. */
export function pendingOrderWarning(courier: { blocked: boolean; orderId: number | null }) {
  if (!courier.blocked || !courier.orderId) return null;
  return "Está bloqueado, pero el pedido FD-" + courier.orderId + " sigue asignado a su nombre y no podrá entregarlo. Abre el pedido para ver su estado y resuélvelo.";
}

/** Qué pasa con el pedido en curso si se bloquea ahora. `status` es el de orders; null si no se pudo consultar. */
export function orderRisk(orderId: number, status: string | null) {
  const order = "FD-" + orderId;
  if (status === "Retirado" || status === "En camino")
    return "Ya retiró el pedido " + order + ". Si lo bloqueas, no podrá entregarlo ni anularlo desde su app: el pedido queda trabado hasta que una cuenta con rol Soporte lo anule. Si no es urgente, espera a que lo entregue.";
  if (status === null)
    return "Tiene el pedido " + order + " en curso y no pudimos consultar su estado. Si ya lo retiró, al bloquearlo el pedido quedaría trabado.";
  return "Tiene el pedido " + order + " en curso (" + status.toLowerCase() + "). Al bloquearlo se libera para que lo tome otro repartidor.";
}
