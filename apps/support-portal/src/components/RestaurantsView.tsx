import React, { useEffect, useRef, useState } from "react";
import { Search, Store, X } from "lucide-react";
import { request } from "../v1/api";
import { SUPPORT_ACTION_ROLES, type Role } from "../v1/model";
import { DURATION, pauseLimit, pauseTitle, percent, reasonLabel, RESTAURANT_STATUS, weekHours } from "../v1/restaurantStory";
import type { RestaurantMetrics } from "../../server/orders";
import type { PauseDuration, Restaurant, RestaurantPage, RestaurantSummary } from "../../server/restaurants";
import { ErrorNotice, toShownError, type ShownError } from "./ErrorNotice";
import type { OrderOwner } from "./OrdersView";
import { useSafeAction } from "./useSafeAction";

type Listing = RestaurantPage & { enabled: boolean };
type Kind = "pause" | "resume";

const when = (value: string) => new Date(value).toLocaleString("es-CL", { timeZone: "America/Santiago" });
const StatusBadge = ({ status }: { status: RestaurantSummary["status"] }) => <span className={"fd-badge " + RESTAURANT_STATUS[status].badge}>{RESTAURANT_STATUS[status].text}</span>;

/** Restaurantes de la app: buscar, ver la ficha con sus pausas y, para Supervisión y Administración, pausar. */
export function RestaurantsView({ role, initialId, onOpenOrders }: { role: Role; initialId: number | null; onOpenOrders: (owner: OrderOwner) => void }) {
  const [listing, setListing] = useState<Listing | null>(null);
  const [text, setText] = useState("");
  const [search, setSearch] = useState({ q: "", page: 0 });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<ShownError | null>(null);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [restaurant, setRestaurant] = useState<Restaurant | null>(null);
  const [detailError, setDetailError] = useState<ShownError | null>(null);
  const [dialog, setDialog] = useState<Kind | null>(null);
  // Última búsqueda y ficha solicitadas: una respuesta atrasada no pisa lo que el ejecutivo abrió después.
  const searching = useRef(0);
  const opened = useRef<number | null>(null);

  async function load(q: string, page: number) {
    const turn = ++searching.current;
    setLoading(true);
    setError(null);
    try {
      const data = await request<Listing>("/api/restaurants?" + new URLSearchParams({ q, page: String(page) }));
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
    setSelectedId(id);
    setRestaurant(null);
    setDetailError(null);
    await refreshDetail(id);
  }
  async function refreshDetail(id: number) {
    try {
      const data = await request<Restaurant>("/api/restaurants/" + id);
      if (opened.current === id) show(data);
    } catch (cause) {
      if (opened.current === id) setDetailError(toShownError(cause));
    }
  }
  /** Muestra la ficha y deja al día su fila en la lista. */
  function show(data: Restaurant) {
    setRestaurant(data);
    setDetailError(null);
    setListing((current) => current && { ...current, items: current.items.map((item) => (item.id === data.id ? data : item)) });
  }
  useEffect(() => {
    void load("", 0);
    if (initialId) void open(initialId);
  }, []);

  if (!listing && !restaurant) {
    if (error) return <><ErrorNotice error={error} /><button type="button" className="fd-button" onClick={() => void load("", 0)}>Reintentar</button></>;
    return <div className="fd-loading">Cargando restaurantes…</div>;
  }
  if (listing && !listing.enabled)
    return (
      <div className="fd-empty">
        <Store />
        La conexión con los restaurantes no está configurada. Define FLASHDROP_CATALOG_URL y FLASHDROP_INTERNAL_API_KEY en el servidor del portal.
      </div>
    );
  const paused = restaurant?.status === "PAUSADO";
  return (
    <>
      <div className="fd-section-head">
        <div>
          <h1>Restaurantes</h1>
          <p>Busca por nombre o número de id para ver su estado, su horario y las pausas que aplicó soporte.</p>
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
        <input className="fd-search" aria-label="Buscar restaurante" placeholder="Nombre o id del restaurante" maxLength={100} value={text} onChange={(event) => setText(event.target.value)} />
        <button type="submit" className="fd-button primary" disabled={loading}><Search size={16} /> Buscar</button>
        {search.q && <button type="button" className="fd-button" disabled={loading} onClick={() => { setText(""); void load("", 0); }}>Ver todos</button>}
      </form>
      <div className="fd-ticket-layout">
        <div>
          <div className="fd-ticket-list">
            {listing?.items.length === 0 && <div className="fd-empty">{search.q ? "Ningún restaurante coincide con «" + search.q + "»." : "No hay restaurantes registrados."}</div>}
            {listing?.items.map((item) => (
              <button type="button" key={item.id} className={"fd-card fd-ticket-item" + (item.id === selectedId ? " selected" : "")} onClick={() => void open(item.id)}>
                <div className="fd-card-head">
                  <StatusBadge status={item.status} />
                  <small>Id {item.id}</small>
                </div>
                <h3>{item.name}</h3>
                <div className="fd-meta">{item.address ?? "Sin dirección"}{item.status === "PAUSADO" ? " · pausado " + pauseLimit(item.pausedUntil) : ""}</div>
              </button>
            ))}
          </div>
          {listing && listing.totalPages > 1 && (
            <div className="fd-pager">
              <button type="button" className="fd-button" disabled={loading || search.page === 0} onClick={() => void load(search.q, search.page - 1)}>Anterior</button>
              <span>Página {search.page + 1} de {listing.totalPages} · {listing.total} restaurantes</span>
              <button type="button" className="fd-button" disabled={loading || search.page + 1 >= listing.totalPages} onClick={() => void load(search.q, search.page + 1)}>Siguiente</button>
            </div>
          )}
        </div>
        <div className="fd-ticket-detail">
          {!selectedId && <div className="fd-empty">Selecciona un restaurante para ver su ficha.</div>}
          {detailError && (
            <>
              <ErrorNotice error={detailError} prefix="No se pudo cargar la ficha: " />
              <button type="button" className="fd-button" onClick={() => selectedId && void open(selectedId)}>Reintentar</button>
            </>
          )}
          {selectedId && !restaurant && !detailError && <div className="fd-meta">Cargando la ficha…</div>}
          {restaurant && (
            <article className="fd-card" aria-label={"Ficha de " + restaurant.name}>
              <div className="fd-card-head">
                <StatusBadge status={restaurant.status} />
                <small>Id {restaurant.id}</small>
              </div>
              <h3>{restaurant.name}</h3>
              <div className="fd-meta">{restaurant.address ?? "Sin dirección"}</div>
              {paused && <div className="fd-error fd-spaced">Pausado por soporte {pauseLimit(restaurant.pausedUntil)}: {restaurant.pauseReason ?? "sin motivo registrado"}</div>}
              <div className="fd-card-actions">
                <button type="button" className="fd-button" onClick={() => onOpenOrders({ kind: "restaurantId", id: restaurant.id, name: restaurant.name })}>Ver sus pedidos</button>
                {SUPPORT_ACTION_ROLES.includes(role) && (
                  <button type="button" className={"fd-button" + (paused ? "" : " danger")} onClick={() => setDialog(paused ? "resume" : "pause")}>{paused ? "Reanudar" : "Pausar"}</button>
                )}
              </div>
              <div className="fd-order-grid fd-spaced">
                <div className="fd-order-box">
                  <h4>Horario</h4>
                  {restaurant.hours.length === 0
                    ? <div className="fd-meta">Sin horario configurado.</div>
                    : <dl className="fd-kv">{weekHours(restaurant.hours).map((day) => <React.Fragment key={day.name}><dt>{day.name}</dt><dd>{day.text}</dd></React.Fragment>)}</dl>}
                </div>
                <div className="fd-order-box">
                  <h4>Pausas de soporte</h4>
                  {restaurant.history.length === 0 && <div className="fd-meta">Soporte nunca ha pausado este restaurante.</div>}
                  <ol className="fd-timeline">
                    {restaurant.history.map((item) => (
                      <li key={item.id} className={item.action === "PAUSE" ? "bad" : "ok"}>
                        {item.at && <small>{when(item.at)}</small>}
                        <span>{pauseTitle(item)}</span>
                        {item.reason && <em>{item.reason}</em>}
                      </li>
                    ))}
                  </ol>
                </div>
              </div>
              <MetricsBox key={restaurant.id} restaurantId={restaurant.id} />
            </article>
          )}
        </div>
      </div>
      {dialog && restaurant && (
        <PauseDialog
          kind={dialog}
          restaurant={restaurant}
          onClose={(refresh) => {
            setDialog(null);
            if (refresh) void refreshDetail(restaurant.id);
          }}
          onDone={(data) => {
            setDialog(null);
            if (opened.current === data.id) show(data);
          }}
        />
      )}
    </>
  );
}

type MetricsState = { status: "loading" } | { status: "off" } | { status: "error"; error: ShownError } | { status: "ready"; data: RestaurantMetrics };

/** Pedidos, rechazos y cancelaciones del periodo. Si falla, la ficha sigue igual y solo este cuadro muestra el error. */
function MetricsBox({ restaurantId }: { restaurantId: number }) {
  const [days, setDays] = useState(30);
  const [state, setState] = useState<MetricsState>({ status: "loading" });
  const turn = useRef(0);
  async function load(period: number) {
    const current = ++turn.current;
    setDays(period);
    setState({ status: "loading" });
    try {
      const data = await request<RestaurantMetrics & { enabled: boolean }>("/api/restaurants/" + restaurantId + "/metrics?days=" + period);
      if (current === turn.current) setState(data.enabled ? { status: "ready", data } : { status: "off" });
    } catch (cause) {
      if (current === turn.current) setState({ status: "error", error: toShownError(cause) });
    }
  }
  useEffect(() => void load(30), []);
  if (state.status === "off") return null;
  const list = (items: RestaurantMetrics["rejectionReasons"]) => (
    <ul className="fd-plain-list">{items.map((item) => <li key={item.reason}><span>{reasonLabel(item.reason)}</span><b>{item.count}</b></li>)}</ul>
  );
  return (
    <div className="fd-order-box fd-spaced" aria-label="Métricas de pedidos">
      <h4 className="fd-order-title">
        Pedidos de los últimos {days} días
        <select aria-label="Periodo" value={days} disabled={state.status === "loading"} onChange={(event) => void load(Number(event.target.value))}>
          {[7, 30, 90].map((value) => <option key={value} value={value}>{value} días</option>)}
        </select>
      </h4>
      {state.status === "loading" && <div className="fd-meta">Cargando métricas…</div>}
      {state.status === "error" && (
        <>
          <ErrorNotice error={state.error} prefix="No se pudieron cargar las métricas: " />
          <button type="button" className="fd-button" onClick={() => void load(days)}>Reintentar</button>
        </>
      )}
      {state.status === "ready" && (
        <>
          <dl className="fd-kv fd-kv-wide">
            <dt>Pedidos</dt><dd>{state.data.totalOrders}</dd>
            <dt>Rechazados</dt><dd>{state.data.rejectedOrders}{state.data.totalOrders ? " (" + percent(state.data.rejectionRate) + " del total)" : ""}</dd>
            <dt>Cancelados</dt><dd>{state.data.cancelledOrders}</dd>
          </dl>
          {state.data.totalOrders === 0 && <div className="fd-meta">Sin pedidos pagados en este periodo.</div>}
          {state.data.rejectionReasons.length > 0 && <><h4>Por qué rechaza</h4>{list(state.data.rejectionReasons)}</>}
          {state.data.cancelReasons.length > 0 && <><h4 className="fd-spaced">Por qué se cancelaron</h4>{list(state.data.cancelReasons)}</>}
          <div className="fd-meta fd-spaced">No cuenta los pedidos que nunca se pagaron, porque el restaurante no llegó a verlos.</div>
        </>
      )}
    </div>
  );
}

function PauseDialog({ kind, restaurant, onClose, onDone }: { kind: Kind; restaurant: Restaurant; onClose: (refresh: boolean) => void; onDone: (data: Restaurant) => void }) {
  const [reason, setReason] = useState("");
  const [duration, setDuration] = useState<PauseDuration | "">("");
  const { send, busy, locked, uncertain, error } = useSafeAction<Restaurant>("/api/restaurants/" + restaurant.id + "/" + kind, onDone);
  const pause = kind === "pause";
  const close = () => onClose(uncertain || error !== null);
  return (
    <div className="fd-overlay" role="dialog" aria-modal="true" aria-labelledby="restaurant-action-title">
      <form
        className="fd-dialog"
        onSubmit={(event) => {
          event.preventDefault();
          void send({ reason: reason.trim(), ...(pause ? { duration } : {}) });
        }}
      >
        <div className="fd-dialog-head">
          <h2 id="restaurant-action-title">{pause ? "Pausar " : "Reanudar "}{restaurant.name}</h2>
          <button type="button" className="fd-icon" aria-label="Cerrar" disabled={busy} onClick={close}><X size={20} /></button>
        </div>
        <div className="fd-form-body">
          <p className="fd-notice">
            {pause
              ? "Los clientes lo verán cerrado y no recibirá pedidos nuevos. Los pedidos que ya tiene siguen su curso. El dueño podrá ver el motivo que escribas."
              : "Termina la pausa. Solo quedará abierto si está dentro de su horario y el dueño no lo cerró."}
          </p>
          {pause && (
            <label className="fd-field">
              <span>Por cuánto tiempo</span>
              <select autoFocus required value={duration} disabled={locked} onChange={(event) => setDuration(event.target.value as PauseDuration)}>
                <option value="">Seleccionar</option>
                {Object.entries(DURATION).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
              </select>
            </label>
          )}
          <label className="fd-field">
            <span>Motivo (10 a 500 caracteres; queda en la auditoría)</span>
            <textarea autoFocus={!pause} required minLength={10} maxLength={500} value={reason} disabled={locked} onChange={(event) => setReason(event.target.value)} />
          </label>
          <ErrorNotice error={error} />
          {uncertain && <p className="fd-meta">No sabemos si alcanzó a aplicarse. Puedes reintentar sin riesgo: es la misma operación y no se ejecuta dos veces.</p>}
        </div>
        <div className="fd-dialog-foot">
          <button type="button" className="fd-button" disabled={busy} onClick={close}>Cancelar</button>
          <button type="submit" className={"fd-button " + (pause ? "danger" : "primary")} disabled={busy || reason.trim().length < 10 || (pause && !duration)}>
            {busy ? "Guardando…" : uncertain ? "Reintentar" : pause ? "Pausar" : "Reanudar"}
          </button>
        </div>
      </form>
    </div>
  );
}
