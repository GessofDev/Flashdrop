// Restaurantes para soporte (catalog-service, /api/internal/support/restaurants): buscar, ver la ficha,
// pausar y reanudar. Se copia solo lo que el portal muestra: si catalog agrega campos, no pasan al navegador.
import { ApiError, requireThat } from "./validation.ts";
import { int, list, str } from "./flashdrop.ts";
import { createServiceCall, UpstreamRejection, type ServiceConfig } from "./upstream.ts";
import { SupportConflict } from "./support-actions.ts";
import { logWithReference } from "./request-context.ts";

const PATH = "/api/internal/support/restaurants";
export const RESTAURANT_PAGE_SIZE = 20;
export const PAUSE_DURATIONS = ["ONE_HOUR", "UNTIL_CLOSE", "INDEFINITE"] as const;
export type PauseDuration = (typeof PAUSE_DURATIONS)[number];
const STATUSES = ["ABIERTO", "CERRADO", "PAUSADO"] as const;

export interface RestaurantSummary {
  id: number;
  name: string;
  address: string | null;
  status: (typeof STATUSES)[number];
  /** null con estado PAUSADO: la pausa no tiene plazo. */
  pausedUntil: string | null;
  pauseReason: string | null;
}
export interface Restaurant extends RestaurantSummary {
  /** `day` es ISO: 1 lunes, 7 domingo. */
  hours: { day: number; opensAt: string; closesAt: string }[];
  history: { id: number; action: "PAUSE" | "RESUME"; actor: string | null; at: string | null; reason: string | null; duration: PauseDuration | null; pausedUntil: string | null }[];
}
export interface RestaurantPage {
  items: RestaurantSummary[];
  page: number;
  totalPages: number;
  total: number;
}

export function toRestaurantSummary(value: unknown): RestaurantSummary | null {
  const raw = value as Record<string, unknown> | null;
  if (!raw || typeof raw !== "object") return null;
  const id = int(raw.id), status = STATUSES.find((item) => item === raw.status);
  if (id === null || !status) return null;
  return { id, name: str(raw.name)?.trim() || "Restaurante " + id, address: str(raw.address), status, pausedUntil: str(raw.pausedUntil), pauseReason: str(raw.pauseReason) };
}
export function toRestaurant(value: unknown): Restaurant | null {
  const summary = toRestaurantSummary(value);
  if (!summary) return null;
  const raw = value as Record<string, unknown>;
  return {
    ...summary,
    hours: list(raw.hours, 50)
      .map((item: Record<string, unknown>) => ({ day: int(item?.day), opensAt: str(item?.opensAt), closesAt: str(item?.closesAt) }))
      .filter((item): item is Restaurant["hours"][number] => item.day !== null && item.day >= 1 && item.day <= 7 && Boolean(item.opensAt && item.closesAt)),
    history: list(raw.pauseHistory, 200)
      .filter((item: Record<string, unknown>) => int(item?.id) !== null && (item.action === "PAUSE" || item.action === "RESUME"))
      .map((item: Record<string, unknown>) => ({
        id: int(item.id)!, action: item.action as "PAUSE" | "RESUME", actor: str(item.actor), at: str(item.occurredAt), reason: str(item.reason),
        duration: PAUSE_DURATIONS.find((duration) => duration === item.duration) ?? null, pausedUntil: str(item.pausedUntil),
      }))
      .sort((a, b) => b.id - a.id)
      .slice(0, 50),
  };
}
export function parseDuration(value: unknown): PauseDuration {
  const duration = PAUSE_DURATIONS.find((item) => item === value);
  requireThat(duration, "Elige por cuánto tiempo se pausa.");
  return duration;
}

export function createRestaurantClient(config: ServiceConfig) {
  const call = createServiceCall(config);
  function explain(error: unknown, action?: "pause" | "resume", duration?: PauseDuration): never {
    if (!(error instanceof UpstreamRejection)) throw error;
    if (error.status === 404) throw new ApiError(404, "No existe un restaurante con ese id.");
    if (error.status === 409) {
      const status = toRestaurantSummary(error.payload.currentState)?.status;
      if (action === "pause" && status === "PAUSADO") throw new SupportConflict("El restaurante ya estaba pausado.", { conflict: "state" });
      if (action === "resume" && status && status !== "PAUSADO") throw new SupportConflict("El restaurante no tenía una pausa vigente.", { conflict: "state" });
      throw new SupportConflict("El restaurante cambió mientras tanto. Revisa la ficha e inténtalo de nuevo.", { conflict: "state" });
    }
    logWithReference("catalog rechazó la operación (" + error.status + "): " + error.message.slice(0, 300));
    // El resto de los datos ya se validó aquí: catalog solo rechaza esta duración si no encuentra un cierre próximo.
    if (error.status === 400 && duration === "UNTIL_CLOSE")
      throw new ApiError(400, "Este restaurante no tiene un cierre próximo en su horario. Elige una hora o sin plazo.");
    throw new ApiError(error.status, error.status === 429 ? "Demasiadas solicitudes. Espera unos segundos." : "FlashDrop no aceptó los datos. Revisa la búsqueda o el motivo.");
  }
  function read(raw: unknown) {
    const restaurant = toRestaurant(raw);
    if (!restaurant) logWithReference("catalog devolvió una ficha de restaurante con formato inesperado.");
    requireThat(restaurant, "Respuesta de FlashDrop inválida.", 502);
    return restaurant;
  }
  return {
    async search(q: string, page: number): Promise<RestaurantPage> {
      const query = new URLSearchParams({ page: String(page), size: String(RESTAURANT_PAGE_SIZE) });
      if (q) query.set("q", q);
      const data = await call<Record<string, unknown> | null>(PATH + "?" + query.toString()).catch((error) => explain(error));
      const items = Array.isArray(data?.items) ? data.items.map(toRestaurantSummary) : null;
      if (!items || items.includes(null)) logWithReference("catalog devolvió una lista de restaurantes con formato inesperado.");
      requireThat(items && !items.includes(null), "Respuesta de FlashDrop inválida.", 502);
      return { items: items as RestaurantSummary[], page, totalPages: int(data?.totalPages) ?? 0, total: int(data?.totalElements) ?? items.length };
    },
    async get(id: number) {
      return read(await call<unknown>(PATH + "/" + id).catch((error) => explain(error)));
    },
    async pause(id: number, actor: string, key: string, reason: string, duration: PauseDuration) {
      return read(await call<unknown>(PATH + "/" + id + "/pause", { method: "POST", body: { reason, duration }, actor, idempotencyKey: key }).catch((error) => explain(error, "pause", duration)));
    },
    async resume(id: number, actor: string, key: string, reason: string) {
      return read(await call<unknown>(PATH + "/" + id + "/resume", { method: "POST", body: { reason }, actor, idempotencyKey: key }).catch((error) => explain(error, "resume")));
    },
  };
}
