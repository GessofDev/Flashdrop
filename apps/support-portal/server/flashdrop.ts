// Conector con los reportes que la app crea en orders-service (/api/internal/support).
// La clave interna vive solo en este servidor: el navegador nunca la ve.
import type { DatabaseSync } from "node:sqlite";
import { requireThat, text } from "./validation.ts";
import { logWithReference } from "./request-context.ts";
import { createServiceCall, serviceConfigFromEnv, type ServiceConfig } from "./upstream.ts";

export const TICKET_STATUSES = ["ABIERTO", "EN_ATENCION", "ESPERANDO_USUARIO", "RESUELTO", "CERRADO"] as const;
export const TICKET_PRIORITIES = ["ALTA", "MEDIA", "BAJA"] as const;
export type TicketStatus = (typeof TICKET_STATUSES)[number];
export type TicketPriority = (typeof TICKET_PRIORITIES)[number];

export interface AppTicketMessage {
  id: number;
  authorType: "USUARIO" | "SOPORTE";
  author: string | null;
  body: string;
  createdAt: string;
}
export interface AppTicket {
  id: number;
  code: string;
  orderId: number | null;
  orderCode: string | null;
  orderStatus: string | null;
  reporterUserId: number;
  reporterRole: string;
  category: string;
  status: TicketStatus;
  priority: TicketPriority;
  immediateRisk: boolean;
  assignedTo: string | null;
  description: string;
  resolutionSummary: string | null;
  createdAt: string;
  updatedAt: string;
  lastUserMessageAt: string | null;
  lastSupportMessageAt: string | null;
  resolvedAt: string | null;
  closedAt: string | null;
  version: number;
  messages: AppTicketMessage[];
}
export interface SupportOrder {
  id: number; code: string; status: string; receptionMode: string | null;
  createdAt: string; acceptedAt: string | null; cancelledAt: string | null;
  cancelReason: string | null; cancelReasonText: string | null;
  address: string | null; commune: string | null;
  restaurantId: number | null; restaurantName: string | null;
  clientId: number | null; clientName: string | null; courierId: number | null;
  subtotal: number | null; deliveryFee: number | null; total: number | null;
  items: { name: string; quantity: number; unitPrice: number | null; lineTotal: number | null }[];
  deliveryEvents: {
    type: string; state: string; actorRole: string | null; reason: string | null;
    previousStatus: string | null; resultingStatus: string | null; createdAt: string | null;
  }[];
  refunds: { type: string; amount: number | null; reason: string | null; status: string; createdAt: string | null }[];
  /** Texto que entrega orders, por ejemplo «Tarjeta». */
  paymentMethod: string | null;
  deliveredAt: string | null;
  /** Cada cambio de estado, del más antiguo al más nuevo. Llega vacío en los pedidos anteriores a este cambio. */
  statusHistory: { previousStatus: string | null; status: string; at: string; actorRole: string | null }[];
}
interface SyncPage {
  tickets: AppTicket[];
  nextSince: string | null;
  nextAfterId: number;
}
export interface FlashdropConfig extends ServiceConfig {
  pageSize?: number;
}
export interface TicketChange {
  version: number;
  status?: TicketStatus;
  priority?: TicketPriority;
  assignedTo?: string;
  resolutionSummary?: string;
}

/** Lee la configuración del entorno. Sin URL o sin clave, el portal funciona sin la app. */
export function flashdropConfigFromEnv(env: NodeJS.ProcessEnv = process.env): FlashdropConfig | null {
  return serviceConfigFromEnv("FLASHDROP_ORDERS_URL", env);
}

function isTicket(value: unknown): value is AppTicket {
  const item = value as AppTicket;
  return (
    !!item &&
    Number.isInteger(item.id) &&
    Number.isInteger(item.version) &&
    typeof item.code === "string" &&
    (TICKET_STATUSES as readonly string[]).includes(item.status) &&
    typeof item.updatedAt === "string" &&
    Array.isArray(item.messages)
  );
}

export function createFlashdropClient(config: FlashdropConfig) {
  const call = createServiceCall(config);
  const ticketPath = (id: number) => "/api/internal/support/tickets/" + encodeURIComponent(String(id));
  return {
    async sync(since: string | null, afterId: number, limit: number): Promise<SyncPage> {
      const query = new URLSearchParams({ afterId: String(afterId), limit: String(limit) });
      if (since) query.set("since", since);
      const page = await call<SyncPage>("/api/internal/support/tickets?" + query.toString());
      requireThat(page && Array.isArray(page.tickets), "Respuesta de sincronización inválida.", 502);
      return { ...page, tickets: page.tickets.filter(isTicket) };
    },
    async get(id: number) {
      const ticket = await call<AppTicket>(ticketPath(id));
      requireThat(isTicket(ticket), "Respuesta de FlashDrop inválida.", 502);
      return ticket;
    },
    async reply(id: number, actor: string, body: string) {
      const ticket = await call<AppTicket>(ticketPath(id) + "/messages", { method: "POST", body: { body }, actor });
      requireThat(isTicket(ticket), "Respuesta de FlashDrop inválida.", 502);
      return ticket;
    },
    async update(id: number, actor: string, change: TicketChange) {
      const ticket = await call<AppTicket>(ticketPath(id), { method: "PATCH", body: change, actor });
      requireThat(isTicket(ticket), "Respuesta de FlashDrop inválida.", 502);
      return ticket;
    },
    async order(orderId: number) {
      const raw = await call<unknown>("/api/internal/support/orders/" + encodeURIComponent(String(orderId)));
      const order = toSupportOrder(raw);
      if (!order) logWithReference("FlashDrop devolvió un detalle de pedido con formato inesperado (pedido " + orderId + ").");
      requireThat(order, "Respuesta de FlashDrop inválida.", 502);
      return order;
    },
  };
}
export type FlashdropClient = ReturnType<typeof createFlashdropClient>;

// Detalle del pedido para el ticket (GET /api/internal/support/orders/{id} de orders-service).
// Se copia solo lo que el portal muestra: si orders agrega campos, no pasan al navegador sin revisarlos.
export const str = (value: unknown) => (typeof value === "string" && value.length <= 2000 ? value : null);
export const int = (value: unknown) => (typeof value === "number" && Number.isSafeInteger(value) ? value : null);
/** Montos en CLP. Jackson puede serializar BigDecimal como número o como texto. */
export const money = (value: unknown) => {
  const parsed = typeof value === "string" && /^-?\d+(\.\d+)?$/.test(value) ? Number(value) : value;
  return typeof parsed === "number" && Number.isFinite(parsed) ? Math.round(parsed) : null;
};
export const list = (value: unknown, max = 200) => (Array.isArray(value) ? value.slice(0, max) : []);

export function toSupportOrder(value: unknown): SupportOrder | null {
  const raw = value as Record<string, unknown> | null;
  if (!raw || typeof raw !== "object" || int(raw.id) === null || !str(raw.code) || !str(raw.status) || !str(raw.createdAt)) return null;
  return {
    id: int(raw.id)!, code: str(raw.code)!, status: str(raw.status)!, receptionMode: str(raw.receptionMode),
    createdAt: str(raw.createdAt)!, acceptedAt: str(raw.acceptedAt), cancelledAt: str(raw.cancelledAt),
    cancelReason: str(raw.cancelReason), cancelReasonText: str(raw.cancelReasonText),
    address: str(raw.address), commune: str(raw.commune),
    restaurantId: int(raw.restaurantId), restaurantName: str(raw.restaurantName),
    clientId: int(raw.clientId), clientName: str(raw.clientName), courierId: int(raw.courierId),
    subtotal: money(raw.subtotal), deliveryFee: money(raw.deliveryFee), total: money(raw.total),
    items: list(raw.items).map((item: Record<string, unknown>) => ({
      name: str(item?.name) ?? "Producto", quantity: int(item?.quantity) ?? 0,
      unitPrice: money(item?.unitPrice), lineTotal: money(item?.lineTotal),
    })),
    deliveryEvents: list(raw.deliveryEvents).map((event: Record<string, unknown>) => ({
      type: str(event?.type) ?? "DESCONOCIDO", state: str(event?.state) ?? "DESCONOCIDO", actorRole: str(event?.actorRole),
      reason: str(event?.reason), previousStatus: str(event?.previousStatus), resultingStatus: str(event?.resultingStatus),
      createdAt: str(event?.createdAt),
    })),
    refunds: list(raw.refunds).map((refund: Record<string, unknown>) => ({
      type: str(refund?.type) ?? "TOTAL", amount: money(refund?.amount), reason: str(refund?.reason),
      status: str(refund?.status) ?? "PENDIENTE", createdAt: str(refund?.createdAt),
    })),
    paymentMethod: str(raw.paymentMethod), deliveredAt: str(raw.deliveredAt),
    statusHistory: list(raw.statusHistory)
      .map((change: Record<string, unknown>) => ({ previousStatus: str(change?.previousStatus), status: str(change?.status), at: str(change?.at), actorRole: str(change?.actorRole) }))
      .filter((change): change is SupportOrder["statusHistory"][number] => Boolean(change.status && change.at)),
  };
}

/** Copia local de los reportes para listar rápido aunque FlashDrop esté lento o caído. */
export function createTicketCache(db: DatabaseSync) {
  db.exec(
    [
      "CREATE TABLE IF NOT EXISTS app_tickets (id INTEGER PRIMARY KEY, status TEXT NOT NULL, updated_at TEXT NOT NULL, data TEXT NOT NULL);",
      "CREATE TABLE IF NOT EXISTS app_ticket_sync (id INTEGER PRIMARY KEY CHECK(id=1), since TEXT, after_id INTEGER NOT NULL, last_ok INTEGER, last_error TEXT);",
    ].join("\n"),
  );
  return {
    upsert(ticket: AppTicket) {
      const current = db.prepare("SELECT data FROM app_tickets WHERE id=?").get(ticket.id) as { data: string } | undefined;
      // Una respuesta vieja (por ejemplo, una página de sync que llegó tarde) no pisa una versión más nueva.
      if (current && (JSON.parse(current.data) as AppTicket).version > ticket.version) return;
      db.prepare(
        "INSERT INTO app_tickets (id,status,updated_at,data) VALUES (?,?,?,?) ON CONFLICT(id) DO UPDATE SET status=excluded.status, updated_at=excluded.updated_at, data=excluded.data",
      ).run(ticket.id, ticket.status, ticket.updatedAt, JSON.stringify(ticket));
    },
    list(): AppTicket[] {
      return (db.prepare("SELECT data FROM app_tickets ORDER BY updated_at DESC, id DESC LIMIT 500").all() as { data: string }[]).map(
        (row) => JSON.parse(row.data) as AppTicket,
      );
    },
    find(id: number): AppTicket | undefined {
      const row = db.prepare("SELECT data FROM app_tickets WHERE id=?").get(id) as { data: string } | undefined;
      return row ? (JSON.parse(row.data) as AppTicket) : undefined;
    },
    cursor() {
      const row = db.prepare("SELECT since,after_id,last_ok,last_error FROM app_ticket_sync WHERE id=1").get() as
        | { since: string | null; after_id: number; last_ok: number | null; last_error: string | null }
        | undefined;
      return { since: row?.since ?? null, afterId: row?.after_id ?? 0, lastOk: row?.last_ok ?? null, lastError: row?.last_error ?? null };
    },
    saveCursor(since: string | null, afterId: number, okAt: number) {
      db.prepare(
        "INSERT INTO app_ticket_sync (id,since,after_id,last_ok,last_error) VALUES (1,?,?,?,NULL) ON CONFLICT(id) DO UPDATE SET since=excluded.since, after_id=excluded.after_id, last_ok=excluded.last_ok, last_error=NULL",
      ).run(since, afterId, okAt);
    },
    saveError(message: string) {
      db.prepare(
        "INSERT INTO app_ticket_sync (id,since,after_id,last_error) VALUES (1,NULL,0,?) ON CONFLICT(id) DO UPDATE SET last_error=excluded.last_error",
      ).run(message.slice(0, 300));
    },
  };
}
export type TicketCache = ReturnType<typeof createTicketCache>;

/** Trae los cambios desde el último cursor. Si ya hay una sincronización en curso, espera esa misma. */
export function createTicketSync(client: FlashdropClient, cache: TicketCache, now: () => number, pageSize = 100, maxPages = 20) {
  let running: Promise<number> | null = null;
  async function run() {
    let { since, afterId } = cache.cursor();
    let received = 0;
    try {
      for (let page = 0; page < maxPages; page++) {
        const result = await client.sync(since, afterId, pageSize);
        // La página de sync trae resúmenes sin mensajes: se pide el detalle de cada ticket cambiado
        // para no borrar la conversación de la copia local ni perder lo que escribió el usuario.
        for (const summary of result.tickets) cache.upsert(await client.get(summary.id));
        received += result.tickets.length;
        since = result.nextSince ?? since;
        afterId = Number.isInteger(result.nextAfterId) ? result.nextAfterId : afterId;
        cache.saveCursor(since, afterId, now());
        if (result.tickets.length < pageSize) break;
      }
      return received;
    } catch (error) {
      cache.saveError((error as Error).message);
      throw error;
    }
  }
  return {
    syncNow() {
      running ??= run().finally(() => {
        running = null;
      });
      return running;
    },
  };
}

const NO_MARKUP = /[<>]/;
const CONTROL = /[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/;
/** Mismas reglas que orders-service (SupportText), para avisar antes de llamar. */
export function supportText(value: unknown, label: string, min: number, max = 1000) {
  const clean = text(value, label, min, max);
  requireThat(!NO_MARKUP.test(clean) && !CONTROL.test(clean), label + " no puede llevar < > ni caracteres de control.");
  return clean;
}
export function parseTicketId(raw: string) {
  const id = Number(raw);
  requireThat(Number.isSafeInteger(id) && id > 0, "Reporte inválido.", 404);
  return id;
}
export function parseChange(body: Record<string, unknown>, actorEmail: string): TicketChange {
  const version = Number(body.version);
  requireThat(Number.isSafeInteger(version) && version >= 0, "Falta la versión del reporte. Actualiza la vista.");
  const change: TicketChange = { version };
  if (body.status !== undefined) {
    requireThat((TICKET_STATUSES as readonly unknown[]).includes(body.status), "Estado inválido.");
    change.status = body.status as TicketStatus;
  }
  if (body.priority !== undefined) {
    requireThat((TICKET_PRIORITIES as readonly unknown[]).includes(body.priority), "Prioridad inválida.");
    change.priority = body.priority as TicketPriority;
  }
  // El agente solo puede tomar el caso para sí: no se aceptan correos arbitrarios desde el navegador.
  if (body.assignToMe === true) change.assignedTo = actorEmail;
  if (body.resolutionSummary !== undefined) change.resolutionSummary = supportText(body.resolutionSummary, "Resumen de la resolución", 10);
  requireThat(
    change.status || change.priority || change.assignedTo || change.resolutionSummary,
    "No hay cambios para guardar.",
  );
  return change;
}
