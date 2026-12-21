// Pruebas de la auditoría: filtros, páginas, permisos y exportación.
import test from "node:test";
import assert from "node:assert/strict";
import { openDatabase } from "./database.ts";
import { auditCsv, dayStart, parseAuditFilter, searchAudit } from "./audit.ts";
import { auditActionLabel } from "../src/v1/auditStory.ts";
import { portal } from "./test-portal.ts";

/** Base en memoria con un reloj que se puede mover. */
function auditStore(t: test.TestContext) {
  let clock = Date.parse("2026-12-21T15:00:00Z");
  const store = openDatabase(":memory:", () => clock);
  t.after(() => store.db.close());
  return { ...store, at(iso: string) { clock = Date.parse(iso); } };
}

test("Las páginas recorren todos los registros, también los que pasan de 250", (t) => {
  const store = auditStore(t);
  for (let index = 1; index <= 320; index++) store.audit("Ana", "repartidor_bloqueado", "Repartidor " + index, "Motivo " + index);
  const seen: string[] = [];
  for (let page = 0; page < 7; page++) seen.push(...searchAudit(store.db, parseAuditFilter({}), page).items.map((item) => item.entity));
  assert.deepEqual([seen.length, new Set(seen).size, seen[0], seen.at(-1)], [320, 320, "Repartidor 320", "Repartidor 1"]);
  const first = searchAudit(store.db, parseAuditFilter({}));
  assert.deepEqual([first.total, first.totalPages, first.items.length], [320, 7, 50]);
  assert.equal(searchAudit(store.db, parseAuditFilter({}), 7).items.length, 0);
});

test("Los filtros se combinan, y buscar «Repartidor 3» no trae al 30 ni al 13", (t) => {
  const store = auditStore(t);
  store.audit("Ana", "repartidor_bloqueado", "Repartidor 3", "a");
  store.audit("Ana", "repartidor_bloqueado", "Repartidor 30", "b");
  store.audit("Marco", "repartidor_desbloqueado", "Repartidor 3", "c");
  store.audit("Marco", "restaurante_pausado", "Restaurante 13", "d");
  store.audit("Marco", "user_create", "100%_real@qa.test", "e");
  const reasons = (query: Record<string, string>) => searchAudit(store.db, parseAuditFilter(query)).items.map((item) => item.reason).join("");
  assert.equal(reasons({ entity: "repartidor 3" }), "ca");
  assert.equal(reasons({ entity: "Repartidor" }), "cba");
  assert.equal(reasons({ entity: "Repartidor 3", actor: "Ana" }), "a");
  assert.equal(reasons({ action: "restaurante_pausado" }), "d");
  assert.equal(reasons({ entity: "%" }), "e", "los comodines se buscan como texto");
  assert.equal(reasons({ entity: "_" }), "e");
  assert.equal(reasons({ entity: "' OR 1=1 --" }), "");
  const page = searchAudit(store.db, parseAuditFilter({ actor: "Ana" }));
  assert.deepEqual([page.actors, page.actions.length], [["Ana", "Marco"], 4], "las opciones no se achican al filtrar");
});

test("Las fechas son días completos de Chile, también en verano, invierno y cambio de hora", (t) => {
  const iso = (day: string) => new Date(dayStart(day)).toISOString();
  assert.equal(iso("2026-12-21"), "2026-12-21T03:00:00.000Z");
  assert.equal(iso("2026-07-01"), "2026-07-01T04:00:00.000Z");
  // Chile adelanta el reloj el domingo 6 de septiembre y lo atrasa el domingo 5 de abril de 2026.
  assert.equal(iso("2026-09-06"), "2026-09-06T04:00:00.000Z");
  assert.equal(iso("2026-04-05"), "2026-04-05T04:00:00.000Z");

  const store = auditStore(t);
  for (const [at, name] of [["2026-12-20T02:59:59Z", "antes"], ["2026-12-20T03:00:00Z", "inicio"], ["2026-12-21T02:59:59Z", "fin"], ["2026-12-21T03:00:00Z", "despues"]]) {
    store.at(at);
    store.audit("Ana", "x", name, "m");
  }
  const day = (query: Record<string, string>) => searchAudit(store.db, parseAuditFilter(query)).items.map((item) => item.entity);
  assert.deepEqual(day({ from: "2026-12-20", to: "2026-12-20" }), ["fin", "inicio"]);
  assert.deepEqual(day({ from: "2026-12-21" }), ["despues"]);
  assert.deepEqual(day({ to: "2026-12-19" }), ["antes"]);
});

test("Un filtro inválido se rechaza", () => {
  for (const query of [{ from: "21-12-2026" }, { from: "2026-02-30" }, { to: "2026-13-01" }, { from: "2026-12-21", to: "2026-12-20" }, { entity: "a".repeat(101) }, { actor: ["a", "b"] }, { action: "a\u0000b" }])
    assert.throws(() => parseAuditFilter(query), { status: 400 }, JSON.stringify(query));
});

test("El CSV trae todos los registros del filtro una sola vez y neutraliza las fórmulas", (t) => {
  const store = auditStore(t);
  for (let index = 1; index <= 25; index++) store.audit("Ana", "repartidor_bloqueado", "Repartidor " + index, "Motivo " + index);
  store.audit("Marco", "restaurante_pausado", "Restaurante 9", '=HYPERLINK("x"); con "comillas"');
  const csv = (query: Record<string, string>) => [...auditCsv(store.db, parseAuditFilter(query), 10)].join("").split("\r\n");
  assert.equal(csv({}).length, 27);
  const ana = csv({ actor: "Ana" });
  assert.deepEqual([ana.length, new Set(ana).size], [26, 26]);
  const formula = csv({ entity: "Restaurante 9" });
  assert.equal(formula[0], '\uFEFF"Fecha";"Actor";"Acción";"Entidad";"Motivo";"Hash"');
  assert.ok(formula[1].includes(`"'=HYPERLINK(""x""); con ""comillas"""`), formula[1]);
});

test("Solo Supervisión y Administración ven y exportan la auditoría", async (t) => {
  const p = await portal(t, {});
  const supervision = await p.userWithRole("supervision");
  const page = await p.call("/api/audit?action=user_create", supervision);
  assert.deepEqual([page.status, page.data.total, page.data.items[0].actor], [200, 1, "QA Admin"]);
  for (const query of ["page=-1", "page=x", "from=ayer"]) assert.equal((await p.call("/api/audit?" + query, supervision)).status, 400, query);
  for (const role of ["atencion", "operaciones", "finanzas", "analisis"]) {
    const user = await p.userWithRole(role);
    assert.equal((await p.call("/api/audit", user)).status, 403, role);
    assert.equal((await p.call("/api/audit/export", user)).status, 403, role);
  }
  assert.equal((await p.call("/api/audit")).status, 401);
  const file = await fetch(p.base + "/api/audit/export?action=user_create", { headers: { Cookie: supervision.cookie } });
  assert.deepEqual([file.status, file.headers.get("content-type"), file.headers.get("cache-control")], [200, "text/csv; charset=utf-8", "no-store"]);
  assert.match(file.headers.get("content-disposition")!, /attachment; filename="flashdrop-auditoria\.csv"/);
  assert.equal((await file.text()).split("\r\n").length, 6);
  assert.equal("audit" in (await p.call("/api/snapshot", supervision)).data, false);
});

test("Las acciones se muestran con un nombre legible", () => {
  assert.equal(auditActionLabel("restaurante_pausado"), "Restaurante pausado");
  assert.equal(auditActionLabel("otra_accion"), "otra accion");
});
