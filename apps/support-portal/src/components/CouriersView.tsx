import React, { useEffect, useRef, useState } from "react";
import { Bike, Search, X } from "lucide-react";
import { request } from "../v1/api";
import { SUPPORT_ACTION_ROLES, type Role } from "../v1/model";
import { courierActionLabel, failedLabel, orderRisk, pendingOrderWarning } from "../v1/courierStory";
import type { Courier, CourierHistoryItem, CourierPage } from "../../server/couriers";
import type { SupportOrder } from "../../server/flashdrop";
import { ErrorNotice, toShownError, type ShownError } from "./ErrorNotice";
import type { OrderOwner } from "./OrdersView";
import { useSafeAction } from "./useSafeAction";
import { TicketOrderPanel, type OrderState } from "./TicketOrderPanel";

type Listing = CourierPage & { enabled: boolean };
interface Detail { courier: Courier; history: CourierHistoryItem[] }
type Kind = "block" | "unblock" | "release";

const when = (value: string | number) => new Date(value).toLocaleString("es-CL", { timeZone: "America/Santiago" });
const nameOf = (courier: { id: number; name: string | null }) => courier.name ?? "Repartidor " + courier.id;
const StatusBadge = ({ blocked }: { blocked: boolean }) => <span className={"fd-badge " + (blocked ? "red" : "green")}>{blocked ? "Bloqueado" : "Activo"}</span>;

/** Repartidores de la app: buscar, ver la ficha con su historial y, para Supervisión y Administración, bloquear. */
export function CouriersView({ role, initialId, onOpenOrders }: { role: Role; initialId: number | null; onOpenOrders: (owner: OrderOwner) => void }) {
  const [listing, setListing] = useState<Listing | null>(null);
  const [text, setText] = useState("");
  const [search, setSearch] = useState({ q: "", page: 0 });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<ShownError | null>(null);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [detail, setDetail] = useState<Detail | null>(null);
  const [detailError, setDetailError] = useState<ShownError | null>(null);
  const [order, setOrder] = useState<{ id: number; state: OrderState } | null>(null);
  const [dialog, setDialog] = useState<Kind | null>(null);
  // Última búsqueda, ficha y pedido solicitados: una respuesta atrasada no pisa lo que el ejecutivo abrió después.
  const searching = useRef(0);
  const opened = useRef<number | null>(null);
  const openedOrder = useRef<number | null>(null);

  async function load(q: string, page: number) {
    const turn = ++searching.current;
    setLoading(true);
    setError(null);
    try {
      const data = await request<Listing>("/api/couriers?" + new URLSearchParams({ q, page: String(page) }));
      if (turn !== searching.current) return;
      setListing(data);
      setSearch({ q, page });
    } catch (cause) {
      if (turn === searching.current) setError(toShownError(cause));
    } finally {
      if (turn === searching.current) setLoading(false);
    }
  }
  async function open(id: number) {
    opened.current = id;
    openedOrder.current = null;
    setSelectedId(id);
    setDetail(null);
    setDetailError(null);
    setOrder(null);
    await refreshDetail(id);
  }
  async function refreshDetail(id: number) {
    try {
      const data = await request<Detail>("/api/couriers/" + id);
      if (opened.current === id) show(data);
    } catch (cause) {
      if (opened.current === id) setDetailError(toShownError(cause));
    }
  }
  /** Muestra la ficha y deja al día su fila en la lista. */
  function show(data: Detail) {
    setDetail(data);
    setDetailError(null);
    setListing((current) => current && { ...current, items: current.items.map((item) => (item.id === data.courier.id ? { ...item, ...data.courier } : item)) });
  }
  async function openOrder(id: number) {
    openedOrder.current = id;
    setOrder({ id, state: { status: "loading" } });
    let state: OrderState;
    try {
      state = { status: "ready", order: await request<SupportOrder>("/api/app-orders/" + id) };
    } catch (cause) {
      state = { status: "error", error: toShownError(cause) };
    }
    if (openedOrder.current === id) setOrder({ id, state });
  }
  useEffect(() => {
    void load("", 0);
    if (initialId) void open(initialId);
  }, []);

  if (!listing && !detail) {
    if (error) return <><ErrorNotice error={error} /><button type="button" className="fd-button" onClick={() => void load("", 0)}>Reintentar</button></>;
    return <div className="fd-loading">Cargando repartidores…</div>;
  }
  if (listing && !listing.enabled)
    return (
      <div className="fd-empty">
        <Bike />
        La conexión con los repartidores no está configurada. Define FLASHDROP_DELIVERY_URL y FLASHDROP_INTERNAL_API_KEY en el servidor del portal.
      </div>
    );
  const courier = detail?.courier;
  return (
    <>
      <div className="fd-section-head">
        <div>
          <h1>Repartidores</h1>
          <p>Busca por nombre o número de id para ver sus entregas, sus cancelaciones y lo que soporte hizo con su cuenta.</p>
        </div>
      </div>
      <ErrorNotice error={error} />
      <form
        className="fd-ticket-filters"
        role="search"
        onSubmit={(event) => {
          event.preventDefault();
          void load(text.trim(), 0);
        }}
      >
        <input className="fd-search" aria-label="Buscar repartidor" placeholder="Nombre o id del repartidor" maxLength={60} value={text} onChange={(event) => setText(event.target.value)} />
        <button type="submit" className="fd-button primary" disabled={loading}><Search size={16} /> Buscar</button>
        {search.q && (
          <button type="button" className="fd-button" disabled={loading} onClick={() => { setText(""); void load("", 0); }}>Ver todos</button>
        )}
      </form>
      <div className="fd-ticket-layout">
        <div>
          <div className="fd-ticket-list">
            {listing?.items.length === 0 && <div className="fd-empty">{search.q ? "Ningún repartidor coincide con «" + search.q + "»." : "No hay repartidores registrados."}</div>}
            {listing?.items.map((item) => (
              <button type="button" key={item.id} className={"fd-card fd-ticket-item" + (item.id === selectedId ? " selected" : "")} onClick={() => void open(item.id)}>
                <div className="fd-card-head">
                  <StatusBadge blocked={item.blocked} />
                  <small>Id {item.id}</small>
                </div>
                <h3>{nameOf(item)}</h3>
                <div className="fd-meta">
                  {item.delivered30d} entregas en 30 días · {item.cancelled7d} cancelaciones en 7 días{item.orderId ? " · con pedido FD-" + item.orderId : ""}
                </div>
              </button>
            ))}
          </div>
          {listing && listing.totalPages > 1 && (
            <div className="fd-pager">
              <button type="button" className="fd-button" disabled={loading || search.page === 0} onClick={() => void load(search.q, search.page - 1)}>Anterior</button>
              <span>Página {search.page + 1} de {listing.totalPages} · {listing.total} repartidores</span>
              <button type="button" className="fd-button" disabled={loading || search.page + 1 >= listing.totalPages} onClick={() => void load(search.q, search.page + 1)}>Siguiente</button>
            </div>
          )}
        </div>
        <div className="fd-ticket-detail">
          {!selectedId && <div className="fd-empty">Selecciona un repartidor para ver su ficha.</div>}
          {detailError && (
            <>
              <ErrorNotice error={detailError} prefix="No se pudo cargar la ficha: " />
              <button type="button" className="fd-button" onClick={() => selectedId && void open(selectedId)}>Reintentar</button>
            </>
          )}
          {selectedId && !detail && !detailError && <div className="fd-meta">Cargando la ficha…</div>}
          {courier && detail && (
            <article className="fd-card" aria-label={"Ficha de " + nameOf(courier)}>
              <div className="fd-card-head">
                <StatusBadge blocked={courier.blocked} />
                <small>Id {courier.id}{courier.userId ? " · usuario " + courier.userId : ""}</small>
              </div>
              <h3>{nameOf(courier)}</h3>
              {courier.blocked && (
                <div className="fd-error">
                  {courier.block
                    ? "Bloqueado" + (courier.block.at ? " el " + when(courier.block.at) : "") + (courier.block.actor ? " por " + courier.block.actor : "") + ": " + (courier.block.reason ?? "sin motivo registrado")
                    : "Bloqueado, sin registro del motivo."}
                </div>
              )}
              {pendingOrderWarning(courier) && (
                <div className="fd-error" role="alert">
                  {pendingOrderWarning(courier)}{" "}
                  <button type="button" className="fd-link" onClick={() => void openOrder(courier.orderId!)}>Ver pedido FD-{courier.orderId}</button>
                  {SUPPORT_ACTION_ROLES.includes(role) && (
                    <div className="fd-card-actions">
                      <button type="button" className="fd-button" onClick={() => setDialog("release")}>Reintentar liberar el pedido</button>
                    </div>
                  )}
                </div>
              )}
              <dl className="fd-kv fd-kv-wide">
                <dt>Entregas (30 días)</dt><dd>{courier.delivered30d}</dd>
                <dt>Cancelaciones (7 días)</dt><dd>{courier.cancelled7d}</dd>
                <dt>Pedido en curso</dt>
                <dd>{courier.orderId ? <button type="button" className="fd-link" onClick={() => void openOrder(courier.orderId!)}>FD-{courier.orderId}</button> : "Ninguno"}</dd>
              </dl>
              <div className="fd-card-actions">
                <button type="button" className="fd-button" onClick={() => onOpenOrders({ kind: "courierId", id: courier.id, name: nameOf(courier) })}>Ver sus pedidos</button>
                {SUPPORT_ACTION_ROLES.includes(role) && (
                  <button type="button" className={"fd-button" + (courier.blocked ? "" : " danger")} onClick={() => setDialog(courier.blocked ? "unblock" : "block")}>
                    {courier.blocked ? "Desbloquear" : "Bloquear"}
                  </button>
                )}
              </div>
              <div className="fd-order-grid">
                <div className="fd-order-box">
                  <h4>Últimos pedidos que no se entregaron</h4>
                  {courier.failed.length === 0 && <div className="fd-meta">Sin registros.</div>}
                  <ul className="fd-plain-list">
                    {courier.failed.map((item) => (
                      <li key={item.orderId + "-" + item.at}>
                        <button type="button" className="fd-link" onClick={() => void openOrder(item.orderId)}>FD-{item.orderId}</button>
                        <span>{failedLabel(item.status)}</span>
                        {item.at && <small>{when(item.at)}</small>}
                      </li>
                    ))}
                  </ul>
                  {courier.failed.length > 0 && <div className="fd-meta">Abre el pedido para ver el motivo exacto.</div>}
                </div>
                <div className="fd-order-box">
                  <h4>Acciones de soporte</h4>
                  {detail.history.length === 0 && <div className="fd-meta">Nadie ha bloqueado esta cuenta desde el portal.</div>}
                  <ol className="fd-timeline">
                    {detail.history.map((item) => {
                      const label = courierActionLabel(item.action);
                      return (
                        <li key={item.id} className={label.tone}>
                          <small>{when(item.at)}</small>
                          <span>{label.text} por {item.actor}</span>
                          <em>{item.reason}</em>
                        </li>
                      );
                    })}
                  </ol>
                </div>
              </div>
              {order && (
                <>
                  <h4 className="fd-order-title">
                    Pedido FD-{order.id}
                    <button type="button" className="fd-button" onClick={() => { openedOrder.current = null; setOrder(null); }}>Cerrar pedido</button>
                  </h4>
                  <TicketOrderPanel state={order.state} onRetry={() => void openOrder(order.id)} />
                </>
              )}
            </article>
          )}
        </div>
      </div>
      {dialog && courier && (
        <CourierActionDialog
          kind={dialog}
          courier={courier}
          onClose={(refresh) => {
            setDialog(null);
            if (refresh) void refreshDetail(courier.id);
          }}
          onDone={(data) => {
            setDialog(null);
            if (opened.current === data.courier.id) show(data);
          }}
        />
      )}
    </>
  );
}

function CourierActionDialog({ kind, courier, onClose, onDone }: { kind: Kind; courier: Courier; onClose: (refresh: boolean) => void; onDone: (data: Detail) => void }) {
  const [reason, setReason] = useState("");
  const [activeOrder, setActiveOrder] = useState<number | null>(kind === "block" ? courier.orderId : null);
  const [orderStatus, setOrderStatus] = useState<string | null | undefined>(undefined);
  const [accepted, setAccepted] = useState(false);
  const { send, busy, locked, uncertain, error } = useSafeAction<Detail>("/api/couriers/" + courier.id + "/" + kind, onDone, (failure) => {
    // Tomó un pedido después de abrir la ficha: se muestra la advertencia y se pide confirmar.
    if (failure.data?.conflict === "active_order" && typeof failure.data.orderId === "number") {
      setAccepted(false);
      setActiveOrder(failure.data.orderId);
    }
  });

  // El estado del pedido en curso decide qué se le advierte a quien bloquea.
  useEffect(() => {
    if (!activeOrder) return;
    let current = true;
    setOrderStatus(undefined);
    request<SupportOrder>("/api/app-orders/" + activeOrder)
      .then((order) => current && setOrderStatus(order.status))
      .catch(() => current && setOrderStatus(null));
    return () => {
      current = false;
    };
  }, [activeOrder]);

  function submit(event: React.FormEvent) {
    event.preventDefault();
    void send({ reason: reason.trim(), ...(kind === "block" ? { force: Boolean(activeOrder) && accepted } : {}) });
  }
  const block = kind === "block", release = kind === "release";
  return (
    <div className="fd-overlay" role="dialog" aria-modal="true" aria-labelledby="courier-action-title">
      <form className="fd-dialog" onSubmit={submit}>
        <div className="fd-dialog-head">
          <h2 id="courier-action-title">{release ? "Liberar el pedido FD-" + courier.orderId : (block ? "Bloquear a " : "Desbloquear a ") + nameOf(courier)}</h2>
          <button type="button" className="fd-icon" aria-label="Cerrar" disabled={busy} onClick={() => onClose(uncertain || error !== null)}><X size={20} /></button>
        </div>
        <div className="fd-form-body">
          <p className="fd-notice">
            {release
              ? "Se vuelve a pedir a FlashDrop que libere el pedido para que lo tome otro repartidor. " + nameOf(courier) + " sigue bloqueado. Si ya lo retiró, no se puede liberar."
              : block
                ? "Se suspende su cuenta: no podrá volver a iniciar sesión y queda fuera de la app en un máximo de 15 minutos."
                : "Podrá volver a iniciar sesión y tomar pedidos."}
          </p>
          {activeOrder && (
            <>
              <div className="fd-error">
                {orderStatus === undefined ? "Tiene un pedido en curso (FD-" + activeOrder + "). Revisando su estado…" : orderRisk(activeOrder, orderStatus)}
              </div>
              <label className="fd-check">
                <input type="checkbox" checked={accepted} required disabled={locked || orderStatus === undefined} onChange={(event) => setAccepted(event.target.checked)} />
                <span>Entiendo lo que pasa con el pedido y quiero bloquearlo igual</span>
              </label>
            </>
          )}
          <label className="fd-field">
            <span>Motivo (10 a 500 caracteres; queda en la auditoría)</span>
            <textarea autoFocus required minLength={10} maxLength={500} value={reason} disabled={locked} onChange={(event) => setReason(event.target.value)} />
          </label>
          <ErrorNotice error={error} />
          {uncertain && <p className="fd-meta">No sabemos si alcanzó a aplicarse. Puedes reintentar sin riesgo: es la misma operación y no se ejecuta dos veces.</p>}
        </div>
        <div className="fd-dialog-foot">
          <button type="button" className="fd-button" disabled={busy} onClick={() => onClose(uncertain || error !== null)}>Cancelar</button>
          <button type="submit" className={"fd-button " + (block ? "danger" : "primary")} disabled={busy || reason.trim().length < 10 || (Boolean(activeOrder) && !accepted)}>
            {busy ? "Guardando…" : uncertain ? "Reintentar" : release ? "Liberar pedido" : block ? "Bloquear" : "Desbloquear"}
          </button>
        </div>
      </form>
    </div>
  );
}
