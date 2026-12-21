import React, { useEffect, useRef, useState } from "react";
import {
  Activity,
  ArrowRight,
  Bike,
  ClipboardList,
  Download,
  FileText,
  Landmark,
  LogOut,
  RefreshCw,
  ShieldCheck,
  Store,
  Users,
  X,
  Smartphone,
} from "lucide-react";
import { OrderTriageView } from "./components/OrderTriageView";
import { AppTicketsView } from "./components/AppTicketsView";
import { CouriersView } from "./components/CouriersView";
import { RestaurantsView } from "./components/RestaurantsView";
import {
  APP_DATA_ROLES,
  can,
  CLP,
  ROLE_LABELS,
  STAGE_LABELS,
  type Action,
  type Role,
  type Snapshot,
  type User,
  type V1Order,
  type Stage,
} from "./v1/model";
import { request, RequestError, setCsrf } from "./v1/api";
import { TotpSetup } from "./components/TotpSetup";
import "./v1/style.css";

type Values = Record<string, string | number | boolean>;
type Field = {
  key: string;
  label: string;
  type?:
    | "text"
    | "number"
    | "email"
    | "password"
    | "datetime-local"
    | "month"
    | "checkbox"
    | "select";
  options?: { value: string; label: string }[];
  value?: string | number | boolean;
  required?: boolean;
};
type Form = {
  title: string;
  action: Action;
  defaults?: Values;
  fields?: Field[];
  preview?: (values: Values) => string;
};
type Auth = { user?: User; csrf?: string; needsSetup: boolean; totpSetupRequired?: boolean };
const options = (values: Record<string, string>) =>
  Object.entries(values).map(([value, label]) => ({ value, label }));
const date = (value: number | string) =>
  new Date(value).toLocaleString("es-CL", { timeZone: "America/Santiago" });
const status = (value: string) => value.replaceAll("_", " ");
const reasonField: Field = {
  key: "reason",
  label: "Motivo y evidencia o referencia del caso",
  required: true,
};
const orderOptions = (snapshot: Snapshot) =>
  snapshot.orders.map((order) => ({
    value: order.id,
    label: order.id + " · " + order.merchant.name,
  }));

function ActionForm({
  form,
  revision,
  onClose,
  onSaved,
}: {
  form: Form;
  revision: number;
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const fields = [...(form.fields || []), reasonField];
  const [values, setValues] = useState<Values>(() => ({
    ...form.defaults,
    ...Object.fromEntries(
      fields.map((field) => [
        field.key,
        field.value ?? (field.type === "checkbox" ? false : ""),
      ]),
    ),
  }));
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [uncertain, setUncertain] = useState(false);
  const attempt = useRef<{ body: unknown; key: string } | null>(null);
  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError("");
    if (!attempt.current) {
      const payload = { ...values };
      for (const field of fields) {
        if (field.type === "number")
          payload[field.key] = Number(values[field.key]);
        if (field.type === "datetime-local" && values[field.key])
          payload[field.key] = new Date(
            String(values[field.key]),
          ).toISOString();
      }
      attempt.current = {
        key: crypto.randomUUID(),
        body: { action: form.action, revision, payload },
      };
    }
    try {
      await request(
        "/api/commands",
        "POST",
        attempt.current.body,
        attempt.current.key,
      );
      await onSaved();
      onClose();
    } catch (error) {
      const failure = error as RequestError;
      setError(failure.message);
      if (failure.status === 0) setUncertain(true);
      else {
        attempt.current = null;
        setUncertain(false);
        if (failure.status === 409) await onSaved();
      }
    } finally {
      setBusy(false);
    }
  }
  return (
    <div
      className="fd-overlay"
      role="dialog"
      aria-modal="true"
      aria-labelledby="action-title"
    >
      <form className="fd-dialog" onSubmit={submit}>
        <div className="fd-dialog-head">
          <h2 id="action-title">{form.title}</h2>
          <button
            type="button"
            className="fd-icon"
            aria-label="Cerrar formulario"
            disabled={busy}
            onClick={onClose}
          >
            <X size={20} />
          </button>
        </div>
        <div className="fd-form-body">
          {fields.map((field) => (
            <label
              key={field.key}
              className={field.type === "checkbox" ? "fd-check" : "fd-field"}
            >
              {field.type === "checkbox" ? (
                <>
                  <input
                    aria-label={field.label}
                    type="checkbox"
                    checked={Boolean(values[field.key])}
                    disabled={busy || uncertain}
                    onChange={(event) =>
                      setValues({
                        ...values,
                        [field.key]: event.target.checked,
                      })
                    }
                  />
                  <span>{field.label}</span>
                </>
              ) : (
                <>
                  <span>{field.label}</span>
                  {field.type === "select" ? (
                    <select
                      aria-label={field.label}
                      value={String(values[field.key])}
                      required={field.required !== false}
                      disabled={busy || uncertain}
                      onChange={(event) =>
                        setValues({
                          ...values,
                          [field.key]: event.target.value,
                        })
                      }
                    >
                      <option value="">Seleccionar</option>
                      {field.options?.map((option) => (
                        <option key={option.value} value={option.value}>
                          {option.label}
                        </option>
                      ))}
                    </select>
                  ) : field.key === "reason" ? (
                    <textarea
                      aria-label={field.label}
                      value={String(values[field.key])}
                      minLength={3}
                      maxLength={3000}
                      required
                      disabled={busy || uncertain}
                      onChange={(event) =>
                        setValues({
                          ...values,
                          [field.key]: event.target.value,
                        })
                      }
                    />
                  ) : (
                    <input
                      aria-label={field.label}
                      type={field.type || "text"}
                      value={String(values[field.key])}
                      min={field.type === "number" ? 0 : undefined}
                      minLength={field.type === "password" ? 12 : undefined}
                      maxLength={field.type === "password" ? 200 : 500}
                      required={field.required !== false}
                      disabled={busy || uncertain}
                      onChange={(event) =>
                        setValues({
                          ...values,
                          [field.key]: event.target.value,
                        })
                      }
                    />
                  )}
                </>
              )}
            </label>
          ))}
          {form.preview && <p className="fd-notice">{form.preview(values)}</p>}
          {error && (
            <p className="fd-error" role="alert">
              {error}
            </p>
          )}
          {uncertain && (
            <p>
              Se conservaron la solicitud y su clave para recuperar el resultado
              sin duplicarla.
            </p>
          )}
        </div>
        <div className="fd-dialog-foot">
          <button
            type="button"
            className="fd-button"
            disabled={busy}
            onClick={onClose}
          >
            Cerrar
          </button>
          <button className="fd-button primary" disabled={busy}>
            {busy
              ? "Guardando…"
              : uncertain
                ? "Consultar / reintentar"
                : "Confirmar registro"}
          </button>
        </div>
      </form>
    </div>
  );
}

function Login({
  auth,
  onReady,
}: {
  auth: Auth;
  onReady: (auth: Auth) => void;
}) {
  const [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    // La contraseña fue correcta y la cuenta tiene 2FA: se pide además el código de la app.
    [needCode, setNeedCode] = useState(false);
  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    setError("");
    const data = Object.fromEntries(new FormData(event.currentTarget));
    try {
      onReady(
        await request<Auth>(
          auth.needsSetup ? "/api/setup" : "/api/login",
          "POST",
          data,
        ),
      );
    } catch (error) {
      const failure = error as RequestError;
      if (failure.data?.totpRequired) setNeedCode(true);
      setError(failure.message);
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className="fd-login">
      <div className="fd-login-story">
        <div className="fd-logo">
          <Activity /> FlashDrop <span>OPS</span>
        </div>
        <span className="fd-eyebrow">CENTRO DE OPERACIONES · V1 LOCAL</span>
        <h1>
          Cada pedido.
          <br />
          Una decisión
          <br />
          <em>bien resuelta.</em>
        </h1>
        <p>
          Administración y soporte conectados por un mismo historial. Operación,
          supervisión y finanzas con responsabilidades claras.
        </p>
        <div className="fd-login-tags">
          <span>Sesiones por usuario</span>
          <span>Datos persistentes</span>
          <span>Permisos por perfil</span>
        </div>
      </div>
      <form className="fd-login-card" onSubmit={submit}>
        <span className="fd-eyebrow">FLASHDROP / ACCESO INTERNO</span>
        <h2>
          {auth.needsSetup ? "Configura tu panel" : "Bienvenido de nuevo"}
        </h2>
        <p>
          {auth.needsSetup
            ? "Crea la primera cuenta de Administración. Desde Personal podrás dar acceso al equipo."
            : "Ingresa con la cuenta que te asignó Administración."}
        </p>
        {auth.needsSetup && (
          <label className="fd-field">
            <span>Nombre</span>
            <input name="name" required minLength={2} autoComplete="name" />
          </label>
        )}
        <label className="fd-field">
          <span>Correo</span>
          <input
            name="email"
            type="email"
            required
            autoComplete="username"
            // Otra cuenta puede no tener 2FA: se vuelve a preguntar al servidor.
            onChange={() => needCode && setNeedCode(false)}
          />
        </label>
        <label className="fd-field">
          <span>Contraseña</span>
          <input
            name="password"
            type="password"
            required
            minLength={auth.needsSetup ? 12 : 1}
            maxLength={200}
            autoComplete={auth.needsSetup ? "new-password" : "current-password"}
          />
        </label>
        {needCode && (
          <label className="fd-field">
            <span>Código de verificación (6 dígitos de tu app de autenticación)</span>
            <input
              name="code"
              required
              autoFocus
              inputMode="numeric"
              pattern="[0-9 ]{6,7}"
              maxLength={7}
              autoComplete="one-time-code"
            />
          </label>
        )}
        {auth.needsSetup && <><label className="fd-field"><span>Código de instalación mostrado en la terminal</span><input name="setupToken" type="password" required maxLength={256} autoComplete="off" /></label><small>Usa al menos 12 caracteres para la contraseña.</small></>}
        {error && (
          <p className="fd-error" role="alert">
            {error}
          </p>
        )}
        <button className="fd-button primary" disabled={busy}>
          {busy
            ? "Verificando…"
            : auth.needsSetup
              ? "Crear Administración"
              : "Ingresar al panel"}
          <ArrowRight size={17} />
        </button>
        <div className="fd-local-note">
          <ShieldCheck size={18} />
          <span>
            Entorno local con pedidos de ejemplo. La integración de pagos está
            pendiente.
          </span>
        </div>
      </form>
    </div>
  );
}

type Tab =
  | "campanas"
  | "cortesias"
  | "triage"
  | "incidentes"
  | "reportes_app"
  | "repartidores"
  | "restaurantes"
  | "aprobaciones"
  | "finanzas"
  | "participantes"
  | "personal"
  | "auditoria"
  | "metricas";
export default function App() {
  const [auth, setAuth] = useState<Auth | null>(null),
    [snapshot, setSnapshot] = useState<Snapshot | null>(null);
  const [tab, setTab] = useState<Tab>("triage"),
    [form, setForm] = useState<Form | null>(null),
    [orderId, setOrderId] = useState<string | null>(null),
    // Activación voluntaria del 2FA desde la barra superior.
    [totpOpen, setTotpOpen] = useState(false),
    // Ficha a mostrar al llegar desde el pedido de un reporte.
    [courierId, setCourierId] = useState<number | null>(null),
    [restaurantId, setRestaurantId] = useState<number | null>(null);
  const [error, setError] = useState(""),
    [busy, setBusy] = useState(false),
    [query, setQuery] = useState("");
  async function load() {
    try {
      const data = await request<Snapshot>("/api/snapshot");
      setSnapshot(data);
    } catch (error) {
      const failure = error as RequestError;
      if (failure.status === 401) {
        setAuth({ needsSetup: false });
        setTotpOpen(false);
        setSnapshot(null);
        setForm(null);
        setOrderId(null);
      } else if (failure.status === 403 && failure.data?.totpSetupRequired) {
        setAuth((current) => (current ? { ...current, totpSetupRequired: true } : current));
        setSnapshot(null);
      } else throw error;
    }
  }
  useEffect(() => {
    request<Auth>("/api/session")
      .then((value) => {
        setCsrf(value.csrf || "");
        setAuth(value);
        if (value.user && !value.totpSetupRequired) load().catch((error) => setError(error.message));
      })
      .catch((error) => setError(error.message));
  }, []);
  useEffect(() => {
    if (!auth?.user || auth.totpSetupRequired) return;
    const timer = setInterval(
      () => load().catch((error) => setError(error.message)),
      10000,
    );
    return () => clearInterval(timer);
  }, [auth?.user?.id, auth?.totpSetupRequired]);
  const role = snapshot?.user.role || auth?.user?.role;
  const navigation: {
    id: Tab;
    label: string;
    icon: React.ElementType;
    roles: readonly Role[];
    /** Módulo que trabaja con datos locales de ejemplo: solo se muestra en modo demostración. */
    demo?: boolean;
  }[] = [
    {
      id: "triage", demo: true,
      label: "Triage y pedidos",
      icon: Activity,
      roles: ["atencion", "operaciones", "supervision", "admin"],
    },
    {
      id: "incidentes", demo: true,
      label: "Incidentes",
      icon: ClipboardList,
      roles: ["atencion", "operaciones", "supervision", "admin"],
    },
    {
      id: "reportes_app",
      label: "Reportes de la app",
      icon: Smartphone,
      roles: APP_DATA_ROLES,
    },
    { id: "repartidores", label: "Repartidores", icon: Bike, roles: APP_DATA_ROLES },
    { id: "restaurantes", label: "Restaurantes", icon: Store, roles: APP_DATA_ROLES },
    {
      id: "aprobaciones", demo: true,
      label: "Aprobaciones",
      icon: ShieldCheck,
      roles: ["operaciones", "supervision"],
    },
    {
      id: "finanzas", demo: true,
      label: "Finanzas",
      icon: Landmark,
      roles: ["atencion", "operaciones", "supervision", "admin", "finanzas"],
    },
    { id: "campanas", demo: true, label: "Campañas", icon: Store, roles: ["admin"] },
    {
      id: "cortesias", demo: true,
      label: "Cortesías",
      icon: ShieldCheck,
      roles: ["atencion", "supervision", "admin"],
    },
    {
      id: "participantes", demo: true,
      label: "Participantes",
      icon: Store,
      roles: ["admin"],
    },
    {
      id: "personal",
      label: "Personal y accesos",
      icon: Users,
      roles: ["admin"],
    },
    {
      id: "auditoria",
      label: "Auditoría",
      icon: FileText,
      roles: ["admin", "supervision"],
    },
    {
      id: "metricas", demo: true,
      label: "Métricas",
      icon: Activity,
      roles: ["admin", "finanzas", "analisis", "supervision"],
    },
  ];
  // Fuera del modo demostración solo quedan los módulos conectados a datos reales.
  const visible = navigation.filter(
    (item) => role && item.roles.includes(role) && (!item.demo || snapshot?.demoMode),
  );
  const active = visible.some((item) => item.id === tab) ? tab : visible[0]?.id;
  function open(value: Form) {
    setOrderId(null);
    setForm(value);
  }
  function action(label: string, value: Form) {
    return role && can(role, value.action) ? (
      <button type="button" className="fd-button" onClick={() => open(value)}>
        {label}
      </button>
    ) : null;
  }
  async function refresh() {
    setBusy(true);
    setError("");
    try {
      await load();
    } catch (error) {
      setError((error as Error).message);
    } finally {
      setBusy(false);
    }
  }
  /** Cierra la sesión; si falla, lanza el error para que quien llama lo muestre. */
  async function endSession() {
    try {
      await request("/api/logout", "POST", {});
    } catch (error) {
      // 401: la sesión ya no existe en el servidor (expiró o se revocó); basta con volver al acceso.
      if ((error as RequestError).status !== 401) throw error;
    }
    setCsrf("");
    setTotpOpen(false);
    setAuth({ needsSetup: false });
    setSnapshot(null);
    setForm(null);
    setOrderId(null);
  }
  async function logout() {
    try {
      await endSession();
    } catch (error) {
      setError((error as Error).message);
    }
  }
  function exportAudit() {
    if (!snapshot) return;
    const escape = (value: unknown) => {
      const raw = String(value ?? "");
      const safe = /^[=+@\-\t\r]/.test(raw) ? "'" + raw : raw;
      return '"' + safe.replaceAll('"', '""') + '"';
    };
    const rows = [
      ["Fecha", "Actor", "Acción", "Entidad", "Motivo", "Hash"],
      ...snapshot.audit.map((item) => [
        date(item.at),
        item.actor,
        item.action,
        item.entity,
        item.reason,
        item.hash,
      ]),
    ];
    const blob = new Blob(
      ["\uFEFF" + rows.map((row) => row.map(escape).join(";")).join("\r\n")],
      { type: "text/csv;charset=utf-8" },
    );
    const url = URL.createObjectURL(blob),
      link = document.createElement("a");
    link.href = url;
    link.download = "flashdrop-auditoria.csv";
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  if (!auth)
    return (
      <div className="fd-loading">{error || "Conectando con FlashDrop…"}</div>
    );
  if (!auth.user)
    return (
      <Login
        auth={auth}
        onReady={(value) => {
          setCsrf(value.csrf || "");
          setAuth(value);
          setTotpOpen(false);
          if (!value.totpSetupRequired) load().catch((error) => setError(error.message));
        }}
      />
    );
  if (auth.totpSetupRequired || (totpOpen && !auth.user.totp))
    return (
      <TotpSetup
        required={Boolean(auth.totpSetupRequired)}
        onDone={() => {
          setTotpOpen(false);
          setAuth({ ...auth, totpSetupRequired: false, user: auth.user && { ...auth.user, totp: true } });
          load().catch((error) => setError(error.message));
        }}
        onCancel={() => setTotpOpen(false)}
        onLogout={endSession}
      />
    );
  if (!snapshot)
    return (
      <div className="fd-loading">
        {error || "Cargando operación…"}
        <button className="fd-button" onClick={refresh}>
          Reintentar
        </button>
      </div>
    );
  const currentOrder = snapshot.orders.find((item) => item.id === orderId);
  const fieldsOrder: Field = {
    key: "orderId",
    label: "Pedido",
    type: "select",
    options: orderOptions(snapshot),
  };
  const title =
    visible.find((item) => item.id === active)?.label || "Operación";
  return (
    <div className="fd-app">
      <aside className="fd-sidebar">
        <div className="fd-logo">
          <Activity />
          FlashDrop <span>OPS</span>
        </div>
        <div className="fd-nav-label">ESPACIO DE TRABAJO</div>
        <nav>
          {visible.map((item) => (
            <button
              key={item.id}
              className={item.id === active ? "selected" : ""}
              onClick={() => {
                setTab(item.id);
                setQuery("");
              }}
            >
              <item.icon size={18} />
              <span>{item.label}</span>
              {item.id === "incidentes" && snapshot.metrics.incidents > 0 && (
                <b aria-hidden="true">{snapshot.metrics.incidents}</b>
              )}
            </button>
          ))}
        </nav>
        <div className="fd-sidebar-bottom">
          <span className="fd-online" />
          {snapshot.demoMode ? (
            <>Servidor local activo<small>Datos de ejemplo persistentes</small></>
          ) : (
            <>Portal de soporte<small>Conectado a FlashDrop</small></>
          )}
        </div>
      </aside>
      <div className="fd-main">
        <header className="fd-topbar">
          <div>
            <span className="fd-breadcrumb">FlashDrop / Operaciones</span>
            <strong>{title}</strong>
          </div>
          <div className="fd-top-actions">
            <span className="fd-user">
              <b>{snapshot.user.name}</b>
              <small>{ROLE_LABELS[snapshot.user.role]}</small>
            </span>
            {!snapshot.user.totp && (
              <button
                className="fd-button"
                title="Protege tu cuenta con un código de tu celular"
                onClick={() => setTotpOpen(true)}
              >
                <ShieldCheck size={16} /> Activar 2FA
              </button>
            )}
            <button
              className="fd-icon"
              aria-label="Actualizar datos"
              disabled={busy}
              onClick={refresh}
            >
              <RefreshCw size={18} className={busy ? "fd-spin" : ""} />
            </button>
            <button
              className="fd-icon"
              aria-label="Cerrar sesión"
              onClick={logout}
            >
              <LogOut size={18} />
            </button>
          </div>
        </header>
        <main className="fd-content">
          <div className="fd-environment">
            <span className="fd-dot" />
            {snapshot.demoMode ? "V1 local · modo demostración" : "Portal de soporte"}
            {snapshot.demoMode && <span>Persistencia SQLite · pagos pendientes de integración</span>}
          </div>
          {error && (
            <div className="fd-error" role="alert">
              {error}
            </div>
          )}
          {!active && (
            <div className="fd-empty">
              Tu perfil todavía no tiene módulos disponibles en el portal. Pide a Administración que revise tu acceso.
            </div>
          )}
          {snapshot.demoMode && <div className="fd-stats">
            {[
              [
                "Pedidos activos",
                snapshot.metrics.active,
                "En preparación y reparto",
              ],
              [
                "Incidentes abiertos",
                snapshot.metrics.incidents,
                "Atención y seguimiento",
              ],
              [
                "Devoluciones aprobadas",
                CLP(snapshot.metrics.approvedRefunds),
                "Pendientes de pasarela",
              ],
              [
                "Pagos manuales registrados",
                CLP(snapshot.metrics.paidPayouts),
                "Con comprobante de Finanzas",
              ],
            ].map(([label, value, detail]) => (
              <div className="fd-stat" key={label}>
                <span>{label}</span>
                <strong>{value}</strong>
                <small>{detail}</small>
              </div>
            ))}
          </div>}
          {active === "triage" && snapshot.demoMode && (
            <div
              style={{
                display: "flex",
                justifyContent: "flex-end",
                marginBottom: 12,
              }}
            >
              {action("Nuevo pedido de prueba", {
                title: "Crear escenario local para recorrer los flujos",
                action: "sample_order_create",
                fields: [
                  {
                    key: "templateId",
                    label: "Comanda de ejemplo",
                    type: "select",
                    options: orderOptions(snapshot),
                  },
                  {
                    key: "etaMinutes",
                    label: "Minutos hasta entrega original del escenario",
                    type: "number",
                    value: 25,
                  },
                ],
              })}
            </div>
          )}
          {active === "triage" && (
            <OrderTriageView
              orders={snapshot.orders}
              userRole={role === "admin" ? "admin" : "soporte"}
              onOpenResolutionModal={(order) => setOrderId(order.id)}
              onUpdateOrder={() => {}}
            />
          )}
          {active === "incidentes" && (
            <>
              <div className="fd-section-head">
                <div>
                  <h1>Gestión de incidentes</h1>
                  <p>
                    Un caso, un responsable y el siguiente paso documentado.
                  </p>
                </div>
                {action("Crear incidente", {
                  title: "Nuevo incidente",
                  action: "incident_create",
                  fields: [
                    fieldsOrder,
                    { key: "title", label: "Título" },
                    {
                      key: "category",
                      label: "Categoría",
                      type: "select",
                      options: options({
                        demora: "Demora",
                        entrega: "Entrega",
                        pedido_incorrecto: "Pedido incorrecto",
                        cobro: "Cobro",
                        acceso_cuenta: "Acceso a cuenta",
                      }),
                    },
                    {
                      key: "immediateRisk",
                      label: "Riesgo de seguridad · atención inmediata",
                      type: "checkbox",
                    },
                  ],
                })}
              </div>
              <input
                className="fd-search"
                aria-label="Buscar incidente"
                placeholder="Buscar por pedido, título o responsable"
                value={query}
                onChange={(event) => setQuery(event.target.value)}
              />
              <div className="fd-case-grid">
                {snapshot.incidents
                  .filter((item) =>
                    (
                      item.title +
                      " " +
                      item.orderId +
                      " " +
                      item.responsibleAgent
                    )
                      .toLowerCase()
                      .includes(query.toLowerCase()),
                  )
                  .map((item) => (
                    <article className="fd-card" key={item.id}>
                      <div className="fd-card-head">
                        <span
                          className={
                            "fd-badge " +
                            (item.status === "resuelto" ? "green" : "amber")
                          }
                        >
                          {status(item.status)}
                          {item.appealed ? " · apelación" : ""}
                        </span>
                        <small>{item.orderId}</small>
                      </div>
                      <h3>{item.title}</h3>
                      {item.slaEscalated && (
                        <div className="fd-error">
                          Objetivo de primera atención vencido · requiere
                          escalamiento
                        </div>
                      )}
                      <p>{item.description}</p>
                      <div className="fd-meta">
                        Responsable · {item.responsibleAgent || "Sin asignar"}
                      </div>
                      {item.resolution && (
                        <div className="fd-notice">
                          {item.resolution.solutionSummary}
                        </div>
                      )}
                      {item.nextFollowUp && (
                        <div className="fd-meta">
                          Seguimiento · {date(item.nextFollowUp)}
                        </div>
                      )}
                      {item.communications.slice(-2).map((note) => (
                        <div className="fd-note" key={note.id}>
                          {note.summary}
                          <small>{note.agent}</small>
                        </div>
                      ))}
                      <div className="fd-card-actions">
                        {["abierto", "en_atencion"].includes(item.status) &&
                          action("Tomar caso", {
                            title: "Tomar caso " + item.id,
                            action: "incident_take",
                            defaults: { id: item.id },
                          })}
                        {action("Registrar antecedente", {
                          title: "Antecedente y seguimiento",
                          action: "incident_note",
                          defaults: { id: item.id },
                          fields: [
                            {
                              key: "followUp",
                              label: "Próximo seguimiento",
                              type: "datetime-local",
                              required: false,
                            },
                          ],
                        })}
                        {["abierto", "en_atencion"].includes(item.status) &&
                          !item.appealed &&
                          action("Resolver", {
                            title: "Resolver incidente " + item.id,
                            action: "incident_resolve",
                            defaults: { id: item.id },
                          })}
                        {["resuelto", "cerrado"].includes(item.status) &&
                          !item.notifiedAt &&
                          action("Registrar notificación", {
                            title: "Notificación válida de resolución",
                            action: "incident_notify",
                            defaults: { id: item.id },
                            fields: [
                              {
                                key: "reference",
                                label:
                                  "Referencia del aviso enviado por canal externo",
                              },
                            ],
                          })}
                        {["resuelto", "cerrado"].includes(item.status) &&
                          action("Registrar apelación", {
                            title: "Apelación " + item.id,
                            action: "incident_appeal",
                            defaults: { id: item.id },
                            fields: [
                              {
                                key: "lateJustification",
                                label:
                                  "Excepción tardía justificada, si corresponde",
                                type: "checkbox",
                              },
                            ],
                          })}
                        {item.appealed &&
                          item.originalResolver !== snapshot.user.id &&
                          action("Revisar apelación", {
                            title: "Revisión independiente",
                            action: "incident_review",
                            defaults: { id: item.id },
                          })}
                      </div>
                    </article>
                  ))}
              </div>
            </>
          )}
          {active === "reportes_app" && <AppTicketsView me={snapshot.user.email} onOpenCourier={(id) => { setCourierId(id); setTab("repartidores"); }} onOpenRestaurant={(id) => { setRestaurantId(id); setTab("restaurantes"); }} />}
          {active === "repartidores" && <CouriersView role={snapshot.user.role} initialId={courierId} />}
          {active === "restaurantes" && <RestaurantsView role={snapshot.user.role} initialId={restaurantId} />}
          {active === "aprobaciones" && (
            <>
              <div className="fd-section-head">
                <div>
                  <h1>Autorizaciones de Supervisión</h1>
                  <p>
                    Excepciones de entrega y decisiones de pagos a repartidores.
                  </p>
                </div>
              </div>
              <div className="fd-card">
                <h3>Verificación excepcional de PIN</h3>
                {snapshot.pins.length === 0 ? (
                  <Empty text="Las solicitudes de Operaciones aparecerán aquí." />
                ) : (
                  snapshot.pins.map((item) => (
                    <div className="fd-list-row" key={item.id}>
                      <div>
                        <b>{item.orderId}</b>
                        <p>{item.reason}</p>
                        <span className="fd-badge">{status(item.status)}</span>
                      </div>
                      <div className="fd-card-actions">
                        {item.status === "pendiente" && (
                          <>
                            {action("Autorizar", {
                              title: "Autorizar excepción de entrega",
                              action: "pin_decide",
                              defaults: { id: item.id, approved: true },
                            })}
                            {action("Rechazar", {
                              title: "Rechazar excepción de entrega",
                              action: "pin_decide",
                              defaults: { id: item.id, approved: false },
                            })}
                          </>
                        )}
                      </div>
                    </div>
                  ))
                )}
              </div>
              <Payouts snapshot={snapshot} action={action} />
            </>
          )}
          {active === "finanzas" && (
            <>
              <div className="fd-section-head">
                <div>
                  <h1>Decisiones y seguimiento financiero</h1>
                  <p>
                    Importes aprobados, referencias de pago y ajustes a
                    comercios.
                  </p>
                </div>
              </div>
              <div className="fd-notice">
                Las devoluciones aprobadas quedan pendientes de la pasarela.
                Finanzas registra pagos manuales ejecutados por un canal externo
                y conserva su comprobante.
              </div>
              <div className="fd-card">
                <div className="fd-section-head">
                  <h3>Reembolsos</h3>
                  {action("Solicitar devolución", {
                    title: "Registrar devolución",
                    action: "refund_request",
                    fields: [
                      fieldsOrder,
                      {
                        key: "scope",
                        label: "Alcance",
                        type: "select",
                        value: "parcial",
                        options: options({
                          parcial: "Productos afectados",
                          total: "Pedido completo inutilizable",
                        }),
                      },
                      {
                        key: "amount",
                        label:
                          "Importe de comida afectada en CLP, solo parcial",
                        type: "number",
                        value: 0,
                      },
                      {
                        key: "disputed",
                        label: "Caso disputado · requiere Supervisión",
                        type: "checkbox",
                      },
                      {
                        key: "responsibility",
                        label: "Causa atribuida con evidencia",
                        type: "select",
                        value: "por_investigar",
                        options: options({
                          por_investigar: "Por investigar",
                          comercio: "Comercio",
                          repartidor: "Repartidor",
                          plataforma: "FlashDrop",
                        }),
                      },
                    ],
                  })}
                </div>
                {snapshot.refunds.length === 0 ? (
                  <Empty text="No hay solicitudes de devolución registradas." />
                ) : (
                  snapshot.refunds.map((item) => (
                    <div className="fd-list-row" key={item.id}>
                      <div>
                        <b>
                          {item.orderId} · {CLP(item.amount)}
                        </b>
                        <p>{item.reason}</p>
                        <span className="fd-badge">
                          {status(item.status)}
                          {item.disputed ? " · disputado" : ""}
                        </span>
                      </div>
                      <div>
                        {item.status === "en_revision" &&
                          (!item.disputed || role === "supervision") &&
                          action("Aprobar conforme a política", {
                            title: "Aprobar devolución " + CLP(item.amount),
                            action: "refund_approve",
                            defaults: { id: item.id },
                          })}
                        {item.status === "aprobado_pendiente_pasarela" &&
                          item.responsibility === "comercio" &&
                          !snapshot.adjustments.some(
                            (adjustment) => adjustment.refundId === item.id,
                          ) &&
                          action("Crear ajuste al comercio", {
                            title: "Ajuste documentado al comercio",
                            action: "adjustment_create",
                            defaults: { refundId: item.id },
                          })}
                      </div>
                    </div>
                  ))
                )}
              </div>
              <Payouts snapshot={snapshot} action={action} />
              <div className="fd-card">
                <h3>Ajustes al comercio</h3>
                {snapshot.adjustments.length === 0 ? (
                  <Empty text="Los ajustes documentados se notifican y pasan por una ventana de disputa de 7 días." />
                ) : (
                  snapshot.adjustments.map((item) => (
                    <div className="fd-list-row" key={item.id}>
                      <div>
                        <b>
                          {item.merchant} · {CLP(item.amount)}
                        </b>
                        <p>{item.reason}</p>
                        <span className="fd-badge">{status(item.status)}</span>
                        {item.notifiedAt && (
                          <small>
                            Notificación válida · {date(item.notifiedAt)}
                          </small>
                        )}
                      </div>
                      <div className="fd-card-actions">
                        {item.status === "notificacion_pendiente" &&
                          action("Registrar aviso válido", {
                            title: "Registrar notificación al comercio",
                            action: "adjustment_notify",
                            defaults: { id: item.id },
                            fields: [
                              {
                                key: "reference",
                                label: "Referencia de notificación válida",
                              },
                            ],
                          })}
                        {item.status === "notificado" &&
                          action("Registrar disputa", {
                            title: "Disputa del comercio",
                            action: "adjustment_dispute",
                            defaults: { id: item.id },
                          })}
                        {item.status === "disputado" &&
                          action("Resolver disputa", {
                            title: "Resolver ajuste disputado",
                            action: "adjustment_decide",
                            defaults: { id: item.id },
                            fields: [
                              {
                                key: "amount",
                                label:
                                  "Cargo confirmado en CLP, cero para revertir",
                                type: "number",
                                value: item.amount,
                              },
                            ],
                          })}
                      </div>
                    </div>
                  ))
                )}
              </div>
              <div className="fd-card">
                <div className="fd-section-head">
                  <h3>Cierres y cuentas por cobrar</h3>
                  {action("Registrar cierre mensual", {
                    title: "Conciliar ajustes firmes al cierre mensual",
                    action: "settlement_close",
                    fields: [
                      { key: "period", label: "Período", type: "month" },
                      { key: "merchant", label: "RUT del comercio" },
                      {
                        key: "availableBalance",
                        label: "Saldo disponible verificado en CLP",
                        type: "number",
                        value: 0,
                      },
                      {
                        key: "reference",
                        label: "Referencia del saldo y cierre",
                      },
                    ],
                  })}
                </div>
                {snapshot.settlements.length === 0 ? (
                  <Empty text="Los ajustes firmes se concilian al cierre de mes." />
                ) : (
                  snapshot.settlements.map((item) => (
                    <div className="fd-list-row" key={item.id}>
                      <div>
                        <b>
                          {item.period} · {item.merchant}
                        </b>
                        <p>
                          Aplicado {CLP(item.applied)} · Cuenta por cobrar{" "}
                          {CLP(item.receivable)}
                        </p>
                        {item.agreement && <p>{item.agreement}</p>}
                      </div>
                      {item.receivable > 0 &&
                        action("Registrar acuerdo", {
                          title: "Acuerdo de pago o arrastre",
                          action: "receivable_agree",
                          defaults: { id: item.id },
                        })}
                    </div>
                  ))
                )}
              </div>
            </>
          )}
          {active === "campanas" && (
            <>
              <div className="fd-section-head">
                <div>
                  <h1>Promociones de comida</h1>
                  <p>Una campaña por pedido y un financiador documentado.</p>
                </div>
                {action("Crear campaña", {
                  title: "Nueva promoción",
                  action: "campaign_create",
                  fields: [
                    { key: "name", label: "Nombre de campaña" },
                    {
                      key: "financier",
                      label: "Financiador",
                      type: "select",
                      value: "flashdrop",
                      options: options({
                        flashdrop: "FlashDrop",
                        comercio: "Comercio",
                      }),
                    },
                    {
                      key: "merchant",
                      label: "RUT del comercio, si financia",
                      required: false,
                    },
                    {
                      key: "approvalReference",
                      label:
                        "Referencia de aprobación del comercio, si financia",
                      required: false,
                    },
                    {
                      key: "type",
                      label: "Tipo de descuento",
                      type: "select",
                      value: "fijo",
                      options: options({
                        fijo: "Monto fijo CLP",
                        porcentaje: "Porcentaje",
                      }),
                    },
                    {
                      key: "value",
                      label: "Monto CLP o porcentaje",
                      type: "number",
                    },
                    {
                      key: "minimum",
                      label: "Compra mínima de comida en CLP",
                      type: "number",
                      value: 0,
                    },
                    {
                      key: "cap",
                      label:
                        "Tope del descuento CLP, cero para monto fijo sin tope adicional",
                      type: "number",
                      value: 0,
                    },
                    {
                      key: "startsAt",
                      label: "Inicio de vigencia",
                      type: "datetime-local",
                    },
                    {
                      key: "endsAt",
                      label: "Fin de vigencia",
                      type: "datetime-local",
                    },
                  ],
                })}
              </div>
              <div className="fd-notice">
                Las promociones se configuran para el checkout de la app del
                cliente. Cada campaña conserva financiador, vigencia y
                referencia de aprobación.
              </div>
              <div className="fd-case-grid">
                {snapshot.campaigns.length === 0 ? (
                  <Empty text="Crea la primera campaña para preparar la oferta de FlashDrop." />
                ) : (
                  snapshot.campaigns.map((item) => (
                    <article className="fd-card" key={item.id}>
                      <div className="fd-card-head">
                        <span className="fd-badge">
                          {item.active ? "Activa" : "Pausada"}
                        </span>
                        <small>
                          {item.financier === "flashdrop"
                            ? "FlashDrop"
                            : item.merchant}
                        </small>
                      </div>
                      <h3>{item.name}</h3>
                      <p>
                        {item.type === "fijo"
                          ? CLP(item.value)
                          : item.value + "%"}{" "}
                        sobre comida · Mínimo {CLP(item.minimum)}
                      </p>
                      <p>
                        {date(item.startsAt)} — {date(item.endsAt)}
                      </p>
                      {action(item.active ? "Pausar" : "Activar", {
                        title: "Cambiar estado de campaña",
                        action: "campaign_update",
                        defaults: { id: item.id, active: !item.active },
                      })}
                    </article>
                  ))
                )}
              </div>
            </>
          )}
          {active === "cortesias" && (
            <>
              <div className="fd-section-head">
                <div>
                  <h1>Solicitudes a Administración</h1>
                  <p>
                    Cortesías adicionales, anticipos y revisión de cupones
                    vencidos.
                  </p>
                </div>
                {action("Preparar solicitud", {
                  title: "Cortesía o revisión de cupón",
                  action: "courtesy_request",
                  fields: [
                    fieldsOrder,
                    {
                      key: "kind",
                      label: "Tipo",
                      type: "select",
                      value: "adicional",
                      options: options({
                        adicional: "Cortesía adicional",
                        anticipada: "Cortesía anticipada durante investigación",
                        cupon_vencido: "Revisión de cupón vencido",
                      }),
                    },
                    {
                      key: "amount",
                      label:
                        "Importe solicitado en CLP, cero si requiere evaluación",
                      type: "number",
                      value: 0,
                    },
                  ],
                })}
              </div>
              <div className="fd-notice">
                La autorización de una cortesía conserva la investigación y la
                devolución monetaria como procesos independientes. La ejecución
                del beneficio requiere registro por su canal correspondiente.
              </div>
              <div className="fd-card">
                {snapshot.courtesies.length === 0 ? (
                  <Empty text="Las solicitudes de Atención o Supervisión aparecerán aquí." />
                ) : (
                  snapshot.courtesies.map((item) => (
                    <div className="fd-list-row" key={item.id}>
                      <div>
                        <b>
                          {item.orderId} · {status(item.kind)} ·{" "}
                          {CLP(item.amount)}
                        </b>
                        <p>{item.reason}</p>
                        <span className="fd-badge">{status(item.status)}</span>
                        {item.decision && <p>{item.decision}</p>}
                      </div>
                      <div className="fd-card-actions">
                        {item.status === "pendiente_administracion" && (
                          <>
                            {action("Autorizar", {
                              title: "Autorizar cortesía",
                              action: "courtesy_decide",
                              defaults: { id: item.id, approved: true },
                            })}
                            {action("Rechazar", {
                              title: "Rechazar cortesía",
                              action: "courtesy_decide",
                              defaults: { id: item.id, approved: false },
                            })}
                          </>
                        )}
                      </div>
                    </div>
                  ))
                )}
              </div>
            </>
          )}
          {active === "participantes" && (
            <>
              <div className="fd-section-head">
                <div>
                  <h1>Comercios y repartidores</h1>
                  <p>Documentación, habilitación y medidas administrativas.</p>
                </div>
                {action("Registrar participante", {
                  title: "Alta manual para revisión",
                  action: "participant_create",
                  fields: [
                    { key: "name", label: "Nombre o razón social" },
                    { key: "rut", label: "RUT" },
                    {
                      key: "type",
                      label: "Tipo",
                      type: "select",
                      value: "comercio",
                      options: options({
                        comercio: "Comercio",
                        repartidor: "Repartidor",
                      }),
                    },
                    { key: "zone", label: "Zona" },
                    { key: "phone", label: "Contacto" },
                    {
                      key: "documents",
                      label: "Documentos requeridos, separados por coma",
                    },
                  ],
                })}
              </div>
              <div className="fd-case-grid">
                {snapshot.participants.map((item) => (
                  <div className="fd-card" key={item.id}>
                    <div className="fd-card-head">
                      <span className="fd-badge">
                        {item.type === "comercio" ? (
                          <Store size={13} />
                        ) : (
                          <Bike size={13} />
                        )}{" "}
                        {item.type}
                      </span>
                      <small>{item.rut}</small>
                    </div>
                    <h3>{item.name}</h3>
                    <p>
                      {item.zone} · {status(item.status)}
                    </p>
                    {item.documents.map((doc, index) => (
                      <div className="fd-document" key={doc.name}>
                        <div>
                          <b>{doc.name}</b>
                          <small>
                            {status(doc.status)}
                            {doc.expiresOn ? " · vence " + doc.expiresOn : ""}
                          </small>
                        </div>
                        {action("Revisar", {
                          title: "Revisión documental",
                          action: "participant_document",
                          defaults: { id: item.id, documentIndex: index },
                          fields: [
                            {
                              key: "status",
                              label: "Estado del documento",
                              type: "select",
                              value: doc.status,
                              options: options({
                                validado: "Validado",
                                pendiente: "Pendiente",
                                rechazado: "Rechazado",
                              }),
                            },
                          ],
                        })}
                      </div>
                    ))}
                    <div className="fd-card-actions">
                      {item.status === "en_revision" &&
                        action("Autorizar alta", {
                          title: "Autorizar participante",
                          action: "participant_approve",
                          defaults: { id: item.id },
                        })}
                      {item.status === "activo" &&
                        action("Suspender", {
                          title:
                            "Suspender y coordinar continuidad de pedidos activos",
                          action: "participant_suspend",
                          defaults: { id: item.id },
                        })}
                      {item.status === "suspendido" &&
                        action("Reactivar", {
                          title: "Reactivar con documentación vigente",
                          action: "participant_reactivate",
                          defaults: { id: item.id },
                        })}
                    </div>
                  </div>
                ))}
              </div>
            </>
          )}
          {active === "personal" && (
            <>
              <div className="fd-section-head">
                <div>
                  <h1>Personal y permisos</h1>
                  <p>Cada cuenta opera con su propio perfil y sesión.</p>
                </div>
                {action("Crear usuario", {
                  title: "Nuevo acceso interno",
                  action: "user_create",
                  fields: [
                    { key: "name", label: "Nombre" },
                    { key: "email", label: "Correo", type: "email" },
                    {
                      key: "password",
                      label: "Contraseña inicial de al menos 12 caracteres",
                      type: "password",
                    },
                    {
                      key: "role",
                      label: "Perfil",
                      type: "select",
                      options: options(ROLE_LABELS),
                    },
                  ],
                })}
              </div>
              <div className="fd-card">
                {snapshot.users.map((user) => (
                  <div className="fd-list-row" key={user.id}>
                    <div>
                      <b>{user.name}</b>
                      <p>{user.email}</p>
                      <span className="fd-badge">
                        {ROLE_LABELS[user.role]} ·{" "}
                        {user.active ? "Activo" : "Desactivado"}
                      </span>{" "}
                      <span className={"fd-badge " + (user.totp ? "green" : "amber")}>
                        {user.totp ? "2FA activo" : "Sin 2FA"}
                      </span>
                    </div>
                    {action("Editar acceso", {
                      title: "Cambiar permisos y revocar sesiones vigentes",
                      action: "user_update",
                      defaults: { id: user.id },
                      fields: [
                        {
                          key: "role",
                          label: "Perfil",
                          type: "select",
                          value: user.role,
                          options: options(ROLE_LABELS),
                        },
                        {
                          key: "active",
                          label: "Cuenta activa",
                          type: "checkbox",
                          value: user.active,
                        },
                        {
                          key: "password",
                          label:
                            "Restablecer contraseña, opcional, al menos 12 caracteres",
                          type: "password",
                          required: false,
                        },
                        ...(user.totp
                          ? [
                              {
                                key: "resetTotp",
                                label:
                                  "Reiniciar el 2FA (por ejemplo, si perdió el celular). Deberá activarlo de nuevo al entrar",
                                type: "checkbox" as const,
                                value: false,
                              },
                            ]
                          : []),
                      ],
                    })}
                  </div>
                ))}
              </div>
            </>
          )}
          {active === "auditoria" && (
            <div className="fd-card">
              <div className="fd-section-head">
                <div>
                  <h1>Historial de decisiones</h1>
                  <p>Actor, motivo y referencia de integridad por operación.</p>
                </div>
                <button className="fd-button" onClick={exportAudit}>
                  <Download size={16} />
                  Exportar CSV
                </button>
              </div>
              <div className="fd-table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Fecha</th>
                      <th>Actor</th>
                      <th>Acción / entidad</th>
                      <th>Motivo</th>
                      <th>Referencia</th>
                    </tr>
                  </thead>
                  <tbody>
                    {snapshot.audit.map((item) => (
                      <tr key={item.id}>
                        <td>{date(item.at)}</td>
                        <td>{item.actor}</td>
                        <td>
                          {status(item.action)}
                          <small>{item.entity}</small>
                        </td>
                        <td>{item.reason}</td>
                        <td title={item.hash} className="fd-mono">
                          {item.hash.slice(0, 16)}…
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}
          {active === "metricas" && (
            <div className="fd-card">
              <h1>Resumen de la operación</h1>
              <p>Agregados calculados desde los registros locales.</p>
              <div className="fd-metrics">
                <div>
                  <b>{snapshot.metrics.orders}</b>
                  <span>Pedidos registrados</span>
                </div>
                <div>
                  <b>{snapshot.metrics.active}</b>
                  <span>Pedidos activos</span>
                </div>
                <div>
                  <b aria-hidden="true">{snapshot.metrics.incidents}</b>
                  <span>Casos abiertos</span>
                </div>
              </div>
              <div className="fd-notice">
                Las cifras corresponden a esta instalación de revisión. Las
                devoluciones aprobadas se mantienen separadas de su ejecución
                bancaria.
              </div>
            </div>
          )}
          <footer className="fd-footer">
            FlashDrop OPS · V1 local
            <span>Última consulta {date(snapshot.serverTime)}</span>
          </footer>
        </main>
      </div>
      {currentOrder && (
        <OrderWorkspace
          order={currentOrder}
          snapshot={snapshot}
          onClose={() => setOrderId(null)}
          action={action}
        />
      )}
      {form && (
        <ActionForm
          form={form}
          revision={snapshot.revision}
          onClose={() => setForm(null)}
          onSaved={load}
        />
      )}
    </div>
  );
}

function Empty({ text }: { text: string }) {
  return (
    <div className="fd-empty">
      <ClipboardList size={25} />
      <span>{text}</span>
    </div>
  );
}
function Payouts({
  snapshot,
  action,
}: {
  snapshot: Snapshot;
  action: (label: string, form: Form) => React.ReactNode;
}) {
  return (
    <div className="fd-card">
      <div className="fd-section-head">
        <h3>Pagos excepcionales a repartidores</h3>
        {action("Preparar solicitud", {
          title: "Pago excepcional al repartidor",
          action: "payout_request",
          fields: [
            {
              key: "orderId",
              label: "Pedido con repartidor",
              type: "select",
              options: orderOptions(snapshot),
            },
            {
              key: "amount",
              label: "Importe propuesto en CLP",
              type: "number",
            },
          ],
        })}
      </div>
      {snapshot.payouts.length === 0 ? (
        <Empty text="Operaciones prepara, Supervisión decide y Finanzas registra el pago manual." />
      ) : (
        snapshot.payouts.map((item) => (
          <div className="fd-list-row" key={item.id}>
            <div>
              <b>
                {item.courier} · {CLP(item.amount)}
              </b>
              <p>
                {item.orderId} · {item.reason}
              </p>
              <span className="fd-badge">{status(item.status)}</span>
              {item.reference && <small>Comprobante · {item.reference}</small>}
            </div>
            <div className="fd-card-actions">
              {item.status === "pendiente_supervision" && (
                <>
                  {action("Aprobar", {
                    title: "Aprobar pago excepcional",
                    action: "payout_decide",
                    defaults: { id: item.id, approved: true },
                  })}
                  {action("Rechazar", {
                    title: "Rechazar pago excepcional",
                    action: "payout_decide",
                    defaults: { id: item.id, approved: false },
                  })}
                </>
              )}
              {item.status === "aprobado" &&
                action("Registrar pago externo", {
                  title: "Registrar pago manual ejecutado",
                  action: "payout_paid",
                  defaults: { id: item.id },
                  fields: [
                    {
                      key: "reference",
                      label: "Comprobante o referencia bancaria",
                    },
                  ],
                })}
            </div>
          </div>
        ))
      )}
    </div>
  );
}

function OrderWorkspace({
  order,
  snapshot,
  onClose,
  action,
}: {
  order: V1Order;
  snapshot: Snapshot;
  onClose: () => void;
  action: (label: string, form: Form) => React.ReactNode;
}) {
  const nextStages: Partial<Record<Stage, Stage>> = {
    en_preparacion: "listo",
    listo: "retirado",
    retirado: "en_destino",
    en_destino: "entregado",
  };
  const next = nextStages[order.stage];
  const ended = ["entregado", "cancelado"].includes(order.stage);
  return (
    <div className="fd-overlay">
      <section
        className="fd-dialog fd-workspace"
        role="dialog"
        aria-modal="true"
        aria-labelledby="order-title"
      >
        <div className="fd-dialog-head">
          <div>
            <small>
              {order.id} · {order.merchant.name}
            </small>
            <h2 id="order-title">Herramientas de Operaciones</h2>
          </div>
          <button
            className="fd-icon"
            aria-label="Cerrar detalle"
            onClick={onClose}
          >
            <X size={20} />
          </button>
        </div>
        <div className="fd-form-body">
          <div className="fd-order-summary">
            <span className="fd-badge">{STAGE_LABELS[order.stage]}</span>
            <strong>{CLP(order.financials.totalClp)}</strong>
            <p>
              {order.customer.name} · {order.customer.address}
            </p>
          </div>
          <h3>Contacto y antecedentes</h3>
          <div className="fd-card-actions">
            {action("Registrar contacto", {
              title: "Registrar contacto realizado por canal externo",
              action: "order_contact",
              defaults: { orderId: order.id },
              fields: [
                {
                  key: "recipient",
                  label: "Destinatario",
                  type: "select",
                  options: options({
                    cliente: "Cliente",
                    comercio: "Comercio",
                    repartidor: "Repartidor",
                  }),
                },
                {
                  key: "channel",
                  label: "Canal",
                  type: "select",
                  options: options({
                    llamada: "Llamada",
                    mensaje: "Mensaje",
                    correo: "Correo",
                  }),
                },
              ],
            })}
            {action("Crear incidente", {
              title: "Nuevo incidente de " + order.id,
              action: "incident_create",
              defaults: { orderId: order.id },
              fields: [
                { key: "title", label: "Título" },
                {
                  key: "category",
                  label: "Categoría",
                  type: "select",
                  options: options({
                    demora: "Demora",
                    entrega: "Entrega",
                    pedido_incorrecto: "Pedido incorrecto",
                    cobro: "Cobro",
                    acceso_cuenta: "Acceso",
                  }),
                },
              ],
            })}
          </div>
          {!ended && (
            <>
              <h3>Continuidad del pedido</h3>
              <div className="fd-card-actions">
                {["en_preparacion", "listo"].includes(order.stage) &&
                  action("Asignar repartidor", {
                    title: "Asignación antes del retiro",
                    action: "order_assign",
                    defaults: { orderId: order.id },
                    fields: [
                      {
                        key: "courierId",
                        label: "Repartidor activo con documentos vigentes",
                        type: "select",
                        options: snapshot.participants
                          .filter(
                            (item) =>
                              item.type === "repartidor" &&
                              item.status === "activo",
                          )
                          .map((item) => ({
                            value: item.id,
                            label: item.name,
                          })),
                      },
                    ],
                  })}
                {next &&
                  action("Avanzar a " + STAGE_LABELS[next], {
                    title: "Confirmar " + STAGE_LABELS[next],
                    action: "order_stage",
                    defaults: { orderId: order.id, next },
                    fields:
                      next === "entregado"
                        ? [
                            {
                              key: "pin",
                              label:
                                "PIN informado al recibir · ejemplos: consultar terminal",
                              required: false,
                            },
                          ]
                        : [],
                  })}
                {order.stage === "en_destino" &&
                  action("Solicitar excepción PIN", {
                    title: "Operaciones documenta la excepción de PIN",
                    action: "pin_request",
                    defaults: { orderId: order.id },
                  })}
                {!order.courier &&
                  order.searchStartedAt !== null &&
                  !order.extensionAccepted &&
                  action("Registrar extensión consentida", {
                    title: "Extensión única de búsqueda, máximo 15 minutos",
                    action: "search_extend",
                    defaults: { orderId: order.id },
                    fields: [
                      {
                        key: "customerAccepted",
                        label: "Cliente aceptó la extensión",
                        type: "checkbox",
                      },
                      {
                        key: "safe",
                        label: "La comida seguirá apta",
                        type: "checkbox",
                      },
                    ],
                  })}
                {action("Corregir dirección", {
                  title:
                    "Corrección de hasta 500 metros adicionales, sin recargo",
                  action: "order_address",
                  defaults: { orderId: order.id },
                  fields: [
                    {
                      key: "address",
                      label: "Dirección confirmada",
                      value: order.customer.address,
                    },
                    {
                      key: "extraMeters",
                      label: "Recorrido adicional verificado en metros",
                      type: "number",
                      value: 0,
                    },
                    {
                      key: "etaMinutes",
                      label: "Nueva estimación de minutos restantes",
                      type: "number",
                      value: 10,
                    },
                    {
                      key: "customerAccepted",
                      label: "Cliente aceptó la dirección y ETA",
                      type: "checkbox",
                    },
                    {
                      key: "safe",
                      label:
                        "Cobertura y viabilidad confirmadas con el repartidor",
                      type: "checkbox",
                    },
                  ],
                })}
                {action("Cancelar según causa", {
                  title: "Revisar y registrar cancelación",
                  action: "order_cancel",
                  defaults: { orderId: order.id },
                  fields: [
                    {
                      key: "cause",
                      label: "Causa",
                      type: "select",
                      value: "servicio",
                      options: options({
                        servicio:
                          "Falla del servicio · devolución sin penalización",
                        voluntaria: "Decisión voluntaria del cliente",
                        ausencia: "Ausencia acreditada del cliente",
                      }),
                    },
                    {
                      key: "preparationStarted",
                      label: "La preparación comenzó, si corresponde",
                      type: "checkbox",
                    },
                    {
                      key: "preparedFood",
                      label: "Comida preparada y comprobada, en CLP",
                      type: "number",
                      value: 0,
                    },
                    {
                      key: "customerAccepted",
                      label:
                        "Cliente aceptó el importe informado en cancelación voluntaria",
                      type: "checkbox",
                    },
                    {
                      key: "addressVerified",
                      label: "Ausencia · destino y llegada válidos verificados",
                      type: "checkbox",
                    },
                    {
                      key: "communicationsOk",
                      label: "Ausencia · sin fallas de GPS o comunicación",
                      type: "checkbox",
                    },
                  ],
                  preview: (values) => {
                    let retained = 0;
                    if (values.cause === "ausencia")
                      retained = order.financials.totalClp;
                    if (values.cause === "voluntaria")
                      retained =
                        order.stage === "en_preparacion"
                          ? values.preparationStarted
                            ? Number(values.preparedFood) || 0
                            : 0
                          : order.financials.foodSubtotal +
                            (["retirado", "en_destino"].includes(order.stage)
                              ? order.financials.deliveryFee
                              : 0);
                    return (
                      "Importe a retener " +
                      CLP(retained) +
                      " · devolución prevista " +
                      CLP(Math.max(0, order.financials.totalClp - retained)) +
                      ". La autorización bancaria seguirá pendiente."
                    );
                  },
                })}
              </div>
            </>
          )}
          <h3>Historial del pedido</h3>
          <div className="fd-timeline">
            {order.timeline.slice(-8).map((entry, index) => (
              <div key={index}>
                <b>
                  {entry.time} · {entry.title}
                </b>
                <p>{entry.note}</p>
              </div>
            ))}
          </div>
        </div>
      </section>
    </div>
  );
}
