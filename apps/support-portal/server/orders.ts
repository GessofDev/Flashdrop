// Buscador de pedidos para soporte (orders-service, GET /api/internal/support/orders).
// Se copia solo lo que el portal muestra: si orders agrega campos, no pasan al navegador.
import { ApiError, requireThat } from "./validation.ts";
import { int, money, str } from "./flashdrop.ts";
import { createServiceCall, UpstreamRejection, type ServiceConfig } from "./upstream.ts";
import { parseSearch } from "./support-actions.ts";
import { parseDayRange } from "./audit.ts";
import { logWithReference } from "./request-context.ts";

const PATH = "/api/internal/support/orders";
export const ORDER_PAGE_SIZE = 20;
/** Los mismos textos que orders devuelve en el detalle. */
export const ORDER_STATUSES = ["Pendiente de pago", "Nuevo pedido", "Preparando", "Listo para retiro", "Retirado", "En camino", "Entregado", "Cancelado", "Rechazado"] as const;

export interface OrderSummary {
  id: number;
  code: string;
  status: string;
  createdAt: string;
  restaurantId: number | null;
  restaurantName: string | null;
  clientName: string | null;
  commune: string | null;
  courierId: number | null;
  total: number | null;
  cancelReason: string | null;
  cancelReasonText: string | null;
}
export interface OrderPage {
  items: OrderSummary[];
  page: number;
  totalPages: number;
  total: number;
}
export interface OrderFilter {
  q: string;
  status: string;
  restaurantId: number | null;
  courierId: number | null;
  /** Instantes en milisegundos sobre la fecha de creación: `from` se incluye y `to` se excluye. */
  from: number | null;
  to: number | null;
}

export function toOrderSummary(value: unknown): OrderSummary | null {
  const raw = value as Record<string, unknown> | null;
  if (!raw || typeof raw !== "object") return null;
  const id = int(raw.id), code = str(raw.code), status = str(raw.status), createdAt = str(raw.createdAt);
  if (id === null || !code || !status || !createdAt) return null;
  return {
    id, code, status, createdAt, restaurantId: int(raw.restaurantId), restaurantName: str(raw.restaurantName), clientName: str(raw.clientName), commune: str(raw.commune),
    courierId: int(raw.courierId), total: money(raw.total), cancelReason: str(raw.cancelReason), cancelReasonText: str(raw.cancelReasonText),
  };
}

/** Mismas reglas que orders: «FD-41» o «41» busca por código; otro texto de 2 a 60 caracteres, por nombre del cliente. */
export function parseOrderSearch(query: Record<string, unknown>): { filter: OrderFilter; page: number } {
  const { q, page } = parseSearch(query, 60);
  const code = /^(?:fd-?)?(\d+)$/i.exec(q);
  requireThat(!q || code || q.length >= 2, "Escribe el código del pedido o al menos 2 letras del nombre del cliente.");
  const status = query.status ?? "";
  requireThat(status === "" || (ORDER_STATUSES as readonly unknown[]).includes(status), "Estado inválido.");
  const id = (key: string) => {
    const value = query[key];
    if (value === undefined || value === "") return null;
    requireThat(typeof value === "string" && /^\d{1,15}$/.test(value) && Number(value) > 0, "Filtro inválido.");
    return Number(value);
  };
  return {
    filter: { q: code ? "FD-" + code[1] : q, status: status as string, restaurantId: id("restaurantId"), courierId: id("courierId"), ...parseDayRange(query.from, query.to) },
    page,
  };
}

export function createOrderSearch(config: ServiceConfig) {
  const call = createServiceCall(config);
  function explain(error: unknown): never {
    if (!(error instanceof UpstreamRejection)) throw error;
    logWithReference("orders rechazó la búsqueda (" + error.status + "): " + error.message.slice(0, 300));
    // Una búsqueda sin resultados responde una lista vacía: un 404 es que esa versión de orders no trae el buscador.
    if (error.status === 404) throw new ApiError(503, "El buscador de pedidos todavía no está disponible en FlashDrop.");
    throw new ApiError(error.status, error.status === 429 ? "Demasiadas solicitudes. Espera unos segundos." : "FlashDrop no aceptó los filtros. Revisa la búsqueda.");
  }
  return async function search(filter: OrderFilter, page: number): Promise<OrderPage> {
    const query = new URLSearchParams({ page: String(page), size: String(ORDER_PAGE_SIZE) });
    if (filter.q) query.set("q", filter.q);
    if (filter.status) query.set("status", filter.status);
    if (filter.restaurantId !== null) query.set("restaurantId", String(filter.restaurantId));
    if (filter.courierId !== null) query.set("courierId", String(filter.courierId));
    if (filter.from !== null) query.set("from", new Date(filter.from).toISOString());
    if (filter.to !== null) query.set("to", new Date(filter.to).toISOString());
    const data = await call<Record<string, unknown> | null>(PATH + "?" + query.toString()).catch(explain);
    const items = Array.isArray(data?.items) ? data.items.map(toOrderSummary) : null;
    if (!items || items.includes(null)) logWithReference("orders devolvió una lista de pedidos con formato inesperado.");
    requireThat(items && !items.includes(null), "Respuesta de FlashDrop inválida.", 502);
    return { items: items as OrderSummary[], page, totalPages: int(data?.totalPages) ?? 0, total: int(data?.totalElements) ?? items.length };
  };
}
