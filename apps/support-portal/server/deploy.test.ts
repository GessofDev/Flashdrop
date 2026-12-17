// Ajustes para correr el portal en la EC2 de Floci: hosts permitidos y cookie segura.
import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import { request } from "node:http";
import { readFileSync } from "node:fs";
import { createApp } from "./index.ts";
import { allowedHostsFromEnv } from "./security.ts";

async function start(t: test.TestContext, options: { allowedHosts?: string[]; secureCookie?: boolean; devServer?: boolean }) {
  const setupToken = randomUUID();
  const instance = createApp({ databasePath: ":memory:", setupToken, flashdrop: null, ...options });
  const server = instance.app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(async () => {
    await new Promise<void>((done) => server.close(() => done()));
    instance.store.db.close();
  });
  const port = (server.address() as { port: number }).port;
  return { base: "http://127.0.0.1:" + port, port, setupToken };
}

/** fetch ignora la cabecera Host; node:http la envía tal cual. */
function statusWithHost(port: number, host: string, origin?: string) {
  return new Promise<number>((resolve, reject) => {
    const req = request({ host: "127.0.0.1", port, path: "/api/health", headers: { Host: host, ...(origin ? { Origin: origin } : {}) } }, (res) => {
      res.resume();
      resolve(res.statusCode ?? 0);
    });
    req.on("error", reject);
    req.end();
  });
}

test("FLASHDROP_ALLOWED_HOSTS se lee como lista separada por coma", () => {
  assert.deepEqual(allowedHostsFromEnv({ FLASHDROP_ALLOWED_HOSTS: " Portal.Interno:3000 , 100.64.0.5:3000,," }), ["portal.interno:3000", "100.64.0.5:3000"]);
  assert.deepEqual(allowedHostsFromEnv({}), []);
});

test("Un host extra configurado se acepta y cualquier otro sigue rechazado", async (t) => {
  const app = await start(t, { allowedHosts: ["portal.interno:3000"] });
  assert.equal(await statusWithHost(app.port, "portal.interno:3000"), 200);
  assert.equal(await statusWithHost(app.port, "PORTAL.INTERNO:3000"), 200);
  assert.equal(await statusWithHost(app.port, "otro.interno:3000"), 403);
  assert.equal(await statusWithHost(app.port, "127.0.0.1:" + app.port), 200);
  // El origen debe coincidir con el host permitido.
  assert.equal(await statusWithHost(app.port, "portal.interno:3000", "http://evil.example"), 403);
  assert.equal(await statusWithHost(app.port, "portal.interno:3000", "http://portal.interno:3000"), 200);
});

test("La cookie de sesión lleva Secure solo cuando se pide", async (t) => {
  const password = "QA-" + randomUUID();
  for (const secureCookie of [false, true]) {
    const app = await start(t, { secureCookie });
    const response = await fetch(app.base + "/api/setup", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ setupToken: app.setupToken, name: "QA Admin", email: "admin@qa.test", password }),
    });
    assert.equal(response.status, 201);
    const cookie = response.headers.get("set-cookie") ?? "";
    assert.match(cookie, /HttpOnly/i);
    assert.equal(/;\s*Secure/i.test(cookie), secureCookie);
  }
});

test("La CSP solo permite el websocket de Vite en desarrollo", async (t) => {
  for (const devServer of [false, true]) {
    const app = await start(t, { devServer });
    const csp = (await fetch(app.base + "/api/health")).headers.get("content-security-policy") ?? "";
    assert.match(csp, /connect-src 'self'/);
    assert.equal(/ws:\/\//.test(csp), devServer, "devServer=" + devServer);
  }
});

test("El despliegue exige 2FA a todos los perfiles salvo que se indique otra cosa", () => {
  const script = readFileSync(new URL("../deploy/floci-ec2/deploy.sh", import.meta.url), "utf8");
  assert.match(script, /^TOTP_ROLES="\$\{FLASHDROP_TOTP_ROLES-\*\}"$/m);
});
