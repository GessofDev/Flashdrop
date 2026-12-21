import React, { useEffect, useRef, useState } from "react";
import { Package, Search, X } from "lucide-react";
import { request } from "../v1/api";
import { cancelText, clp, ORDER_STATUS_BADGE } from "../v1/orderStory";
import type { OrderPage } from "../../server/orders";
import type { SupportOrder } from "../../server/flashdrop";
import { ErrorNotice, toShownError, type ShownError } from "./ErrorNotice";
import { TicketOrderPanel, type OrderState } from "./TicketOrderPanel";

type Listing = OrderPage & { enabled: boolean };
/** Restaurante o repartidor desde cuya ficha se llegó. */
export interface OrderOwner { kind: "restaurantId" | "courierId"; id: number; name: string }
const EMPTY = { q: "", status: "", from: "", to: "" };
type Filters = typeof EMPTY;
interface Applied { filters: Filters; owner: OrderOwner | null }

const when = (value: string) => new Date(value).toLocaleString("es-CL", { timeZone: "America/Santiago" });
const isCode = (q: string) => /^(fd-?)?\d+$/i.test(q);

/** Pedidos de la app: buscar por código, cliente, estado o fecha y abrir el detalle sin que exista un reporte. */
export function OrdersView({ initialOwner, onOpenCourier, onOpenRestaurant }: { initialOwner: OrderOwner | null; onOpenCourier: (id: number) => void; onOpenRestaurant: (id: number) => void }) {
  const [listing, setListing] = useState<Listing | null>(null);
  const [form, setForm] = useState<Filters>(EMPTY);
  // Filtros de lo que está en pantalla: las páginas usan estos, no lo que se está escribiendo.
  const [applied, setApplied] = useState<Applied>({ filters: EMPTY, owner: initialOwner });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<{ shown: ShownError; byName: boolean } | null>(null);
  const [selected, setSelected] = useState<{ id: number; state: OrderState } | null>(null);
  // Última búsqueda y pedido solicitados: una respuesta atrasada no pisa lo que el ejecutivo abrió después.
  const searching = useRef(0);
  const opened = useRef<number | null>(null);

  async function load(next: Applied, page: number) {
    const turn = ++searching.current;
    setLoading(true);
    setError(null);
    const query = new URLSearchParams({ page: String(page) });
    for (const [key, value] of Object.entries(next.filters)) if (value) query.set(key, value);
    if (next.owner) query.set(next.owner.kind, String(next.owner.id));
    try {
      const data = await request<Listing>("/api/app-orders?" + query);
      if (turn !== searching.current) return;
      setListing(data);
      setApplied(next);
    } catch (cause) {
      if (turn === searching.current) setError({ shown: toShownError(cause), byName: Boolean(next.filters.q) && !isCode(next.filters.q) });
    } finally {
      if (turn === searching.current) setLoading(false);
    }
  }
  async function open(id: number) {
    opened.current = id;
    setSelected({ id, state: { status: "loading" } });
    let state: OrderState;
    try {
      state = { status: "ready", order: await request<SupportOrder>("/api/app-orders/" + id) };
    } catch (cause) {
      state = { status: "error", error: toShownError(cause) };
    }
    if (opened.current === id) setSelected({ id, state });
  }
  useEffect(() => void load({ filters: EMPTY, owner: initialOwner }, 0), []);

  const notice = error && (
    <>
      <ErrorNotice error={error.shown} />
      {error.byName && <p className="fd-meta">Si tienes el código del pedido (por ejemplo, FD-41), prueba con ese.</p>}
    </>
  );
  if (!listing) {
    if (error) return <>{notice}<button type="button" className="fd-button" onClick={() => void load(applied, 0)}>Reintentar</button></>;
    return <div className="fd-loading">Cargando pedidos…</div>;
  }
  if (!listing.enabled)
    return (
      <div className="fd-empty">
        <Package />
        La conexión con los pedidos no está configurada. Define FLASHDROP_ORDERS_URL y FLASHDROP_INTERNAL_API_KEY en el servidor del portal.
      </div>
    );
  const field = (key: keyof Filters) => ({ value: form[key], onChange: (event: { target: { value: string } }) => setForm({ ...form, [key]: event.target.value }) });
  const filtered = Object.values(applied.filters).some(Boolean);
  const { owner } = applied;
  return (
    <>
      <div className="fd-section-head">
        <div>
          <h1>Pedidos</h1>
          <p>Busca cualquier pedido de la app para ver qué pasó, aunque nadie lo haya reportado.</p>
        </div>
      </div>
      <form
        className="fd-audit-filters fd-order-filters"
        role="search"
        onSubmit={(event) => {
          event.preventDefault();
          void load({ filters: { ...form, q: form.q.trim() }, owner }, 0);
        }}
      >
        <label className="fd-field"><span>Pedido o cliente</span><input placeholder="FD-41 o nombre del cliente" maxLength={60} {...field("q")} /></label>
        <label className="fd-field"><span>Estado</span><select {...field("status")}><option value="">Todos</option>{Object.keys(ORDER_STATUS_BADGE).map((status) => <option key={status}>{status}</option>)}</select></label>
        <label className="fd-field"><span>Creado desde</span><input type="date" min="2000-01-01" max={form.to || "2099-12-31"} {...field("from")} /></label>
        <label className="fd-field"><span>Hasta</span><input type="date" min={form.from || "2000-01-01"} max="2099-12-31" {...field("to")} /></label>
        <div className="fd-audit-buttons">
          <button type="submit" className="fd-button primary" disabled={loading}><Search size={16} /> Buscar</button>
          {filtered && <button type="button" className="fd-button" disabled={loading} onClick={() => { setForm(EMPTY); void load({ filters: EMPTY, owner }, 0); }}>Limpiar</button>}
        </div>
      </form>
      {owner && (
        <div className="fd-notice fd-order-owner">
          <span>Solo pedidos de {owner.name} ({owner.kind === "courierId" ? "repartidor" : "restaurante"}, id {owner.id})</span>
          <button type="button" className="fd-button" disabled={loading} onClick={() => void load({ filters: applied.filters, owner: null }, 0)}><X size={14} /> Quitar</button>
        </div>
      )}
      {notice}
      <div className="fd-ticket-layout">
        <div>
          <div className="fd-ticket-list">
            {listing.items.length === 0 && <div className="fd-empty">{filtered || owner ? "Ningún pedido coincide con esta búsqueda." : "No hay pedidos registrados."}</div>}
            {listing.items.map((item) => (
              <button type="button" key={item.id} className={"fd-card fd-ticket-item" + (item.id === selected?.id ? " selected" : "")} onClick={() => void open(item.id)}>
                <div className="fd-card-head">
                  <span className={"fd-badge " + (ORDER_STATUS_BADGE[item.status] ?? "")}>{item.status}</span>
                  <small>{item.code}</small>
                </div>
                <h3>{item.clientName ?? "Cliente sin nombre"}</h3>
                <div className="fd-meta">
                  {item.restaurantName ?? (item.restaurantId ? "Restaurante " + item.restaurantId : "Sin restaurante")}{item.commune ? " · " + item.commune : ""} · {clp(item.total)}
                  <br />
                  {when(item.createdAt)}
                </div>
                {cancelText(item) && <div className="fd-meta">Motivo: {cancelText(item)}</div>}
              </button>
            ))}
          </div>
          <div className="fd-pager">
            {listing.totalPages > 1 && <button type="button" className="fd-button" disabled={loading || listing.page === 0} onClick={() => void load(applied, listing.page - 1)}>Anterior</button>}
            <span>{listing.total} {listing.total === 1 ? "pedido" : "pedidos"}{listing.totalPages > 1 ? " · página " + (listing.page + 1) + " de " + listing.totalPages : ""}</span>
            {listing.totalPages > 1 && <button type="button" className="fd-button" disabled={loading || listing.page + 1 >= listing.totalPages} onClick={() => void load(applied, listing.page + 1)}>Siguiente</button>}
          </div>
        </div>
        <div className="fd-ticket-detail">
          {!selected && <div className="fd-empty">Selecciona un pedido para ver qué pasó.</div>}
          {selected && <TicketOrderPanel state={selected.state} onRetry={() => void open(selected.id)} onOpenCourier={onOpenCourier} onOpenRestaurant={onOpenRestaurant} />}
        </div>
      </div>
    </>
  );
}
