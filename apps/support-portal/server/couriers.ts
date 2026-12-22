// Repartidores para soporte (delivery-service, /api/internal/support/delivery-persons): buscar, ver la ficha,
// bloquear y desbloquear. Se copia solo lo que el portal muestra: si delivery agrega campos, no pasan al navegador.
import { ApiError, requireThat } from "./validation.ts";
import { int, list, str } from "./flashdrop.ts";
import { createServiceCall, UpstreamRejection, type ServiceConfig } from "./upstream.ts";
import { parseSearch, SupportConflict } from "./support-actions.ts";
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

/** Mismas reglas que delivery: un número busca por id; un texto de 2 a 60 caracteres, por nombre. */
export function parseCourierSearch(query: Record<string, unknown>) {
  const search = parseSearch(query, 60);
  requireThat(!search.q || /^\d+$/.test(search.q) || search.q.length >= 2, "Escribe al menos 2 letras del nombre o el número de id.");
  return search;
}
export function parseForce(value: unknown) {
  requireThat(value === undefined || typeof value === "boolean", "Datos de la acción inválidos.");
  return value === true;
}

export function createCourierClient(config: ServiceConfig) {
  const call = createServiceCall(config);
  /** Los mensajes de delivery vienen en inglés y con nombres técnicos: acá se traducen para el ejecutivo. */
  function explain(error: unknown): never {
    if (!(error instanceof UpstreamRejection)) throw error;
    if (error.status === 404) throw new ApiError(404, "No existe un repartidor con ese id.");
    if (error.status === 409) {
      const orderId = int(error.payload.orderId);
      if (orderId !== null) throw new SupportConflict("El repartidor tiene un pedido en curso (FD-" + orderId + ").", { conflict: "active_order", orderId });
      const current = toCourierSummary(error.payload.currentState);
      if (current) throw new SupportConflict(current.blocked ? "El repartidor ya estaba bloqueado." : "El repartidor ya estaba activo.", { conflict: "state" });
      throw new SupportConflict("No se bloqueó: el pedido en curso cambió de estado o ya fue retirado del local. Revisa el pedido e inténtalo de nuevo.", { conflict: "order_moved" });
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
    /**
     * Con `force`, delivery bloquea primero y después pide a orders liberar el pedido. Si esa segunda parte falla,
     * el error no dice que el bloqueo sí quedó: se vuelve a leer la ficha para no informar algo falso.
     * Solo cuenta si el bloqueo vigente es de esta solicitud (mismo autor y motivo): otra persona pudo bloquearlo
     * a la vez. El status no alcanza para saberlo, porque delivery reenvía el de orders. `retry` es para un
     * repartidor que ya estaba bloqueado, donde solo se reintenta la liberación.
     */
    async block(id: number, actor: string, key: string, reason: string, force: boolean, retry = false): Promise<{ courier: Courier; releaseFailed: boolean }> {
      try {
        return { courier: read(await call<unknown>(PATH + "/" + id + "/block", { method: "POST", body: { reason, force }, actor, idempotencyKey: key }).catch(explain)), releaseFailed: false };
      } catch (error) {
        if (!force || (error instanceof SupportConflict && error.data.conflict === "state")) throw error;
        const current = await this.get(id).catch(() => null);
        if (!current?.blocked || current.orderId === null) throw error;
        const own = current.block?.actor?.toLowerCase() === actor.toLowerCase() && current.block.reason === reason;
        if (!retry && !own) {
          // La ficha existe: ese 404 es del pedido en orders, no del repartidor.
          if (error instanceof ApiError && error.status === 404) throw new SupportConflict("El repartidor ya estaba bloqueado.", { conflict: "state" });
          throw error;
        }
        logWithReference("delivery bloqueó al repartidor " + id + " pero no pudo liberar el pedido " + current.orderId + ": " + (error as Error).message.slice(0, 200));
        return { courier: current, releaseFailed: true };
      }
    },
    async unblock(id: number, actor: string, key: string, reason: string) {
      return read(await call<unknown>(PATH + "/" + id + "/unblock", { method: "POST", body: { reason }, actor, idempotencyKey: key }).catch(explain));
    },
  };
}
