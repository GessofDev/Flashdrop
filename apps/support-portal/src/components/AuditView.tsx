import React, { useEffect, useRef, useState } from "react";
import { Download } from "lucide-react";
import { request } from "../v1/api";
import { auditActionLabel } from "../v1/auditStory";
import type { AuditPage } from "../v1/model";
import { ErrorNotice, toShownError, type ShownError } from "./ErrorNotice";

const EMPTY = { entity: "", actor: "", action: "", from: "", to: "" };
type Filters = typeof EMPTY;
const when = (value: number) => new Date(value).toLocaleString("es-CL", { timeZone: "America/Santiago" });
const toQuery = (filters: Filters, page?: number) =>
  new URLSearchParams([...Object.entries(filters).filter(([, value]) => value), ...(page === undefined ? [] : [["page", String(page)]])]).toString();

/** Auditoría del portal: todo lo que hizo cada persona, con filtros y sin tope de registros. */
export function AuditView() {
  const [data, setData] = useState<AuditPage | null>(null);
  const [form, setForm] = useState<Filters>(EMPTY);
  // Filtros con los que se cargó lo que está en pantalla: las páginas y el CSV usan estos, no lo que se está escribiendo.
  const [applied, setApplied] = useState<Filters>(EMPTY);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<ShownError | null>(null);
  const turn = useRef(0);

  async function load(filters: Filters, page: number) {
    const current = ++turn.current;
    setLoading(true);
    setError(null);
    try {
      const result = await request<AuditPage>("/api/audit?" + toQuery(filters, page));
      if (current !== turn.current) return;
      setData(result);
      setApplied(filters);
    } catch (cause) {
      if (current === turn.current) setError(toShownError(cause));
    } finally {
      if (current === turn.current) setLoading(false);
    }
  }
  useEffect(() => void load(EMPTY, 0), []);

  if (!data) {
    if (error) return <><ErrorNotice error={error} /><button type="button" className="fd-button" onClick={() => void load(EMPTY, 0)}>Reintentar</button></>;
    return <div className="fd-loading">Cargando la auditoría…</div>;
  }
  const field = (key: keyof Filters) => ({ value: form[key], onChange: (event: { target: { value: string } }) => setForm({ ...form, [key]: event.target.value }) });
  const filtered = Object.values(applied).some(Boolean);
  return (
    <div className="fd-card">
      <div className="fd-section-head">
        <div>
          <h1>Auditoría</h1>
          <p>Quién hizo qué en el portal, cuándo y por qué motivo.</p>
        </div>
        <a className="fd-button" href={"/api/audit/export?" + toQuery(applied)} download="flashdrop-auditoria.csv">
          <Download size={16} /> Exportar CSV{filtered ? " (filtrado)" : ""}
        </a>
      </div>
      <form
        className="fd-audit-filters"
        onSubmit={(event) => {
          event.preventDefault();
          void load({ ...form, entity: form.entity.trim() }, 0);
        }}
      >
        <label className="fd-field"><span>Entidad</span><input placeholder="Repartidor 3, Restaurante 9, SOP-12" maxLength={100} {...field("entity")} /></label>
        <label className="fd-field"><span>Persona</span><select {...field("actor")}><option value="">Todas</option>{data.actors.map((actor) => <option key={actor}>{actor}</option>)}</select></label>
        <label className="fd-field"><span>Acción</span><select {...field("action")}><option value="">Todas</option>{data.actions.map((action) => <option key={action} value={action}>{auditActionLabel(action)}</option>)}</select></label>
        <label className="fd-field"><span>Desde</span><input type="date" min="2000-01-01" max={form.to || "2099-12-31"} {...field("from")} /></label>
        <label className="fd-field"><span>Hasta</span><input type="date" min={form.from || "2000-01-01"} max="2099-12-31" {...field("to")} /></label>
        <div className="fd-audit-buttons">
          <button type="submit" className="fd-button primary" disabled={loading}>Filtrar</button>
          {filtered && <button type="button" className="fd-button" disabled={loading} onClick={() => { setForm(EMPTY); void load(EMPTY, 0); }}>Limpiar</button>}
        </div>
      </form>
      <ErrorNotice error={error} />
      {data.items.length === 0 ? <div className="fd-empty">Ningún registro coincide con estos filtros.</div> : (
        <div className="fd-table-wrap">
          <table>
            <thead><tr><th>Fecha</th><th>Persona</th><th>Acción y entidad</th><th>Motivo</th><th>Referencia</th></tr></thead>
            <tbody>
              {data.items.map((item) => (
                <tr key={item.id}>
                  <td>{when(item.at)}</td>
                  <td>{item.actor}</td>
                  <td>{auditActionLabel(item.action)}<small>{item.entity}</small></td>
                  <td>{item.reason}</td>
                  <td title={item.hash} className="fd-mono">{item.hash.slice(0, 16)}…</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <div className="fd-pager">
        <button type="button" className="fd-button" disabled={loading || data.page === 0} onClick={() => void load(applied, data.page - 1)}>Más recientes</button>
        <span>{data.total} {data.total === 1 ? "registro" : "registros"}{data.totalPages > 1 ? " · página " + (data.page + 1) + " de " + data.totalPages : ""}</span>
        <button type="button" className="fd-button" disabled={loading || data.page + 1 >= data.totalPages} onClick={() => void load(applied, data.page + 1)}>Más antiguos</button>
      </div>
    </div>
  );
}
