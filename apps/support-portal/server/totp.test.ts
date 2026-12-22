// Segundo factor (TOTP) y ajustes para publicar el portal con HTTPS detrás de nginx.
import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import { request } from "node:http";
import type { Request } from "express";
import { createApp } from "./index.ts";
import { parseAuditFilter, searchAudit } from "./audit.ts";
import { ratePrincipal, trustedProxiesFromEnv } from "./security.ts";
import {
  base32Decode, base32Encode, totpCode, totpRequiredFor, totpRolesFromEnv, totpStep, totpUri, verifyTotp,
} from "./totp.ts";

// Contraseña generada en cada corrida: no queda ninguna fija en el repo.
const password = "QA-" + randomUUID();
// Vectores de la RFC 6238 (SHA-1): clave ASCII "12345678901234567890", últimos 6 dígitos.
const RFC_SECRET = base32Encode(Buffer.from("12345678901234567890"));

test("TOTP cumple los vectores de la RFC 6238", () => {
  assert.equal(RFC_SECRET, "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
  assert.equal(base32Decode(RFC_SECRET).toString(), "12345678901234567890");
  assert.equal(totpCode(RFC_SECRET, totpStep(59_000)), "287082");
  assert.equal(totpCode(RFC_SECRET, totpStep(1_111_111_109_000)), "081804");
  assert.equal(totpCode(RFC_SECRET, totpStep(1_234_567_890_000)), "005924");
  assert.equal(totpCode(RFC_SECRET, totpStep(2_000_000_000_000)), "279037");
});

test("El código se acepta con ±30 s de desfase, no se reutiliza y rechaza formatos inválidos", () => {
  const now = 1_234_567_890_000, step = totpStep(now);
  assert.equal(verifyTotp(RFC_SECRET, totpCode(RFC_SECRET, step), now), step);
  assert.equal(verifyTotp(RFC_SECRET, totpCode(RFC_SECRET, step - 1), now), step - 1);
  assert.equal(verifyTotp(RFC_SECRET, totpCode(RFC_SECRET, step + 1), now), step + 1);
  assert.equal(verifyTotp(RFC_SECRET, totpCode(RFC_SECRET, step - 2), now), null);
  // Ya usado ese paso (o uno posterior): se rechaza.
  assert.equal(verifyTotp(RFC_SECRET, totpCode(RFC_SECRET, step), now, step), null);
  assert.equal(verifyTotp(RFC_SECRET, " 005 924 ", now), step);
  for (const code of [undefined, 5924, "", "12345", "1234567", "abcdef"]) assert.equal(verifyTotp(RFC_SECRET, code, now), null);
});

test("Configuración de perfiles con 2FA y URI para el QR", () => {
  assert.deepEqual(totpRolesFromEnv({ FLASHDROP_TOTP_ROLES: " Admin , supervision,," }), ["admin", "supervision"]);
  assert.deepEqual(totpRolesFromEnv({}), []);
  assert.equal(totpRequiredFor("admin", ["admin"]), true);
  assert.equal(totpRequiredFor("atencion", ["admin"]), false);
  assert.equal(totpRequiredFor("atencion", ["*"]), true);
  assert.equal(
    totpUri("FlashDrop Soporte", "admin@qa.test", RFC_SECRET),
    "otpauth://totp/FlashDrop%20Soporte:admin%40qa.test?secret=" + RFC_SECRET + "&issuer=FlashDrop%20Soporte&algorithm=SHA1&digits=6&period=30",
  );
});

test("La IP para el bloqueo por intentos solo se toma de X-Forwarded-For si viene del proxy de confianza", () => {
  const req = (remoteAddress: string, forwarded?: string) =>
    ({ socket: { remoteAddress }, get: (name: string) => (name.toLowerCase() === "x-forwarded-for" ? forwarded : undefined) }) as unknown as Request;
  assert.deepEqual(trustedProxiesFromEnv({ FLASHDROP_TRUSTED_PROXIES: " 172.16.2.1 , ::ffff:10.0.0.1" }), ["172.16.2.1", "10.0.0.1"]);
  const trusted = ["172.16.2.1"];
  assert.equal(ratePrincipal(req("::ffff:172.16.2.1", "203.0.113.9"), trusted), "203.0.113.9");
  // El cliente puede mandar su propia cabecera: se usa la última, la que agregó nginx.
  assert.equal(ratePrincipal(req("172.16.2.1", "1.1.1.1, 203.0.113.9"), trusted), "203.0.113.9");
  assert.equal(ratePrincipal(req("172.16.2.1"), trusted), "172.16.2.1");
  // Desde cualquier otra IP la cabecera se ignora.
  assert.equal(ratePrincipal(req("198.51.100.7", "203.0.113.9"), trusted), "198.51.100.7");
  assert.equal(ratePrincipal(req("198.51.100.7", "203.0.113.9")), "198.51.100.7");
});

type Session = { cookie: string; csrf: string };
async function start(t: test.TestContext, options: { totpRoles?: string[]; secureCookie?: boolean; allowedHosts?: string[] } = {}) {
  let clock = Date.UTC(2026, 11, 16, 15);
  const setupToken = randomUUID();
  const instance = createApp({ databasePath: ":memory:", setupToken, flashdrop: null, now: () => clock, ...options });
  const server = instance.app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(async () => {
    await new Promise<void>((done) => server.close(() => done()));
    instance.store.db.close();
  });
  const port = (server.address() as { port: number }).port;
  const base = "http://127.0.0.1:" + port;
  async function call(path: string, method = "GET", body?: unknown, session?: Session, key?: string) {
    const response = await fetch(base + path, {
      method,
      headers: {
        ...(method === "GET" ? {} : { "Content-Type": "application/json" }),
        ...(session ? { Cookie: session.cookie, "X-FlashDrop-CSRF": session.csrf } : {}),
        ...(key ? { "Idempotency-Key": key } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    return { status: response.status, data: await response.json(), cookie: response.headers.get("set-cookie")?.split(";")[0] };
  }
  const setup = await call("/api/setup", "POST", { setupToken, name: "QA Admin", email: "admin@qa.test", password });
  assert.equal(setup.status, 201);
  const admin: Session = { cookie: setup.cookie!, csrf: setup.data.csrf };
  return {
    ...instance, port, call, admin, setup,
    advance: (ms: number) => { clock += ms; },
    now: () => clock,
  };
}

async function enroll(app: Awaited<ReturnType<typeof start>>, session: Session) {
  const setup = await app.call("/api/totp/setup", "POST", {}, session);
  assert.equal(setup.status, 200);
  assert.match(setup.data.secret, /^[A-Z2-7]{32}$/);
  assert.ok(setup.data.uri.startsWith("otpauth://totp/FlashDrop%20Soporte:"));
  const enabled = await app.call("/api/totp/enable", "POST", { code: totpCode(setup.data.secret, totpStep(app.now())) }, session);
  assert.equal(enabled.status, 200, JSON.stringify(enabled.data));
  return setup.data.secret as string;
}

test("Un perfil con 2FA obligatorio debe activarlo antes de operar y luego lo usa al entrar", async (t) => {
  const app = await start(t, { totpRoles: ["admin"] });
  assert.equal(app.setup.data.totpSetupRequired, true);
  // Sin 2FA solo puede activarlo o cerrar sesión.
  const blocked = await app.call("/api/snapshot", "GET", undefined, app.admin);
  assert.equal(blocked.status, 403);
  assert.equal(blocked.data.totpSetupRequired, true);
  assert.equal((await app.call("/api/session", "GET", undefined, app.admin)).data.totpSetupRequired, true);

  // Activar sin pedir el QR antes no sirve; con un código equivocado, tampoco.
  assert.equal((await app.call("/api/totp/enable", "POST", { code: "000000" }, app.admin)).status, 409);
  const setup = await app.call("/api/totp/setup", "POST", {}, app.admin);
  const wrong = totpCode(setup.data.secret, totpStep(app.now()) + 5);
  assert.equal((await app.call("/api/totp/enable", "POST", { code: wrong }, app.admin)).status, 400);
  const secret = await enroll(app, app.admin);
  assert.notEqual(secret, setup.data.secret, "cada QR genera una clave nueva");
  assert.equal((await app.call("/api/snapshot", "GET", undefined, app.admin)).status, 200);
  assert.equal((await app.call("/api/session", "GET", undefined, app.admin)).data.user.totp, true);
  // Una vez activo no se puede reemplazar sin que Administración lo reinicie.
  assert.equal((await app.call("/api/totp/setup", "POST", {}, app.admin)).status, 409);
  assert.ok(searchAudit(app.store.db, parseAuditFilter({})).items.some((row) => row.action === "totp_activado"));

  // Entrar: con la contraseña correcta pide el código; el código del paso ya usado se rechaza.
  const missing = await app.call("/api/login", "POST", { email: "admin@qa.test", password });
  assert.equal(missing.status, 401);
  assert.equal(missing.data.totpRequired, true);
  assert.equal(missing.cookie, undefined);
  const replay = await app.call("/api/login", "POST", { email: "admin@qa.test", password, code: totpCode(secret, totpStep(app.now())) });
  assert.equal(replay.status, 401);
  assert.equal(replay.data.totpRequired, true);
  app.advance(30_000);
  const code = totpCode(secret, totpStep(app.now()));
  const ok = await app.call("/api/login", "POST", { email: "admin@qa.test", password, code });
  assert.equal(ok.status, 200, JSON.stringify(ok.data));
  assert.equal(ok.data.totpSetupRequired, false);
  // El mismo código no sirve dos veces.
  assert.equal((await app.call("/api/login", "POST", { email: "admin@qa.test", password, code })).status, 401);
  // Con contraseña incorrecta no se revela si la cuenta tiene 2FA.
  const badPassword = await app.call("/api/login", "POST", { email: "admin@qa.test", password: password + "x", code });
  assert.equal(badPassword.status, 401);
  assert.equal(badPassword.data.totpRequired, undefined);
});

test("Al activar el 2FA se cierran las demás sesiones abiertas solo con contraseña", async (t) => {
  const app = await start(t, { totpRoles: ["admin"] });
  // Primera sesión (la de instalación) queda bloqueada esperando 2FA; se abre una segunda con contraseña.
  const second = await app.call("/api/login", "POST", { email: "admin@qa.test", password });
  assert.equal(second.status, 200);
  const other: Session = { cookie: second.cookie!, csrf: second.data.csrf };
  assert.equal((await app.call("/api/snapshot", "GET", undefined, app.admin)).status, 403);
  await enroll(app, other);
  // La sesión previa no validó el segundo factor: ya no existe. La que lo activó sigue operando.
  assert.equal((await app.call("/api/snapshot", "GET", undefined, app.admin)).status, 401);
  assert.equal((await app.call("/api/snapshot", "GET", undefined, other)).status, 200);
  assert.ok(searchAudit(app.store.db, parseAuditFilter({})).items.some((row) => row.action === "totp_activado" && row.reason.includes("demás sesiones")));
});

test("Administración reinicia el 2FA de una cuenta y los perfiles sin obligación entran sin código", async (t) => {
  const app = await start(t, { totpRoles: ["admin"] });
  await enroll(app, app.admin);
  const state = await app.call("/api/snapshot", "GET", undefined, app.admin);
  const created = await app.call("/api/commands", "POST", {
    action: "user_create", revision: state.data.revision,
    payload: { name: "QA Atención", email: "atencion@qa.test", password, role: "atencion", reason: "Alta de agente para QA" },
  }, app.admin, randomUUID());
  assert.equal(created.status, 200, JSON.stringify(created.data));

  // Atención no está obligado: entra sin código y puede activarlo por su cuenta.
  const agentLogin = await app.call("/api/login", "POST", { email: "atencion@qa.test", password });
  assert.equal(agentLogin.status, 200);
  assert.equal(agentLogin.data.totpSetupRequired, false);
  const agent: Session = { cookie: agentLogin.cookie!, csrf: agentLogin.data.csrf };
  await enroll(app, agent);
  app.advance(30_000);
  assert.equal((await app.call("/api/login", "POST", { email: "atencion@qa.test", password })).data.totpRequired, true);

  // La lista de Personal muestra quién tiene 2FA.
  let snapshot = await app.call("/api/snapshot", "GET", undefined, app.admin);
  const agentRow = snapshot.data.users.find((user: { email: string }) => user.email === "atencion@qa.test");
  assert.equal(agentRow.totp, true);

  // Perdió el celular: Administración reinicia el 2FA, se cierran sus sesiones y vuelve a entrar sin código.
  const reset = await app.call("/api/commands", "POST", {
    action: "user_update", revision: snapshot.data.revision,
    payload: { id: agentRow.id, role: "atencion", active: true, resetTotp: true, reason: "Agente perdió el celular" },
  }, app.admin, randomUUID());
  assert.equal(reset.status, 200, JSON.stringify(reset.data));
  assert.equal((await app.call("/api/snapshot", "GET", undefined, agent)).status, 401);
  snapshot = await app.call("/api/snapshot", "GET", undefined, app.admin);
  assert.equal(snapshot.data.users.find((user: { email: string }) => user.email === "atencion@qa.test").totp, false);
  assert.ok(searchAudit(app.store.db, parseAuditFilter({})).items.some((row) => row.reason.includes("Se reinició el segundo factor")));
  assert.equal((await app.call("/api/login", "POST", { email: "atencion@qa.test", password })).status, 200);
});

test("Sin perfiles configurados el 2FA es opcional y el portal funciona como antes", async (t) => {
  const app = await start(t);
  assert.equal(app.setup.data.totpSetupRequired, false);
  assert.equal((await app.call("/api/snapshot", "GET", undefined, app.admin)).status, 200);
});

/** fetch ignora la cabecera Host; node:http la envía tal cual. */
function get(port: number, headers: Record<string, string>) {
  return new Promise<{ status: number; hsts?: string }>((resolve, reject) => {
    const req = request({ host: "127.0.0.1", port, path: "/api/health", headers }, (res) => {
      res.resume();
      resolve({ status: res.statusCode ?? 0, hsts: res.headers["strict-transport-security"] as string | undefined });
    });
    req.on("error", reject);
    req.end();
  });
}

test("Con HTTPS delante se acepta el origen https del dominio y se envía HSTS", async (t) => {
  const https = await start(t, { secureCookie: true, allowedHosts: ["soporte.gessof.cl"] });
  const ok = await get(https.port, { Host: "soporte.gessof.cl", Origin: "https://soporte.gessof.cl" });
  assert.equal(ok.status, 200);
  assert.equal(ok.hsts, "max-age=31536000");
  assert.equal((await get(https.port, { Host: "soporte.gessof.cl", Origin: "https://evil.example" })).status, 403);
  assert.equal((await get(https.port, { Host: "evil.example", Origin: "https://evil.example" })).status, 403);
  // El túnel SSH (http://localhost) sigue sirviendo como acceso de emergencia.
  assert.equal((await get(https.port, { Host: "localhost:" + https.port, Origin: "http://localhost:" + https.port })).status, 200);
  // En el dominio público, con HTTPS activo, un origen http:// se rechaza.
  assert.equal((await get(https.port, { Host: "soporte.gessof.cl", Origin: "http://soporte.gessof.cl" })).status, 403);

  const plain = await start(t, { allowedHosts: ["soporte.gessof.cl"] });
  const noHttps = await get(plain.port, { Host: "soporte.gessof.cl", Origin: "https://soporte.gessof.cl" });
  assert.equal(noHttps.status, 403);
  assert.equal(noHttps.hsts, undefined);
  // Sin HTTPS (instalación por http) el origen http:// del host permitido sigue valiendo.
  assert.equal((await get(plain.port, { Host: "soporte.gessof.cl", Origin: "http://soporte.gessof.cl" })).status, 200);
});
