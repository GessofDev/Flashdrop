// Llamadas del portal a los servicios internos de FlashDrop (orders, delivery): clave interna, código de
// referencia, tiempo máximo y errores sin detalle técnico para el navegador.
import { ApiError, requireThat } from "./validation.ts";
import { currentRequestId, logWithReference } from "./request-context.ts";

export interface ServiceConfig {
  baseUrl: string;
  apiKey: string;
  timeoutMs?: number;
}
export interface CallOptions {
  method?: string;
  body?: unknown;
  /** Correo del ejecutivo que hace la acción (X-Support-Actor). */
  actor?: string;
  /** UUID de la operación: repetirla con la misma clave no la ejecuta dos veces. */
  idempotencyKey?: string;
}

/** Rechazo del servicio (400, 404, 409 o 429). El cuerpo queda en el servidor: quien llama elige qué mostrar. */
export class UpstreamRejection extends ApiError {
  payload: Record<string, unknown>;
  constructor(status: number, message: string, payload: Record<string, unknown>) {
    super(status, message);
    this.payload = payload;
  }
}

/** Lee la URL de un servicio del entorno. Sin URL o sin clave interna, esa sección queda desactivada. */
export function serviceConfigFromEnv(variable: string, env: NodeJS.ProcessEnv = process.env): ServiceConfig | null {
  const baseUrl = env[variable]?.trim();
  const apiKey = env.FLASHDROP_INTERNAL_API_KEY?.trim();
  if (!baseUrl || !apiKey) return null;
  requireThat(/^https?:\/\/[^\s]+$/.test(baseUrl), variable + " debe ser una URL http(s).");
  return { baseUrl: baseUrl.replace(/\/+$/, ""), apiKey, timeoutMs: Number(env.FLASHDROP_TIMEOUT_MS) || 8000 };
}

export function createServiceCall(config: ServiceConfig) {
  return async function call<T>(path: string, { method = "GET", body, actor, idempotencyKey }: CallOptions = {}): Promise<T> {
    let response: Response;
    const requestId = currentRequestId();
    const where = method + " " + path.split("?")[0];
    try {
      response = await fetch(config.baseUrl + path, {
        method,
        headers: {
          Accept: "application/json",
          "X-Internal-Api-Key": config.apiKey,
          ...(body === undefined ? {} : { "Content-Type": "application/json" }),
          ...(actor ? { "X-Support-Actor": actor } : {}),
          ...(idempotencyKey ? { "Idempotency-Key": idempotencyKey } : {}),
          // orders lee X-Request-Id; auth, catalog y delivery (shared-observability) leen X-Trace-Id.
          ...(requestId ? { "X-Request-Id": requestId, "X-Trace-Id": requestId } : {}),
        },
        body: body === undefined ? undefined : JSON.stringify(body),
        signal: AbortSignal.timeout(config.timeoutMs ?? 8000),
      });
    } catch (cause) {
      logWithReference("FlashDrop " + where + " sin respuesta: " + (cause as Error).message);
      throw new ApiError(502, "FlashDrop no responde. Intenta de nuevo en unos segundos.");
    }
    const payload = (await response.json().catch(() => null)) as Record<string, unknown> | null;
    if (!response.ok) {
      // El detalle va solo al log del portal; al navegador le llega un mensaje genérico y el código de referencia.
      if (response.status >= 500 || response.status === 401 || response.status === 403)
        logWithReference("FlashDrop " + where + " respondió " + response.status + ": " + String(payload?.message ?? "sin detalle").slice(0, 300));
      // 401/403: la clave interna no coincide; no se reenvía al agente como error suyo.
      if (response.status === 401 || response.status === 403)
        throw new ApiError(502, "El portal no está autorizado en FlashDrop. Revisa la clave interna.");
      if ([400, 404, 409, 429].includes(response.status))
        throw new UpstreamRejection(response.status, typeof payload?.message === "string" && payload.message ? payload.message : "FlashDrop rechazó la operación.", payload ?? {});
      throw new ApiError(502, "FlashDrop no pudo completar la operación.");
    }
    return payload as T;
  };
}
