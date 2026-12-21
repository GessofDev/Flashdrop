// Acciones de soporte sobre la app (bloquear, pausar…): validación común y auditoría sin duplicados.
import { createHash } from "node:crypto";
import type { Store } from "./database.ts";
import type { User } from "../src/v1/model.ts";
import { ApiError, requireThat } from "./validation.ts";
import { supportText } from "./flashdrop.ts";
import { currentRequestId } from "./request-context.ts";

/** Conflicto que la vista sabe explicar: `data` viaja al navegador junto al mensaje. */
export class SupportConflict extends ApiError {
  data: { conflict: string; orderId?: number };
  constructor(message: string, data: SupportConflict["data"]) {
    super(409, message);
    this.data = data;
  }
}

export function parseEntityId(raw: string, label: string) {
  const id = Number(raw);
  requireThat(/^\d+$/.test(raw) && Number.isSafeInteger(id) && id > 0, label + " inválido.", 404);
  return id;
}
export function parseOperationKey(key: string | undefined) {
  requireThat(key && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(key), "Falta la clave de la operación. Actualiza la página.");
  return key.toLowerCase();
}
export const parseReason = (value: unknown) => supportText(value, "Motivo (10 a 500 caracteres)", 10, 500);
/** Texto de búsqueda y número de página, comunes a repartidores y restaurantes. */
export function parseSearch(query: Record<string, unknown>, max: number) {
  requireThat(query.q === undefined || typeof query.q === "string", "Búsqueda inválida.");
  const q = typeof query.q === "string" ? query.q.trim() : "";
  requireThat(!/[<>\u0000-\u001F\u007F]/.test(q), "La búsqueda no puede llevar < > ni caracteres de control.");
  requireThat(q.length <= max, "Escribe como máximo " + max + " caracteres.");
  const page = query.page === undefined ? 0 : Number(query.page);
  requireThat(Number.isInteger(page) && page >= 0 && page <= 100_000, "Página inválida.");
  return { q, page };
}

export interface AuditedAction<T> {
  actor: User;
  key: string;
  entity: string;
  /** Contenido de la operación: la misma clave con otro contenido se rechaza. */
  content: unknown;
  done: string;
  unconfirmed: string;
  reason: string;
  /** Lo que se guarda en la auditoría si sale bien; por defecto, el motivo. Puede depender del resultado. */
  detail?: string | (() => string);
  run: () => Promise<T>;
}

export function createAuditedRunner(store: Store) {
  return async function runAudited<T>(action: AuditedAction<T>): Promise<T> {
    const hash = createHash("sha256").update(JSON.stringify([action.entity, action.done, action.content])).digest("hex");
    /** true si esta misma operación ya quedó registrada: reintentar no debe duplicar la auditoría. */
    const recorded = (state: string) => {
      const row = store.db.prepare("SELECT digest FROM commands WHERE id=? AND user_id=?").get(action.key + state, action.actor.id) as { digest: string } | undefined;
      requireThat(!row || row.digest === hash, "La clave ya corresponde a otra operación.", 409);
      return Boolean(row);
    };
    const record = (state: string, name: string, detail: string) =>
      store.transaction(() => {
        if (recorded(state)) return;
        store.db.prepare("INSERT INTO commands VALUES (?,?,?,?)").run(action.key + state, action.actor.id, hash, JSON.stringify({ ok: true, entity: action.entity }));
        store.audit(action.actor.name, name, action.entity, detail);
      });
    const UNCONFIRMED = ":sin-confirmar";
    recorded("");
    recorded(UNCONFIRMED);
    try {
      const result = await action.run();
      record("", action.done, (typeof action.detail === "function" ? action.detail() : action.detail) ?? action.reason);
      return result;
    } catch (error) {
      // Sin respuesta no se sabe si FlashDrop alcanzó a aplicarlo: queda en la auditoría con el código para revisarlo.
      if (((error as { status?: number }).status ?? 500) >= 500)
        record(UNCONFIRMED, action.unconfirmed, action.reason + " · FlashDrop no confirmó el resultado (código " + (currentRequestId() ?? "sin código") + ")");
      throw error;
    }
  };
}
