import React, { useEffect, useMemo, useRef, useState } from "react";
import { RefreshCw, Smartphone } from "lucide-react";
import { request } from "../v1/api";
import type { SupportOrder } from "../../server/flashdrop";
import { ErrorNotice, toShownError, type ShownError } from "./ErrorNotice";
import { TicketOrderPanel, type OrderState } from "./TicketOrderPanel";

// Reportes que los usuarios crean desde la app (orders-service). El servidor del portal hace de intermediario.
type Status = "ABIERTO" | "EN_ATENCION" | "ESPERANDO_USUARIO" | "RESUELTO" | "CERRADO";
type Priority = "ALTA" | "MEDIA" | "BAJA";
interface Message { id: number; authorType: "USUARIO" | "SOPORTE"; author: string | null; body: string; createdAt: string }
interface Ticket {
  id: number; code: string; orderId: number | null; orderCode: string | null; orderStatus: string | null;
  reporterUserId: number; reporterRole: string; category: string; status: Status; priority: Priority;
  immediateRisk: boolean; assignedTo: string | null; description: string; resolutionSummary: string | null;
  createdAt: string; updatedAt: string; version: number; messages: Message[];
}
interface Listing { enabled: boolean; lastSyncAt: number | null; lastError: string | null; tickets: Ticket[] }

const CATEGORY: Record<string, string> = {
  DEMORA: "Demora", PEDIDO_NO_LLEGA: "Pedido no llega", PEDIDO_INCORRECTO: "Pedido incorrecto", COBRO: "Cobro",
  PIN_NO_FUNCIONA: "Código de entrega no funciona", CLIENTE_AUSENTE: "Cliente ausente", LOCAL_NO_ENTREGA: "Restaurante no entrega",
  SIN_REPARTIDOR: "Sin repartidor", ACCESO_CUENTA: "Acceso a la cuenta", SEGURIDAD: "Seguridad", OTRO: "Otro",
};
const STATUS: Record<Status, string> = {
  ABIERTO: "Abierto", EN_ATENCION: "En atención", ESPERANDO_USUARIO: "Esperando al usuario", RESUELTO: "Resuelto", CERRADO: "Cerrado",
};
const ROLE: Record<string, string> = { CLIENTE: "Cliente", REPARTIDOR: "Repartidor", RESTAURANTE: "Restaurante" };
const ACTIVE: Status[] = ["ABIERTO", "EN_ATENCION", "ESPERANDO_USUARIO"];
const PRIORITY_ORDER: Record<Priority, number> = { ALTA: 0, MEDIA: 1, BAJA: 2 };
const when = (value: string | number) => new Date(value).toLocaleString("es-CL", { timeZone: "America/Santiago" });

function badge(ticket: Ticket) {
  if (ticket.status === "RESUELTO" || ticket.status === "CERRADO") return "fd-badge green";
  return "fd-badge amber";
}

export function AppTicketsView({ me, onOpenCourier, onOpenRestaurant }: { me: string; onOpenCourier: (id: number) => void; onOpenRestaurant: (id: number) => void }) {
  const [listing, setListing] = useState<Listing | null>(null);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [onlyActive, setOnlyActive] = useState(true);
  const [query, setQuery] = useState("");
  const [reply, setReply] = useState("");
  const [summary, setSummary] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ShownError | null>(null);
  const [order, setOrder] = useState<OrderState>({ status: "none" });
  const [stale, setStale] = useState<ShownError | null>(null);
  // Reporte abierto en este momento: las respuestas de uno anterior se descartan si el ejecutivo ya cambió de reporte.
  const opened = useRef<number | null>(null);

  async function load() {
    const data = await request<Listing>("/api/app-tickets");
    setListing(data);
  }
  useEffect(() => {
    load().catch((cause) => setError(toShownError(cause)));
    const timer = setInterval(() => load().catch(() => undefined), 15000);
    return () => clearInterval(timer);
  }, []);

  const tickets = useMemo(() => {
    const text = query.trim().toLowerCase();
    return (listing?.tickets ?? [])
      .filter((item) => !onlyActive || ACTIVE.includes(item.status))
      .filter((item) =>
        !text ||
        [item.code, item.orderCode ?? "", CATEGORY[item.category] ?? item.category, item.description, item.assignedTo ?? ""]
          .join(" ").toLowerCase().includes(text),
      )
      .sort((a, b) =>
        Number(b.immediateRisk) - Number(a.immediateRisk) ||
        PRIORITY_ORDER[a.priority] - PRIORITY_ORDER[b.priority] ||
        b.updatedAt.localeCompare(a.updatedAt),
      );
  }, [listing, onlyActive, query]);
  const selected = listing?.tickets.find((item) => item.id === selectedId) ?? null;

  async function loadOrder(ticketId: number, orderId: number | null) {
    if (!orderId) return setOrder({ status: "none" });
    setOrder({ status: "loading" });
    try {
      const data = await request<SupportOrder>("/api/app-tickets/" + ticketId + "/order");
      if (opened.current === ticketId) setOrder({ status: "ready", order: data });
    } catch (cause) {
      if (opened.current === ticketId) setOrder({ status: "error", error: toShownError(cause) });
    }
  }
  /** Al abrir un reporte se trae su versión vigente desde FlashDrop y, si tiene pedido, el detalle del pedido. */
  async function openTicket(item: Ticket) {
    opened.current = item.id;
    setSelectedId(item.id);
    setReply("");
    setSummary("");
    setError(null);
    setStale(null);
    void loadOrder(item.id, item.orderId);
    try {
      const fresh = await request<{ ticket: Ticket; stale: boolean; reference?: string }>("/api/app-tickets/" + item.id);
      if (opened.current !== item.id) return;
      if (fresh.stale) setStale({ message: "FlashDrop no respondió: se muestra la última copia guardada.", reference: fresh.reference });
      // Sin respuesta de FlashDrop la copia local no cambió: no hace falta volver a pedir la lista.
      else await load();
    } catch (cause) {
      if (opened.current === item.id) setError(toShownError(cause));
    }
  }

  async function run(work: () => Promise<unknown>, after?: () => void) {
    setBusy(true);
    setError(null);
    try {
      await work();
      after?.();
    } catch (cause) {
      setError(toShownError(cause));
    } finally {
      // Tanto si funcionó como si hubo conflicto, la copia local ya quedó al día en el servidor.
      await load().catch(() => undefined);
      setBusy(false);
    }
  }
  const change = (ticket: Ticket, values: Record<string, unknown>, after?: () => void) =>
    run(() => request("/api/app-tickets/" + ticket.id + "/changes", "POST", { version: ticket.version, ...values }), after);

  if (!listing) return error ? <ErrorNotice error={error} /> : <div className="fd-loading">Cargando reportes de la app…</div>;
  if (!listing.enabled)
    return (
      <div className="fd-empty">
        <Smartphone />
        La conexión con la app no está configurada. Define FLASHDROP_ORDERS_URL y FLASHDROP_INTERNAL_API_KEY en el servidor del portal.
      </div>
    );

  return (
    <>
      <div className="fd-section-head">
        <div>
          <h1>Reportes de la app</h1>
          <p>
            Problemas que reportan clientes, repartidores y restaurantes desde FlashDrop.
            {listing.lastSyncAt ? " Última sincronización: " + when(listing.lastSyncAt) + "." : ""}
          </p>
        </div>
        <button type="button" className="fd-button" disabled={busy} onClick={() => run(() => request("/api/app-tickets/sync", "POST", {}))}>
          <RefreshCw size={16} /> Sincronizar
        </button>
      </div>
      {listing.lastError && <div className="fd-error">No se pudo sincronizar: {listing.lastError}</div>}
      <ErrorNotice error={error} />
      <div className="fd-ticket-filters">
        <input
          className="fd-search"
          aria-label="Buscar reporte"
          placeholder="Buscar por código, pedido, categoría o responsable"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
        />
        <label className="fd-check">
          <input type="checkbox" checked={onlyActive} onChange={(event) => setOnlyActive(event.target.checked)} />
          Solo activos
        </label>
      </div>
      <div className="fd-ticket-layout">
        <div className="fd-ticket-list">
          {tickets.length === 0 && <div className="fd-empty">No hay reportes {onlyActive ? "activos" : ""}.</div>}
          {tickets.map((item) => (
            <button
              type="button"
              key={item.id}
              className={"fd-card fd-ticket-item" + (item.id === selectedId ? " selected" : "")}
              onClick={() => void openTicket(item)}
            >
              <div className="fd-card-head">
                <span className={badge(item)}>{STATUS[item.status]}</span>
                <small>{item.code}{item.orderCode ? " · " + item.orderCode : ""}</small>
              </div>
              <h3>
                {item.immediateRisk ? "⚠ " : ""}
                {CATEGORY[item.category] ?? item.category}
              </h3>
              <div className="fd-meta">
                {ROLE[item.reporterRole] ?? item.reporterRole} · prioridad {item.priority.toLowerCase()} · {item.assignedTo ?? "sin asignar"}
              </div>
            </button>
          ))}
        </div>
        <div className="fd-ticket-detail">
          {!selected && <div className="fd-empty">Selecciona un reporte para ver la conversación.</div>}
          {selected && (
            <article className="fd-card">
              <div className="fd-card-head">
                <span className={badge(selected)}>{STATUS[selected.status]}</span>
                <small>{selected.code} · creado {when(selected.createdAt)}</small>
              </div>
              <h3>{CATEGORY[selected.category] ?? selected.category}</h3>
              {selected.immediateRisk && <div className="fd-error">Riesgo inmediato: atender primero.</div>}
              <div className="fd-meta">
                Reporta: {ROLE[selected.reporterRole] ?? selected.reporterRole} (usuario {selected.reporterUserId})
                {selected.orderCode ? " · Pedido " + selected.orderCode + " (" + (selected.orderStatus ?? "sin estado") + ")" : " · Sin pedido asociado"}
              </div>
              <div className="fd-meta">Responsable: {selected.assignedTo ?? "sin asignar"}</div>
              <p>{selected.description}</p>
              {selected.resolutionSummary && <div className="fd-notice">Resolución: {selected.resolutionSummary}</div>}
              {stale && <ErrorNotice error={stale} />}
              <TicketOrderPanel state={order} category={selected.category} onOpenCourier={onOpenCourier} onOpenRestaurant={onOpenRestaurant} onRetry={() => void loadOrder(selected.id, selected.orderId)} />

              <div className="fd-ticket-thread">
                {selected.messages.length === 0 && <div className="fd-meta">Sin mensajes todavía.</div>}
                {selected.messages.map((message) => (
                  <div key={message.id} className={"fd-note " + (message.authorType === "SOPORTE" ? "fd-from-support" : "fd-from-user")}>
                    {message.body}
                    <small>{message.authorType === "SOPORTE" ? message.author ?? "Soporte" : "Usuario"} · {when(message.createdAt)}</small>
                  </div>
                ))}
              </div>

              {ACTIVE.includes(selected.status) && (
                <div className="fd-field">
                  <label htmlFor="ticket-reply">Responder al usuario (lo verá en la app)</label>
                  <textarea id="ticket-reply" rows={3} maxLength={1000} value={reply} onChange={(event) => setReply(event.target.value)} />
                  <button
                    type="button"
                    className="fd-button primary"
                    disabled={busy || reply.trim().length < 2}
                    onClick={() => run(() => request("/api/app-tickets/" + selected.id + "/messages", "POST", { body: reply }), () => setReply(""))}
                  >
                    Enviar respuesta
                  </button>
                </div>
              )}

              <div className="fd-card-actions">
                {ACTIVE.includes(selected.status) && selected.assignedTo !== me && (
                  <button type="button" className="fd-button" disabled={busy}
                    onClick={() => change(selected, { assignToMe: true, ...(selected.status === "EN_ATENCION" ? {} : { status: "EN_ATENCION" }) })}>
                    Tomar caso
                  </button>
                )}
                {selected.status !== "CERRADO" && (
                  <label className="fd-field fd-inline">
                    Prioridad
                    <select value={selected.priority} disabled={busy}
                      onChange={(event) => change(selected, { priority: event.target.value })}>
                      <option value="ALTA">Alta</option>
                      <option value="MEDIA">Media</option>
                      <option value="BAJA">Baja</option>
                    </select>
                  </label>
                )}
                {selected.status === "RESUELTO" && (
                  <>
                    <button type="button" className="fd-button" disabled={busy} onClick={() => change(selected, { status: "EN_ATENCION" })}>
                      Reabrir
                    </button>
                    <button type="button" className="fd-button" disabled={busy} onClick={() => change(selected, { status: "CERRADO" })}>
                      Cerrar
                    </button>
                  </>
                )}
              </div>

              {ACTIVE.includes(selected.status) && (
                <div className="fd-field">
                  <label htmlFor="ticket-summary">Resumen de la resolución (mínimo 10 caracteres)</label>
                  <textarea id="ticket-summary" rows={2} maxLength={1000} value={summary} onChange={(event) => setSummary(event.target.value)} />
                  <button
                    type="button"
                    className="fd-button"
                    disabled={busy || summary.trim().length < 10}
                    onClick={() => change(selected, { status: "RESUELTO", resolutionSummary: summary }, () => setSummary(""))}
                  >
                    Marcar como resuelto
                  </button>
                </div>
              )}
            </article>
          )}
        </div>
      </div>
    </>
  );
}
