// Repartidores para soporte (delivery-service, /api/internal/support/delivery-persons): buscar, ver la ficha,
// bloquear y desbloquear. Se copia solo lo que el portal muestra: si delivery agrega campos, no pasan al navegador.
import { ApiError, requireThat } from "./validation.ts";
import { int, list, str, supportText } from "./flashdrop.ts";
import { createServiceCall, UpstreamRejection, type ServiceConfig } from "./upstream.ts";
import { logWithReference } from "./request-context.ts";

const PATH = "/api/internal/support/delivery-persons";
export const COURIER_PAGE_SIZE = 20;

export interface CourierSummary {
  id: number;
  userId: string | null;
  name: string | null;
  blocked: boolean;
  delivered30d: number;
  cancelled7d: number;
  /** Pedido que tiene en curso, si hay. */
  orderId: number | null;
}
export interface Courier extends CourierSummary {
  block: { reason: string | null; at: string | null; actor: string | null } | null;
  /** Últimas rutas que no terminaron. `status` es el estado final de la ruta: el motivo detallado vive en orders. */
  failed: { orderId: number; at: string | null; status: string | null }[];
}
export interface CourierPage {
  items: CourierSummary[];
  page: number;
  totalPages: number;
  total: number;
}
export interface CourierHistoryItem {
  id: string;
  at: number;
  actor: string;
  action: string;
  reason: string;
}

/** Conflicto que la vista sabe explicar: ya estaba en ese estado, o tiene un pedido en curso. */
export class CourierConflict extends ApiError {
  data: { conflict: "state" | "active_order" | "order_moved"; orderId?: number };
  constructor(message: string, data: CourierConflict["data"]) {
    super(409, message);
    this.data = data;
  }
}

/** delivery responde { success, message, data }. */
const unwrap = (value: unknown) => (value as { data?: unknown } | null)?.data;

export function toCourierSummary(value: unknown): CourierSummary | null {
  const raw = value as Record<string, unknown> | null;
  if (!raw || typeof raw !== "object") return null;
  const id = int(raw.id);
  // Un estado desconocido no se muestra como activo: sería un dato falso sobre alguien quizás bloqueado.
  if (id === null || (raw.estado !== "ACTIVO" && raw.estado !== "BLOQUEADO")) return null;
  return {
    id, userId: str(raw.userId), name: str(raw.nombre)?.trim() || null, blocked: raw.estado === "BLOQUEADO",
    delivered30d: int(raw.entregas30d) ?? 0, cancelled7d: int(raw.cancelaciones7d) ?? 0, orderId: int(raw.orderId),
  };
}

export function toCourier(value: unknown): Courier | null {
  const summary = toCourierSummary(value);
  if (!summary) return null;
  const raw = value as Record<string, unknown>;
  const block = raw.activeBlock as Record<string, unknown> | null | undefined;
  return {
    ...summary,
    block: summary.blocked && block ? { reason: str(block.reason), at: str(block.blockedAt), actor: str(block.actor) } : null,
    failed: list(raw.recentFailedDeliveries, 10)
      .map((item: Record<string, unknown>) => ({ orderId: int(item?.orderId), at: str(item?.fecha), status: str(item?.motivo) }))
      .filter((item): item is Courier["failed"][number] => item.orderId !== null),
  };
}

export function parseCourierId(raw: string) {
  const id = Number(raw);
  requireThat(/^\d+$/.test(raw) && Number.isSafeInteger(id) && id > 0, "Repartidor inválido.", 404);
  return id;
}
/** Mismas reglas que delivery: un número busca por id; un texto de 2 a 60 caracteres, por nombre. */
export function parseCourierSearch(query: Record<string, unknown>) {
  const q = typeof query.q === "string" ? query.q.trim() : "";
  requireThat(query.q === undefined || typeof query.q === "string", "Búsqueda inválida.");
  requireThat(!/[\u0000-\u001F\u007F]/.test(q), "La búsqueda no puede llevar caracteres de control.");
  requireThat(!q || q.length <= 60, "Escribe como máximo 60 caracteres.");
  requireThat(!q || /^\d+$/.test(q) || q.length >= 2, "Escribe al menos 2 letras del nombre o el número de id.");
  const page = query.page === undefined ? 0 : Number(query.page);
  requireThat(Number.isInteger(page) && page >= 0 && page <= 100_000, "Página inválida.");
  return { q, page };
}
export function parseCourierAction(body: Record<string, unknown>, key: string | undefined) {
  requireThat(key && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(key), "Falta la clave de la operación. Actualiza la página.");
  requireThat(body.force === undefined || typeof body.force === "boolean", "Datos de la acción inválidos.");
  return { key: key.toLowerCase(), reason: supportText(body.reason, "Motivo (10 a 500 caracteres)", 10, 500), force: body.force === true };
}

export function createCourierClient(config: ServiceConfig) {
  const call = createServiceCall(config);
  /** Los mensajes de delivery vienen en inglés y con nombres técnicos: acá se traducen para el ejecutivo. */
  function explain(error: unknown): never {
    if (!(error instanceof UpstreamRejection)) throw error;
    if (error.status === 404) throw new ApiError(404, "No existe un repartidor con ese id.");
    if (error.status === 409) {
      const orderId = int(error.payload.orderId);
      if (orderId !== null) throw new CourierConflict("El repartidor tiene un pedido en curso (FD-" + orderId + ").", { conflict: "active_order", orderId });
      const current = toCourierSummary(error.payload.currentState);
      if (current) throw new CourierConflict(current.blocked ? "El repartidor ya estaba bloqueado." : "El repartidor ya estaba activo.", { conflict: "state" });
      throw new CourierConflict("No se bloqueó: el pedido en curso cambió de estado o ya fue retirado del local. Revisa el pedido e inténtalo de nuevo.", { conflict: "order_moved" });
    }
    logWithReference("delivery rechazó la operación (" + error.status + "): " + error.message.slice(0, 300));
    throw new ApiError(error.status, error.status === 429 ? "Demasiadas solicitudes. Espera unos segundos." : "FlashDrop no aceptó los datos. Revisa la búsqueda o el motivo.");
  }
  function read(raw: unknown) {
    const courier = toCourier(unwrap(raw));
    if (!courier) logWithReference("delivery devolvió una ficha de repartidor con formato inesperado.");
    requireThat(courier, "Respuesta de FlashDrop inválida.", 502);
    return courier;
  }
  return {
    async search(q: string, page: number): Promise<CourierPage> {
      const query = new URLSearchParams({ page: String(page), size: String(COURIER_PAGE_SIZE) });
      if (q) query.set("q", q);
      const data = unwrap(await call<unknown>(PATH + "?" + query.toString()).catch(explain)) as Record<string, unknown> | undefined;
      const items = Array.isArray(data?.items) ? data.items.map(toCourierSummary) : null;
      if (!items || items.includes(null)) logWithReference("delivery devolvió una lista de repartidores con formato inesperado.");
      requireThat(items && !items.includes(null), "Respuesta de FlashDrop inválida.", 502);
      return { items: items as CourierSummary[], page, totalPages: int(data?.totalPages) ?? 0, total: int(data?.totalElements) ?? items.length };
    },
    async get(id: number) {
      return read(await call<unknown>(PATH + "/" + id).catch(explain));
    },
    async block(id: number, actor: string, key: string, reason: string, force: boolean) {
      return read(await call<unknown>(PATH + "/" + id + "/block", { method: "POST", body: { reason, force }, actor, idempotencyKey: key }).catch(explain));
    },
    async unblock(id: number, actor: string, key: string, reason: string) {
      return read(await call<unknown>(PATH + "/" + id + "/unblock", { method: "POST", body: { reason }, actor, idempotencyKey: key }).catch(explain));
    },
  };
}
