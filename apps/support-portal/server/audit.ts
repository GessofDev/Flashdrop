// Consulta de la auditoría del portal: filtros por entidad, persona, acción y fecha, por páginas y sin tope de registros.
import type { DatabaseSync, SQLInputValue } from "node:sqlite";
import type { Audit, AuditPage } from "../src/v1/model.ts";
import { localDate, requireThat } from "./validation.ts";

export const AUDIT_PAGE_SIZE = 50;
export interface AuditFilter {
  entity: string;
  actor: string;
  action: string;
  /** Instantes en milisegundos: `from` se incluye y `to` se excluye. */
  from: number | null;
  to: number | null;
}
const COLUMNS = "seq,id,at,actor,action,entity,reason,hash,previous_hash AS previousHash";
type Row = Audit & { seq: number };

/** Primer instante de un día de Chile. En invierno son las 04:00 UTC y en verano las 03:00; sirve también en los días de cambio de hora. */
export function dayStart(day: string) {
  const [year, month, date] = day.split("-").map(Number);
  return [3, 4].map((hour) => Date.UTC(year, month - 1, date, hour)).find((at) => localDate(at) === day)!;
}
function parseDay(value: string, label: string) {
  requireThat(/^20\d{2}-\d{2}-\d{2}$/.test(value), label + " inválida.");
  const parsed = new Date(value + "T00:00:00Z");
  requireThat(!Number.isNaN(parsed.getTime()) && parsed.toISOString().startsWith(value), label + " inválida.");
  return value;
}
export function parseAuditFilter(query: Record<string, unknown>): AuditFilter {
  const read = (key: string, max: number) => {
    const value = query[key];
    requireThat(value === undefined || (typeof value === "string" && value.length <= max && !/[\u0000-\u001F\u007F]/.test(value)), "Filtro inválido.");
    return ((value as string | undefined) ?? "").trim();
  };
  return { entity: read("entity", 100), actor: read("actor", 100), action: read("action", 60), ...parseDayRange(read("from", 10), read("to", 10)) };
}
/** Rango de días completos de Chile, en milisegundos: `from` se incluye y `to` se excluye. */
export function parseDayRange(rawFrom: unknown, rawTo: unknown): { from: number | null; to: number | null } {
  const from = rawFrom ?? "", to = rawTo ?? "";
  requireThat(typeof from === "string" && typeof to === "string", "Fecha inválida.");
  const start = from ? dayStart(parseDay(from, "Fecha desde")) : null;
  // «Hasta» incluye el día completo: se corta al empezar el siguiente.
  const end = to ? dayStart(new Date(Date.parse(parseDay(to, "Fecha hasta") + "T00:00:00Z") + 86_400_000).toISOString().slice(0, 10)) : null;
  requireThat(start === null || end === null || start < end, "La fecha «desde» no puede ser posterior a «hasta».");
  return { from: start, to: end };
}

function where(filter: AuditFilter) {
  const conditions: string[] = [], values: SQLInputValue[] = [];
  const add = (condition: string, value: SQLInputValue) => {
    conditions.push(condition);
    values.push(value);
  };
  if (filter.entity) {
    const text = filter.entity.replace(/[\\%_]/g, "\\$&");
    // Si termina en número se busca ese número completo: «Repartidor 3» no trae al 30.
    if (/\d$/.test(text)) add("entity || ' ' LIKE ? ESCAPE '\\'", "%" + text + " %");
    else add("entity LIKE ? ESCAPE '\\'", "%" + text + "%");
  }
  if (filter.actor) add("actor=?", filter.actor);
  if (filter.action) add("action=?", filter.action);
  if (filter.from !== null) add("at>=?", filter.from);
  if (filter.to !== null) add("at<?", filter.to);
  return { sql: conditions.length ? " WHERE " + conditions.join(" AND ") : "", values };
}
const withoutSeq = ({ seq: _seq, ...item }: Row): Audit => item;

export function searchAudit(db: DatabaseSync, filter: AuditFilter, page = 0): AuditPage {
  const { sql, values } = where(filter);
  const { total } = db.prepare("SELECT COUNT(*) AS total FROM audit" + sql).get(...values) as { total: number };
  const rows = db.prepare("SELECT " + COLUMNS + " FROM audit" + sql + " ORDER BY seq DESC LIMIT ? OFFSET ?").all(...values, AUDIT_PAGE_SIZE, page * AUDIT_PAGE_SIZE) as unknown as Row[];
  const distinct = (column: "actor" | "action") => (db.prepare("SELECT DISTINCT " + column + " AS value FROM audit ORDER BY value").all() as { value: string }[]).map((row) => row.value);
  return { items: rows.map(withoutSeq), page, total, totalPages: Math.ceil(total / AUDIT_PAGE_SIZE), actors: distinct("actor"), actions: distinct("action") };
}

const cell = (value: unknown) => {
  const raw = String(value ?? "");
  // Un texto que empieza como fórmula se neutraliza: Excel lo ejecutaría al abrir el archivo.
  return '"' + (/^[=+@\-\t\r]/.test(raw) ? "'" + raw : raw).replaceAll('"', '""') + '"';
};
/** CSV con todos los registros del filtro, del más reciente al más antiguo, leído por bloques. */
export function* auditCsv(db: DatabaseSync, filter: AuditFilter, block = 500) {
  yield "\uFEFF" + ["Fecha", "Actor", "Acción", "Entidad", "Motivo", "Hash"].map(cell).join(";");
  const { sql, values } = where(filter);
  const statement = db.prepare("SELECT " + COLUMNS + " FROM audit" + (sql ? sql + " AND" : " WHERE") + " seq<? ORDER BY seq DESC LIMIT ?");
  let last = Number.MAX_SAFE_INTEGER;
  for (;;) {
    const rows = statement.all(...values, last, block) as unknown as Row[];
    if (!rows.length) return;
    yield "\r\n" + rows.map((row) => [new Date(row.at).toLocaleString("es-CL", { timeZone: "America/Santiago" }), row.actor, row.action, row.entity, row.reason, row.hash].map(cell).join(";")).join("\r\n");
    last = rows.at(-1)!.seq;
  }
}
