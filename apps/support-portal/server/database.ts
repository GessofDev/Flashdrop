import { DatabaseSync } from "node:sqlite";
import { mkdirSync } from "node:fs";
import { dirname } from "node:path";
import { createHash, randomUUID } from "node:crypto";
import {
  INITIAL_ORDERS,
  INITIAL_INCIDENTS,
  INITIAL_PARTICIPANTS,
} from "../src/data/mockData.ts";
import { localTime } from "./validation.ts";
import type { Data, Audit, User, V1Order } from "../src/v1/model.ts";

export function openDatabase(path: string, now: () => number, demoMode = false) {
  if (path !== ":memory:") mkdirSync(dirname(path), { recursive: true });
  const db = new DatabaseSync(path);
  db.exec(
    "PRAGMA journal_mode=WAL; PRAGMA foreign_keys=ON; PRAGMA busy_timeout=5000;",
  );
  db.exec(
    [
      "CREATE TABLE IF NOT EXISTS app_state (id INTEGER PRIMARY KEY CHECK(id=1), revision INTEGER NOT NULL, data TEXT NOT NULL);",
      "CREATE TABLE IF NOT EXISTS users (id TEXT PRIMARY KEY, name TEXT NOT NULL, email TEXT NOT NULL UNIQUE, role TEXT NOT NULL, active INTEGER NOT NULL DEFAULT 1, password TEXT NOT NULL);",
      "CREATE TABLE IF NOT EXISTS sessions (token TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id), csrf TEXT NOT NULL, expires INTEGER NOT NULL);",
      "CREATE TABLE IF NOT EXISTS audit (seq INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT NOT NULL UNIQUE, at INTEGER NOT NULL, actor TEXT NOT NULL, action TEXT NOT NULL, entity TEXT NOT NULL, reason TEXT NOT NULL, hash TEXT NOT NULL, previous_hash TEXT NOT NULL);",
      "CREATE INDEX IF NOT EXISTS audit_by_entity ON audit(entity,seq);",
      "CREATE TABLE IF NOT EXISTS commands (id TEXT NOT NULL, user_id TEXT NOT NULL, digest TEXT NOT NULL, response TEXT NOT NULL, PRIMARY KEY(id,user_id));",
      "CREATE TABLE IF NOT EXISTS attempts (key TEXT PRIMARY KEY, count INTEGER NOT NULL, until_at INTEGER NOT NULL);",
    ].join("\n"),
  );
  // 2FA (TOTP): clave activa, clave en proceso de activación y último paso usado (anti-reutilización).
  const userColumns = new Set(
    (db.prepare("PRAGMA table_info(users)").all() as { name: string }[]).map((column) => column.name),
  );
  if (!userColumns.has("totp_secret")) db.exec("ALTER TABLE users ADD COLUMN totp_secret TEXT");
  if (!userColumns.has("totp_pending")) db.exec("ALTER TABLE users ADD COLUMN totp_pending TEXT");
  if (!userColumns.has("totp_step")) db.exec("ALTER TABLE users ADD COLUMN totp_step INTEGER NOT NULL DEFAULT 0");
  if (!db.prepare("SELECT id FROM app_state WHERE id=1").get()) {
    const orders = structuredClone(INITIAL_ORDERS).map((order): V1Order => {
      const food = order.items.reduce(
        (sum, item) => sum + item.price * item.qty,
        0,
      );
      order.financials = {
        ...order.financials,
        foodSubtotal: food,
        tip: 0,
        totalClp:
          food + order.financials.deliveryFee + order.financials.serviceFee,
        paymentMethod: "Registro local de ejemplo · pasarela pendiente",
      };
      order.customer.pinRequired = true;
      const stage =
        order.status === "entregado"
          ? "entregado"
          : order.status === "cancelado"
            ? "cancelado"
            : order.status === "en_ruta"
              ? "retirado"
              : "en_preparacion";
      order.etaOriginal = localTime(now() - order.delayMinutes * 60_000);
      order.etaEstimated = localTime(now() + 8 * 60_000);
      return {
        ...order,
        stage,
        etaAt: now() - order.delayMinutes * 60_000,
        searchStartedAt:
          order.status === "asignando" ? now() - 8 * 60_000 : null,
        extensionAccepted: false,
        arrivalAt: null,
        contacts: [],
        sample: true,
      };
    });
    const data: Data = {
      orders: demoMode ? orders : [],
      incidents: (demoMode ? structuredClone(INITIAL_INCIDENTS) : []).map((item) => ({
        ...item,
        receivedAt: now(),
        responsibleAgent: "Pendiente de toma",
      })),
      participants: demoMode ? structuredClone(INITIAL_PARTICIPANTS) : [],
      refunds: [],
      payouts: [],
      pins: [],
      adjustments: [],
      settlements: [],
      campaigns: [],
      courtesies: [],
    };
    db.prepare("INSERT INTO app_state VALUES (1,0,?)").run(
      JSON.stringify(data),
    );
  }
  function read() {
    const row = db
      .prepare("SELECT revision,data FROM app_state WHERE id=1")
      .get() as { revision: number; data: string };
    const data = JSON.parse(row.data) as Data;
    data.campaigns ??= [];
    data.courtesies ??= [];
    return { revision: row.revision, data };
  }
  function save(data: Data, revision: number) {
    db.prepare("UPDATE app_state SET data=?, revision=? WHERE id=1").run(
      JSON.stringify(data),
      revision,
    );
  }
  function userRows(): User[] {
    return (
      db
        .prepare("SELECT id,name,email,role,active,totp_secret IS NOT NULL AS totp FROM users ORDER BY name")
        .all() as unknown as User[]
    ).map((user) => ({ ...user, active: Boolean(user.active), totp: Boolean(user.totp) }));
  }
  function audit(
    actor: string,
    action: string,
    entity: string,
    reason: string,
  ) {
    const previous = db
      .prepare("SELECT hash FROM audit ORDER BY seq DESC LIMIT 1")
      .get() as { hash: string } | undefined;
    const record = {
      id: randomUUID(),
      at: now(),
      actor,
      action,
      entity,
      reason,
      previousHash: previous?.hash ?? "",
    };
    const hash = createHash("sha256")
      .update(JSON.stringify(record))
      .digest("hex");
    db.prepare(
      "INSERT INTO audit (id,at,actor,action,entity,reason,hash,previous_hash) VALUES (?,?,?,?,?,?,?,?)",
    ).run(
      record.id,
      record.at,
      actor,
      action,
      entity,
      reason,
      hash,
      record.previousHash,
    );
  }
  function auditRows(): Audit[] {
    return db
      .prepare(
        "SELECT id,at,actor,action,entity,reason,hash,previous_hash AS previousHash FROM audit ORDER BY seq DESC LIMIT 250",
      )
      .all() as unknown as Audit[];
  }
  /** Historial de una ficha: lo que se hizo desde el portal sobre esa entidad, lo más reciente primero. */
  function auditFor(entity: string, limit = 50) {
    return db
      .prepare("SELECT id,at,actor,action,reason FROM audit WHERE entity=? ORDER BY seq DESC LIMIT ?")
      .all(entity, limit) as unknown as Pick<Audit, "id" | "at" | "actor" | "action" | "reason">[];
  }
  function transaction<T>(run: () => T): T {
    db.exec("BEGIN IMMEDIATE");
    try {
      const result = run();
      db.exec("COMMIT");
      return result;
    } catch (error) {
      db.exec("ROLLBACK");
      throw error;
    }
  }
  return { db, read, save, userRows, audit, auditRows, auditFor, transaction };
}
export type Store = ReturnType<typeof openDatabase>;
