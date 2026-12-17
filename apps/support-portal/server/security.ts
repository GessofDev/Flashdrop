import { randomBytes, timingSafeEqual, createHash } from "node:crypto";
import type { Express, Request } from "express";
import type { Store } from "./database.ts";
import { ApiError, requireThat } from "./validation.ts";

export function matchesSecret(candidate: unknown, secret: string) {
  if (typeof candidate !== "string" || candidate.length > 256) return false;
  const actual = Buffer.from(candidate);
  const expected = Buffer.from(secret);
  return actual.length === expected.length && timingSafeEqual(actual, expected);
}

/** Hosts extra aceptados además de 127.0.0.1/localhost, como "portal.interno:3000" (FLASHDROP_ALLOWED_HOSTS, separados por coma). */
export function allowedHostsFromEnv(env: NodeJS.ProcessEnv = process.env): string[] {
  return (env.FLASHDROP_ALLOWED_HOSTS ?? "").split(",").map((value) => value.trim().toLowerCase()).filter(Boolean);
}

/**
 * IPs de los proxies de confianza (FLASHDROP_TRUSTED_PROXIES, separadas por coma), por ejemplo la del
 * host del VPS donde corre nginx. Solo desde ellas se acepta X-Forwarded-For.
 */
export function trustedProxiesFromEnv(env: NodeJS.ProcessEnv = process.env): string[] {
  return (env.FLASHDROP_TRUSTED_PROXIES ?? "").split(",").map((value) => normalizeIp(value.trim())).filter(Boolean);
}

function normalizeIp(value: string) {
  return value.toLowerCase().startsWith("::ffff:") ? value.slice(7) : value;
}

/**
 * https: el portal está detrás de un proxy con HTTPS (nginx). Acepta el origen https:// del host
 * permitido y envía HSTS. El acceso por túnel (http://localhost) sigue funcionando; http:// en el dominio público se rechaza.
 */
export function installHttpSecurity(app: Express, extraHosts: string[] = [], options: { https?: boolean; devSockets?: boolean } = {}) {
  app.use((req, res, next) => {
    const nonce = randomBytes(18).toString("base64");
    res.locals.cspNonce = nonce;
    const port = req.socket.localPort;
    const host = String(req.headers.host || "").toLowerCase();
    const suffix = port === 80 ? "" : ":" + port;
    const authorities = new Set(["127.0.0.1" + suffix, "localhost" + suffix, ...extraHosts]);
    const policy = [
      "default-src 'self'", "base-uri 'none'", "object-src 'none'",
      "frame-ancestors 'none'", "form-action 'self'",
      "script-src 'self' 'nonce-" + nonce + "'",
      "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
      "font-src 'self' https://fonts.gstatic.com",
      "img-src 'self' data:",
      "connect-src 'self'" + (options.devSockets ? " ws://127.0.0.1:" + port + " ws://localhost:" + port : ""),
    ].join("; ");
    res.set({
      "Content-Security-Policy": policy,
      "X-Frame-Options": "DENY",
      "X-Content-Type-Options": "nosniff",
      "Referrer-Policy": "no-referrer",
      "Cross-Origin-Resource-Policy": "same-origin",
      "Cache-Control": "no-store",
    });
    if (options.https) res.set("Strict-Transport-Security", "max-age=31536000");
    try {
      requireThat(authorities.has(host), "Host no permitido en esta instalación local.", 403);
      const origin = req.get("origin");
      // Con HTTPS, el origen http:// solo se acepta en loopback (túnel SSH); el dominio público debe llegar por https://.
      const loopback = host === "127.0.0.1" + suffix || host === "localhost" + suffix;
      if (origin) requireThat((origin === "http://" + host && (!options.https || loopback)) || (options.https === true && origin === "https://" + host), "Origen no permitido.", 403);
      if (req.path.startsWith("/api")) {
        requireThat(req.get("sec-fetch-site") !== "cross-site", "Solicitud de otro sitio rechazada.", 403);
        requireThat(["GET", "HEAD", "POST"].includes(req.method), "Método no permitido.", 405);
      }
      next();
    } catch (error) { next(error); }
  });
}

export function consumeRate(store: Store, scope: string, principal: string, limit: number, now: number) {
  const key = createHash("sha256").update(scope + "|" + principal).digest("hex");
  store.transaction(() => {
    store.db.prepare("DELETE FROM attempts WHERE until_at<=?").run(now);
    const existing = store.db.prepare("SELECT key FROM attempts WHERE key=?").get(key);
    const count = store.db.prepare("SELECT count(*) AS total FROM attempts").get() as { total: number };
    requireThat(existing || count.total < 4096, "Límite temporal de solicitudes. Reintenta más tarde.", 429);
    const row = store.db.prepare(
      "INSERT INTO attempts VALUES (?,1,?) ON CONFLICT(key) DO UPDATE SET count=attempts.count+1 RETURNING count"
    ).get(key, now + 15 * 60_000) as { count: number };
    requireThat(row.count <= limit, "Demasiados intentos. Espera 15 minutos.", 429);
  });
}

/**
 * IP del cliente para limitar intentos. Detrás de nginx todas las conexiones llegan desde el proxy;
 * si la conexión viene de un proxy de confianza se usa la última IP de X-Forwarded-For (la que agregó
 * ese proxy). De cualquier otro origen la cabecera se ignora, para que no se pueda falsificar.
 */
export function ratePrincipal(req: Request, trustedProxies: string[] = []) {
  const remote = normalizeIp(req.socket.remoteAddress || "local");
  if (!trustedProxies.includes(remote)) return remote;
  const forwarded = String(req.get("x-forwarded-for") ?? "").split(",").map((value) => value.trim()).filter(Boolean);
  const client = forwarded.at(-1);
  return client && client.length <= 64 ? normalizeIp(client) : remote;
}

export function withScriptNonce(html: string, nonce: string) {
  return html.replace(/<script\b([^>]*)>/gi, (_tag, attributes: string) =>
    '<script nonce="' + nonce + '"' + attributes.replace(/\snonce\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)/gi, "") + ">"
  );
}
