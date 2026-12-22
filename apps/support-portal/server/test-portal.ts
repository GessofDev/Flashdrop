// Apoyo para las pruebas: levanta el portal en memoria contra servicios de FlashDrop falsos.
import type test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import type express from "express";
import { createApp } from "./index.ts";
import { parseAuditFilter, searchAudit } from "./audit.ts";

// Valores de prueba generados en cada corrida: no hay credenciales fijas en el repo.
const password = "QA-" + randomUUID();
export const API_KEY = randomUUID();

export async function listen(t: test.TestContext, app: express.Express) {
  const server = app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => new Promise<void>((done) => server.close(() => done())));
  return "http://127.0.0.1:" + (server.address() as { port: number }).port;
}

export async function portal(t: test.TestContext, options: { delivery?: string; orders?: string; catalog?: string }) {
  const setupToken = randomUUID();
  const config = (baseUrl?: string) => (baseUrl ? { baseUrl, apiKey: API_KEY } : null);
  const instance = createApp({ databasePath: ":memory:", setupToken, flashdrop: config(options.orders), delivery: config(options.delivery), catalog: config(options.catalog), totpRoles: [] });
  const base = await listen(t, instance.app);
  t.after(() => instance.store.db.close());
  type Login = { cookie: string; csrf: string };
  async function call(path: string, login?: Login, method = "GET", body?: unknown, key?: string) {
    const response = await fetch(base + path, {
      method,
      headers: {
        ...(method === "GET" ? {} : { "Content-Type": "application/json" }),
        ...(login ? { Cookie: login.cookie, "X-FlashDrop-CSRF": login.csrf } : {}),
        ...(key ? { "Idempotency-Key": key } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    return { status: response.status, data: await response.json(), cookie: response.headers.get("set-cookie")?.split(";")[0] };
  }
  const setup = await call("/api/setup", undefined, "POST", { setupToken, name: "QA Admin", email: "admin@qa.test", password });
  const admin = { cookie: setup.cookie!, csrf: setup.data.csrf };
  async function userWithRole(role: string) {
    const { revision } = (await call("/api/snapshot", admin)).data;
    const created = await call("/api/commands", admin, "POST", { action: "user_create", revision, payload: { reason: "Alta de cuenta para QA", name: "QA " + role, email: role + "@qa.test", password, role } }, randomUUID());
    assert.equal(created.status, 200, JSON.stringify(created.data));
    const login = await call("/api/login", undefined, "POST", { email: role + "@qa.test", password });
    return { cookie: login.cookie!, csrf: login.data.csrf };
  }
  const audits = () => searchAudit(instance.store.db, parseAuditFilter({})).items.filter((item) => item.entity.startsWith("Repartidor ") || item.entity.startsWith("Restaurante "));
  return { ...instance, base, call, admin, userWithRole, audits };
}
