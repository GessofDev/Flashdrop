import "dotenv/config";
import express from "express";
import { createHash, randomBytes, randomUUID, randomInt } from "node:crypto";
import { fileURLToPath } from "node:url";
import { resolve } from "node:path";
import { existsSync, readFileSync } from "node:fs";
import { createServer as createHttpServer } from "node:http";
import { Readable } from "node:stream";
import { installHttpSecurity, allowedHostsFromEnv, trustedProxiesFromEnv, consumeRate, ratePrincipal, matchesSecret, withScriptNonce } from "./security.ts";
import { generateTotpSecret, totpRequiredFor, totpRolesFromEnv, totpUri, verifyTotp } from "./totp.ts";
import { projectSnapshot } from "./projection.ts";
import { requestIdMiddleware, logWithReference } from "./request-context.ts";
import { openDatabase } from "./database.ts";
import {
  ApiError,
  requireThat,
  text,
  hashPassword,
  checkPassword,
} from "./validation.ts";
import { execute, applyPolicyTimers } from "./commands.ts";
import {
  createFlashdropClient, createTicketCache, createTicketSync, flashdropConfigFromEnv,
  parseChange, parseTicketId, supportText, type FlashdropConfig,
} from "./flashdrop.ts";
import { auditCsv, parseAuditFilter, searchAudit } from "./audit.ts";
import { createCourierClient, parseCourierSearch, parseForce } from "./couriers.ts";
import { createOrderSearch, createRestaurantMetrics, parseMetricDays, parseOrderSearch } from "./orders.ts";
import { createRestaurantClient, parseDuration } from "./restaurants.ts";
import { createAuditedRunner, parseEntityId, parseOperationKey, parseReason, parseSearch, SupportConflict } from "./support-actions.ts";
import { serviceConfigFromEnv, type ServiceConfig } from "./upstream.ts";
import {
  PERMISSIONS, can, APP_DATA_ROLES, AUDIT_ROLES, SUPPORT_ACTION_ROLES,
  type User,
  type Action,
} from "../src/v1/model.ts";

export function createApp(
  options: { databasePath?: string; now?: () => number; setupToken?: string; demoMode?: boolean; demoPin?: string; flashdrop?: FlashdropConfig | null; delivery?: ServiceConfig | null; catalog?: ServiceConfig | null; allowedHosts?: string[]; secureCookie?: boolean; trustedProxies?: string[]; totpRoles?: string[]; devServer?: boolean } = {},
) {
  const now = options.now ?? Date.now;
  const setupToken = options.setupToken ?? randomBytes(32).toString("hex");
  const demoMode = options.demoMode ?? false;
  const demoPin = options.demoPin ?? String(randomInt(100000,1000000));
  const store = openDatabase(
    options.databasePath ??
      process.env.FLASHDROP_DB ??
      resolve("data/flashdrop.sqlite"),
    now, demoMode,
  );
  // Reportes de la app (orders-service). Sin configuración, el portal sigue funcionando solo con sus casos locales.
  const flashdropConfig = options.flashdrop === undefined ? flashdropConfigFromEnv() : options.flashdrop;
  const ticketCache = createTicketCache(store.db);
  const flashdrop = flashdropConfig ? createFlashdropClient(flashdropConfig) : null;
  const searchOrders = flashdropConfig ? createOrderSearch(flashdropConfig) : null;
  const restaurantMetrics = flashdropConfig ? createRestaurantMetrics(flashdropConfig) : null;
  const ticketSync = flashdrop ? createTicketSync(flashdrop, ticketCache, now, flashdropConfig?.pageSize) : null;
  // Repartidores (delivery-service) y restaurantes (catalog-service): cada uno con su URL y se activan por separado.
  const deliveryConfig = options.delivery === undefined ? serviceConfigFromEnv("FLASHDROP_DELIVERY_URL") : options.delivery;
  const couriers = deliveryConfig ? createCourierClient(deliveryConfig) : null;
  const catalogConfig = options.catalog === undefined ? serviceConfigFromEnv("FLASHDROP_CATALOG_URL") : options.catalog;
  const restaurants = catalogConfig ? createRestaurantClient(catalogConfig) : null;
  const runAudited = createAuditedRunner(store);
  const app = express();
  app.disable("x-powered-by");
  app.use(requestIdMiddleware);
  // Solo con HTTPS delante (nginx). Los navegadores igual envían la cookie segura a http://localhost,
  // así que el túnel SSH sigue sirviendo como acceso de emergencia.
  const secureCookie = options.secureCookie ?? process.env.FLASHDROP_COOKIE_SECURE === "true";
  const trustedProxies = options.trustedProxies ?? trustedProxiesFromEnv();
  const totpRoles = options.totpRoles ?? totpRolesFromEnv();
  // El websocket de recarga en caliente de Vite solo existe en desarrollo; en producción no se permite en la CSP.
  const devServer = options.devServer ?? (process.env.NODE_ENV !== "production" && !process.argv.includes("--production"));
  installHttpSecurity(app, options.allowedHosts ?? allowedHostsFromEnv(), { https: secureCookie, devSockets: devServer });
  app.use(["/api/setup","/api/login"], (req, _res, next) => {
    try { if(req.method==="POST") consumeRate(store,"auth-ip",ratePrincipal(req,trustedProxies),40,now()); next(); }
    catch(error) { next(error); }
  });
  app.use(["/api/setup","/api/login"], express.json({limit:"8kb"}));
  app.use("/api", express.json({limit:"64kb"}));
  app.use("/api", (req,_res,next) => {
    try {
      if(req.method==="POST") {
        requireThat(req.is("application/json"),"Se requiere JSON.",415);
        requireThat(req.body && typeof req.body==="object" && !Array.isArray(req.body),"Objeto JSON inválido.");
      }
      next();
    } catch(error) { next(error); }
  });
  const digest = (value: string) =>
    createHash("sha256").update(value).digest("hex");
  function sessionToken(req: express.Request) {
    return req.headers.cookie
      ?.split(";")
      .map((value) => value.trim())
      .find((value) => value.startsWith("flashdrop_session="))
      ?.slice("flashdrop_session=".length);
  }
  function login(req: express.Request, res: express.Response, user: User) {
    const previous=sessionToken(req);
    if(previous) store.db.prepare("DELETE FROM sessions WHERE token=?").run(digest(previous));
    store.db.prepare("DELETE FROM sessions WHERE expires<=?").run(now());
    store.db.prepare("DELETE FROM sessions WHERE user_id=? AND token NOT IN (SELECT token FROM sessions WHERE user_id=? ORDER BY expires DESC LIMIT 4)").run(user.id,user.id);
    const token = randomBytes(32).toString("hex"),
      csrf = randomBytes(24).toString("hex");
    store.db
      .prepare("INSERT INTO sessions VALUES (?,?,?,?)")
      .run(digest(token), user.id, csrf, now() + 8 * 3_600_000);
    res.cookie("flashdrop_session", token, {
      httpOnly: true,
      sameSite: "strict",
      secure: secureCookie,
      path: "/",
      maxAge: 8 * 3_600_000,
    });
    return { user, csrf, needsSetup: false, demoMode, totpSetupRequired: totpPending(user) };
  }
  function hasTotp(userId: string) {
    const row = store.db.prepare("SELECT totp_secret IS NOT NULL AS enabled FROM users WHERE id=?").get(userId) as { enabled: number } | undefined;
    return Boolean(row?.enabled);
  }
  /** Su perfil exige 2FA y todavía no lo activa: solo puede activarlo o cerrar sesión. */
  function totpPending(user: User) {
    return totpRequiredFor(user.role, totpRoles) && !hasTotp(user.id);
  }
  function session(req: express.Request) {
    const token = sessionToken(req);
    if (!token) return null;
    const row = store.db
      .prepare(
        "SELECT s.user_id,s.csrf,s.expires,u.name,u.email,u.role,u.active,u.totp_secret IS NOT NULL AS totp FROM sessions s JOIN users u ON u.id=s.user_id WHERE s.token=?",
      )
      .get(digest(token)) as
      | {
          user_id: string;
          csrf: string;
          expires: number;
          name: string;
          email: string;
          role: User["role"];
          active: number;
          totp: number;
        }
      | undefined;
    if (!row || !row.active || row.expires <= now()) return null;
    return {
      user: {
        id: row.user_id,
        name: row.name,
        email: row.email,
        role: row.role,
        active: true,
        totp: Boolean(row.totp),
      },
      csrf: row.csrf,
      totpSetupRequired: totpRequiredFor(row.role, totpRoles) && !row.totp,
    };
  }
  function timers() {
    store.transaction(() => {
      const { data, revision } = store.read();
      const events = applyPolicyTimers(data, now());
      if (events.length) {
        store.save(data, revision + 1);
        events.forEach((event) =>
          store.audit(
            "Sistema",
            "politica_automatica",
            event.entity,
            event.reason,
          ),
        );
      }
    });
  }
  app.get("/api/health", (_req, res) =>
    res.json({
      status: "ok",
      mode: "local",
      payments: "pendiente_de_integracion",
    }),
  );
  app.get("/api/session", (req, res) => {
    res.json({ ...session(req), needsSetup: store.userRows().length === 0 });
  });
  app.post("/api/setup", (req, res, next) => {
    try {
      requireThat(matchesSecret(req.body.setupToken,setupToken),"Código de instalación incorrecto.",403);
      const result = store.transaction(() => {
        requireThat(
          store.userRows().length === 0,
          "La instalación ya tiene una cuenta administradora.",
          409,
        );
        const email = text(req.body.email, "Correo", 5, 200).toLowerCase();
        requireThat(
          /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email),
          "Correo inválido.",
        );
        const user: User = {
          id: randomUUID(),
          name: text(req.body.name, "Nombre", 2, 100),
          email,
          role: "admin",
          active: true,
        };
        store.db
          .prepare(
            "INSERT INTO users (id,name,email,role,password) VALUES (?,?,?,?,?)",
          )
          .run(
            user.id,
            user.name,
            email,
            user.role,
            hashPassword(req.body.password),
          );
        store.audit(
          user.name,
          "instalacion",
          "cuenta_administradora",
          "Primera cuenta local creada.",
        );
        return login(req, res, user);
      });
      res.status(201).json(result);
    } catch (error) {
      next(error);
    }
  });
  // A fixed synthetic hash gives nonexistent accounts the same password work.
  const dummyHash = "$scrypt$32768$8$3$00000000000000000000000000000000$" + "00".repeat(64);
  app.post("/api/login", async (req,res,next) => {
    try {
      const email=text(req.body.email,"Correo",5,200).toLowerCase();
      consumeRate(store,"auth-account",email,10,now());
      const user=store.db.prepare("SELECT * FROM users WHERE email=?").get(email) as (User & {password:string}) | undefined;
      const valid=await checkPassword(req.body.password,user?.password ?? dummyHash);
      // Password verification yields; re-read to honor concurrent deactivation or password changes.
      const fresh=user ? store.db.prepare("SELECT * FROM users WHERE id=?").get(user.id) as (User & {password:string}) | undefined : undefined;
      requireThat(valid && fresh?.active && fresh.password===user?.password,"Correo o contraseña incorrectos.",401);
      const second=store.db.prepare("SELECT totp_secret,totp_step FROM users WHERE id=?").get(fresh.id) as {totp_secret:string|null;totp_step:number};
      if(second.totp_secret) {
        // Contraseña correcta: falta el código. Los intentos cuentan en el mismo límite por cuenta (10 cada 15 min).
        if(typeof req.body.code!=="string" || !req.body.code.trim()) {
          res.status(401).json({error:"Ingresa el código de 6 dígitos de tu app de autenticación.",totpRequired:true});
          return;
        }
        const step=verifyTotp(second.totp_secret,req.body.code,now(),second.totp_step);
        // Se guarda el paso de forma atómica: dos inicios simultáneos con el mismo código no pasan ambos.
        const used=step!==null && store.db.prepare("UPDATE users SET totp_step=? WHERE id=? AND totp_step<?").run(step,fresh.id,step).changes===1;
        if(!used) {
          res.status(401).json({error:"Código incorrecto o ya usado. Espera el siguiente código de la app.",totpRequired:true});
          return;
        }
      }
      res.json(login(req,res,{id:fresh.id,name:fresh.name,email:fresh.email,role:fresh.role,active:true,totp:Boolean(second.totp_secret)}));
    } catch(error) { next(error); }
  });
  app.use("/api", (req, res, next) => {
    const auth = session(req);
    if (!auth) {
      res.status(401).json({ error: "Inicia sesión para continuar." });
      return;
    }
    if (!["GET","HEAD"].includes(req.method) && req.get("X-FlashDrop-CSRF") !== auth.csrf) {
      res.status(403).json({ error: "La sesión cambió. Actualiza la página." });
      return;
    }
    res.locals.user = auth.user;
    if (auth.totpSetupRequired && !["/totp/setup", "/totp/enable", "/logout"].includes(req.path)) {
      res.status(403).json({ error: "Activa el segundo factor (2FA) para continuar.", totpSetupRequired: true });
      return;
    }
    next();
  });
  // Activación del 2FA: primero se genera una clave pendiente (QR) y se confirma con un código válido.
  app.post("/api/totp/setup", (_req, res, next) => {
    try {
      const user = res.locals.user as User;
      requireThat(!hasTotp(user.id), "El segundo factor ya está activo. Para cambiarlo, pide a Administración que lo reinicie.", 409);
      const secret = generateTotpSecret();
      store.db.prepare("UPDATE users SET totp_pending=? WHERE id=?").run(secret, user.id);
      res.json({ secret, uri: totpUri("FlashDrop Soporte", user.email, secret) });
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/totp/enable", (req, res, next) => {
    try {
      const user = res.locals.user as User;
      consumeRate(store, "totp-enable", user.id, 10, now());
      const row = store.db.prepare("SELECT totp_secret,totp_pending FROM users WHERE id=?").get(user.id) as { totp_secret: string | null; totp_pending: string | null };
      requireThat(!row.totp_secret, "El segundo factor ya está activo.", 409);
      requireThat(row.totp_pending, "Primero genera el código QR.", 409);
      const step = verifyTotp(row.totp_pending, req.body.code, now());
      requireThat(step !== null, "Código incorrecto. Revisa que la hora del celular esté al día y usa el código vigente.", 400);
      const current = sessionToken(req);
      store.transaction(() => {
        const changed = store.db
          .prepare("UPDATE users SET totp_secret=totp_pending,totp_pending=NULL,totp_step=? WHERE id=? AND totp_pending=? AND totp_secret IS NULL")
          .run(step, user.id, row.totp_pending).changes;
        requireThat(changed === 1, "La activación cambió mientras tanto. Vuelve a intentarlo.", 409);
        // Las demás sesiones se abrieron sin segundo factor: se cierran y solo queda la que lo activó.
        store.db.prepare("DELETE FROM sessions WHERE user_id=? AND token!=?").run(user.id, current ? digest(current) : "");
        store.audit(user.name, "totp_activado", user.email, "Segundo factor (2FA) activado; se cerraron las demás sesiones.");
      });
      res.json({ ok: true, user: { ...user, totp: true }, totpSetupRequired: false });
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/logout", (req, res) => {
    const token = sessionToken(req);
    if (token) store.db.prepare("DELETE FROM sessions WHERE token=?").run(digest(token));
    res.clearCookie("flashdrop_session", { path: "/" });
    res.json({ ok: true });
  });
  app.get("/api/snapshot", (_req, res, next) => {
    try {
      timers();
      const { data, revision } = store.read();
      const user = res.locals.user as User;
      res.json(projectSnapshot(store,data,revision,user,now(),demoMode));
    } catch (error) {
      next(error);
    }
  });
  function auditReader(res: express.Response) {
    requireThat(AUDIT_ROLES.includes((res.locals.user as User).role), "Tu perfil no tiene permiso para ver la auditoría.", 403);
  }
  app.get("/api/audit", (req, res, next) => {
    try {
      auditReader(res);
      const page = req.query.page === undefined ? 0 : Number(req.query.page);
      requireThat(Number.isInteger(page) && page >= 0 && page <= 1_000_000, "Página inválida.");
      res.json(searchAudit(store.db, parseAuditFilter(req.query), page));
    } catch (error) {
      next(error);
    }
  });
  app.get("/api/audit/export", (req, res, next) => {
    try {
      auditReader(res);
      const rows = auditCsv(store.db, parseAuditFilter(req.query));
      res.set({ "Content-Type": "text/csv; charset=utf-8", "Content-Disposition": 'attachment; filename="flashdrop-auditoria.csv"', "Cache-Control": "no-store" });
      Readable.from(rows).on("error", (error) => res.destroy(error)).pipe(res);
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/commands", (req, res, next) => {
    try {
      const actor = res.locals.user as User;
      const action = text(req.body.action, "Acción") as Action;
      requireThat(Object.hasOwn(PERMISSIONS, action), "Acción desconocida.");
      requireThat(can(actor.role,action),"Tu perfil no tiene permiso para esta acción.",403);
      const key = text(
        req.get("Idempotency-Key"),
        "Clave de operación",
        8,
        200,
      );
      const hash = digest(JSON.stringify(req.body));
      const result = store.transaction(() => {
        const existing = store.db
          .prepare(
            "SELECT digest,response FROM commands WHERE id=? AND user_id=?",
          )
          .get(key, actor.id) as
          { digest: string; response: string } | undefined;
        if (existing) {
          requireThat(
            existing.digest === hash,
            "La clave ya corresponde a otra operación.",
            409,
          );
          return JSON.parse(existing.response);
        }
        const { data, revision } = store.read();
        const events = applyPolicyTimers(data, now());
        if (events.length) {
          // Esta transacción se confirma con la respuesta de conflicto; la operación se reevaluará con datos vigentes.
          store.save(data, revision + 1);
          events.forEach((event) =>
            store.audit(
              "Sistema",
              "politica_automatica",
              event.entity,
              event.reason,
            ),
          );
          return { conflict: true, revision: revision + 1 };
        }
        requireThat(
          req.body.revision === revision,
          "Los datos cambiaron. Actualiza y vuelve a revisar la acción.",
          409,
        );
        requireThat(
          req.body.payload &&
            typeof req.body.payload === "object" &&
            !Array.isArray(req.body.payload),
          "Datos de operación inválidos.",
        );
        const output = execute(
          store,
          data,
          actor,
          action,
          req.body.payload,
          now(), { demoMode, demoPin },
        );
        store.save(data, revision + 1);
        store.audit(actor.name, action, output.entity, output.reason);
        const response = {
          ok: true,
          revision: revision + 1,
          entity: output.entity,
        };
        store.db
          .prepare("INSERT INTO commands VALUES (?,?,?,?)")
          .run(key, actor.id, hash, JSON.stringify(response));
        return response;
      });
      if (result.conflict) {
        res
          .status(409)
          .json({
            error:
              "Se aplicó una política automática. Actualiza y revisa el pedido.",
          });
        return;
      }
      res.json(result);
    } catch (error) {
      next(error);
    }
  });
  function ticketActor(res: express.Response) {
    const actor = res.locals.user as User;
    requireThat(APP_DATA_ROLES.includes(actor.role), "Tu perfil no tiene permiso para esta acción.", 403);
    return actor;
  }
  function requireFlashdrop() {
    requireThat(flashdrop && ticketSync, "La conexión con la app no está configurada en este portal.", 503);
    return { client: flashdrop, sync: ticketSync };
  }
  app.get("/api/app-tickets", (_req, res, next) => {
    try {
      ticketActor(res);
      const cursor = ticketCache.cursor();
      res.json({
        enabled: Boolean(flashdrop),
        lastSyncAt: cursor.lastOk,
        lastError: cursor.lastError,
        tickets: flashdrop ? ticketCache.list() : [],
      });
    } catch (error) {
      next(error);
    }
  });
  // Al abrir un reporte se trae la versión vigente desde FlashDrop. Si no responde, se muestra la copia local avisando.
  app.get("/api/app-tickets/:id", async (req, res, next) => {
    try {
      ticketActor(res);
      const { client } = requireFlashdrop();
      const id = parseTicketId(req.params.id);
      try {
        const ticket = await client.get(id);
        ticketCache.upsert(ticket);
        res.json({ ticket, stale: false });
      } catch (error) {
        const cached = ticketCache.find(id);
        if (!cached || (error as { status?: number }).status === 404) throw error;
        res.json({ ticket: cached, stale: true, reference: res.locals.requestId });
      }
    } catch (error) {
      next(error);
    }
  });
  // Pedido del reporte: datos, productos, totales, bitácora de reparto y reembolsos. Siempre en vivo, sin copia local.
  app.get("/api/app-tickets/:id/order", async (req, res, next) => {
    try {
      ticketActor(res);
      const { client } = requireFlashdrop();
      const ticket = ticketCache.find(parseTicketId(req.params.id));
      requireThat(ticket, "Reporte no encontrado. Sincroniza y vuelve a intentar.", 404);
      requireThat(ticket.orderId, "Este reporte no tiene un pedido asociado.", 404);
      res.json(await client.order(ticket.orderId));
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/app-tickets/sync", async (_req, res, next) => {
    try {
      ticketActor(res);
      const { sync } = requireFlashdrop();
      const received = await sync.syncNow();
      res.json({ ok: true, received });
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/app-tickets/:id/messages", async (req, res, next) => {
    try {
      const actor = ticketActor(res);
      const { client } = requireFlashdrop();
      const id = parseTicketId(req.params.id);
      const body = supportText(req.body.body, "Respuesta", 2);
      const ticket = await client.reply(id, actor.email, body);
      ticketCache.upsert(ticket);
      store.audit(actor.name, "app_ticket_reply", ticket.code, "Respuesta enviada al usuario de la app.");
      res.status(201).json(ticket);
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/app-tickets/:id/changes", async (req, res, next) => {
    try {
      const actor = ticketActor(res);
      const { client } = requireFlashdrop();
      const id = parseTicketId(req.params.id);
      const change = parseChange(req.body, actor.email);
      try {
        const ticket = await client.update(id, actor.email, change);
        ticketCache.upsert(ticket);
        const summary = [
          change.status && "estado " + change.status,
          change.priority && "prioridad " + change.priority,
          change.assignedTo && "tomado por " + actor.email,
        ].filter(Boolean).join(", ");
        store.audit(actor.name, "app_ticket_update", ticket.code, "Cambio en reporte de la app: " + (summary || "resumen de resolución"));
        res.json(ticket);
      } catch (error) {
        // Otro agente lo cambió: refrescamos la copia local para que la vista muestre la versión vigente.
        if ((error as { status?: number }).status === 409) {
          await client.get(id).then((fresh) => ticketCache.upsert(fresh)).catch(() => undefined);
        }
        throw error;
      }
    } catch (error) {
      next(error);
    }
  });
  const EMPTY_PAGE = { enabled: false, items: [], page: 0, totalPages: 0, total: 0 };
  // Buscador de pedidos: por código, cliente, estado, fecha, restaurante o repartidor.
  app.get("/api/app-orders", async (req, res, next) => {
    try {
      ticketActor(res);
      if (!searchOrders) {
        res.json(EMPTY_PAGE);
        return;
      }
      const { filter, page } = parseOrderSearch(req.query);
      res.json({ enabled: true, ...(await searchOrders(filter, page)) });
    } catch (error) {
      next(error);
    }
  });
  // Detalle de un pedido por id, por ejemplo desde la ficha de un repartidor. Siempre en vivo, sin copia local.
  app.get("/api/app-orders/:id", async (req, res, next) => {
    try {
      ticketActor(res);
      const { client } = requireFlashdrop();
      res.json(await client.order(parseEntityId(req.params.id, "Pedido")));
    } catch (error) {
      next(error);
    }
  });
  /** Bloquear y pausar: solo Supervisión y Administración. */
  function supportActor(res: express.Response) {
    const actor = res.locals.user as User;
    requireThat(SUPPORT_ACTION_ROLES.includes(actor.role), "Tu perfil no tiene permiso para esta acción.", 403);
    return actor;
  }
  const courierEntity = (id: number) => "Repartidor " + id;
  function requireCouriers() {
    requireThat(couriers, "La conexión con los repartidores no está configurada en este portal.", 503);
    return couriers;
  }
  app.get("/api/couriers", async (req, res, next) => {
    try {
      ticketActor(res);
      if (!couriers) {
        res.json(EMPTY_PAGE);
        return;
      }
      const { q, page } = parseCourierSearch(req.query);
      res.json({ enabled: true, ...(await couriers.search(q, page)) });
    } catch (error) {
      next(error);
    }
  });
  app.get("/api/couriers/:id", async (req, res, next) => {
    try {
      ticketActor(res);
      const id = parseEntityId(req.params.id, "Repartidor");
      const courier = await requireCouriers().get(id);
      res.json({ courier, history: store.auditFor(courierEntity(id)) });
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/couriers/:id/block", async (req, res, next) => {
    try {
      const actor = supportActor(res), client = requireCouriers();
      const id = parseEntityId(req.params.id, "Repartidor"), entity = courierEntity(id);
      const key = parseOperationKey(req.get("Idempotency-Key")), reason = parseReason(req.body.reason), force = parseForce(req.body.force);
      let released = true;
      const courier = await runAudited({
        actor, key, entity, reason, content: [reason, force], done: "repartidor_bloqueado", unconfirmed: "bloqueo_sin_confirmar",
        detail: () => reason + (released ? (force ? " (se bloqueó aunque tenía un pedido en curso)" : "") : " (quedó bloqueado, pero FlashDrop no pudo liberar el pedido en curso)"),
        run: async () => {
          const result = await client.block(id, actor.email, key, reason, force);
          released = !result.releaseFailed;
          return result.courier;
        },
      });
      res.json({ courier, history: store.auditFor(entity) });
    } catch (error) {
      next(error);
    }
  });
  // Repartidor ya bloqueado que sigue con un pedido sin retirar: se vuelve a pedir que lo liberen.
  app.post("/api/couriers/:id/release", async (req, res, next) => {
    try {
      const actor = supportActor(res), client = requireCouriers();
      const id = parseEntityId(req.params.id, "Repartidor"), entity = courierEntity(id);
      const key = parseOperationKey(req.get("Idempotency-Key")), reason = parseReason(req.body.reason);
      const courier = await runAudited({
        actor, key, entity, reason, content: [reason], done: "liberacion_reintentada", unconfirmed: "liberacion_sin_confirmar",
        run: async () => {
          const before = await client.get(id);
          requireThat(before.blocked && before.orderId !== null, "El repartidor ya no tiene un pedido pendiente de liberar.", 409);
          const result = await client.block(id, actor.email, key, reason, true, true).catch((error) => {
            if (error instanceof SupportConflict) throw new SupportConflict("El pedido FD-" + before.orderId + " ya no se puede liberar: el repartidor lo retiró o cambió de estado. Revísalo en Pedidos.", { conflict: "state" });
            throw error;
          });
          if (result.releaseFailed) throw new ApiError(502, "FlashDrop todavía no pudo liberar el pedido FD-" + before.orderId + ". Intenta de nuevo en unos minutos.");
          return result.courier;
        },
      });
      res.json({ courier, history: store.auditFor(entity) });
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/couriers/:id/unblock", async (req, res, next) => {
    try {
      const actor = supportActor(res), client = requireCouriers();
      const id = parseEntityId(req.params.id, "Repartidor"), entity = courierEntity(id);
      const key = parseOperationKey(req.get("Idempotency-Key")), reason = parseReason(req.body.reason);
      const courier = await runAudited({
        actor, key, entity, reason, content: [reason], done: "repartidor_desbloqueado", unconfirmed: "desbloqueo_sin_confirmar",
        run: () => client.unblock(id, actor.email, key, reason),
      });
      res.json({ courier, history: store.auditFor(entity) });
    } catch (error) {
      next(error);
    }
  });
  function requireRestaurants() {
    requireThat(restaurants, "La conexión con los restaurantes no está configurada en este portal.", 503);
    return restaurants;
  }
  app.get("/api/restaurants", async (req, res, next) => {
    try {
      ticketActor(res);
      if (!restaurants) {
        res.json(EMPTY_PAGE);
        return;
      }
      const { q, page } = parseSearch(req.query, 100);
      res.json({ enabled: true, ...(await restaurants.search(q, page)) });
    } catch (error) {
      next(error);
    }
  });
  app.get("/api/restaurants/:id", async (req, res, next) => {
    try {
      ticketActor(res);
      res.json(await requireRestaurants().get(parseEntityId(req.params.id, "Restaurante")));
    } catch (error) {
      next(error);
    }
  });
  // Métricas del restaurante: las calcula orders, no catalog. Sin orders configurado la ficha simplemente no las muestra.
  app.get("/api/restaurants/:id/metrics", async (req, res, next) => {
    try {
      ticketActor(res);
      const id = parseEntityId(req.params.id, "Restaurante"), days = parseMetricDays(req.query.days);
      if (!restaurantMetrics) {
        res.json({ enabled: false });
        return;
      }
      const to = now();
      res.json({ enabled: true, days, ...(await restaurantMetrics(id, to - days * 86_400_000, to)) });
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/restaurants/:id/pause", async (req, res, next) => {
    try {
      const actor = supportActor(res), client = requireRestaurants();
      const id = parseEntityId(req.params.id, "Restaurante"), key = parseOperationKey(req.get("Idempotency-Key"));
      const reason = parseReason(req.body.reason), duration = parseDuration(req.body.duration);
      const length = { ONE_HOUR: "por 1 hora", UNTIL_CLOSE: "hasta el cierre", INDEFINITE: "sin plazo" }[duration];
      res.json(await runAudited({
        actor, key, entity: "Restaurante " + id, reason, content: [reason, duration], done: "restaurante_pausado", unconfirmed: "pausa_sin_confirmar",
        detail: reason + " (" + length + ")", run: () => client.pause(id, actor.email, key, reason, duration),
      }));
    } catch (error) {
      next(error);
    }
  });
  app.post("/api/restaurants/:id/resume", async (req, res, next) => {
    try {
      const actor = supportActor(res), client = requireRestaurants();
      const id = parseEntityId(req.params.id, "Restaurante"), key = parseOperationKey(req.get("Idempotency-Key")), reason = parseReason(req.body.reason);
      res.json(await runAudited({
        actor, key, entity: "Restaurante " + id, reason, content: [reason], done: "restaurante_reanudado", unconfirmed: "reanudacion_sin_confirmar",
        run: () => client.resume(id, actor.email, key, reason),
      }));
    } catch (error) {
      next(error);
    }
  });
  app.use("/api", (_req, res) =>
    res.status(404).json({ error: "Ruta no encontrada." }),
  );
  app.use(
    (
      error: Error & { type?: string },
      req: express.Request,
      res: express.Response,
      _next: express.NextFunction,
    ) => {
      const status =
        error instanceof ApiError
          ? error.status
          : error.type === "entity.too.large" ? 413 : error.type === "entity.parse.failed"
            ? 400
            : 500;
      // Desde 500 se entrega el código de referencia para escalar a desarrollo; el detalle queda solo en el log.
      const reference = status >= 500 ? (res.locals.requestId as string | undefined) : undefined;
      if (status === 500) logWithReference(req.method + " " + req.path + ": " + (error.stack ?? error.message), reference);
      res
        .status(status)
        .json({
          error:
            status === 500
              ? "No se pudo completar la operación."
              : error.message,
          ...(reference ? { reference } : {}),
          ...(error instanceof SupportConflict ? error.data : {}),
        });
    },
  );
  return { app, store, timers, setupToken, demoPin, demoMode, ticketSync, ticketCache };
}

async function start() {
  const { app, store, timers, setupToken, demoPin, demoMode, ticketSync } = createApp({demoMode:process.env.FLASHDROP_DEMO==="true"});
  const listener=createHttpServer(app);
  listener.requestTimeout=15000; listener.headersTimeout=10000; listener.keepAliveTimeout=5000; listener.maxHeadersCount=40; listener.maxRequestsPerSocket=100;
  let closeFrontend: (() => Promise<void>) | undefined;
  if (
    process.env.NODE_ENV === "production" ||
    process.argv.includes("--production")
  ) {
    requireThat(
      existsSync(resolve("dist/index.html")),
      "Ejecuta pnpm build antes de iniciar.",
    );
    app.use(express.static(resolve("dist")));
    app.get("*", (_req, res) => res.sendFile(resolve("dist/index.html")));
  } else {
    const { createServer } = await import("vite");
    const vite = await createServer({
      server: { middlewareMode: true, hmr: {server:listener} },
      appType: "custom",
    });
    app.use(vite.middlewares);
    app.get("*",async (req,res,next)=>{
      try {
        const html=await vite.transformIndexHtml(req.originalUrl,readFileSync(resolve("index.html"),"utf8"));
        res.type("html").send(withScriptNonce(html,res.locals.cspNonce));
      } catch(error) { next(error); }
    });
    closeFrontend = () => vite.close();
  }
  const port = Number(process.env.PORT || 3000);
  // 127.0.0.1 por defecto. En la EC2 de Floci se usa HOST=0.0.0.0: la instancia no publica puertos
  // (sin regla de ingreso CIDR), así que solo la alcanzan el host del VPS y su red Docker.
  const host = process.env.HOST || "127.0.0.1";
  listener.listen(port,host,()=>{
    console.log("FlashDrop V1 · http://"+host+":"+port);
    if(store.userRows().length===0) console.log("Código para crear la primera cuenta (solo en este equipo): "+setupToken);
    if(demoMode) console.log("Modo demostración. PIN temporal de ejemplos: "+demoPin);
  });
  const policyJob = setInterval(() => {
    try {
      timers();
    } catch (error) {
      console.error(
        "No se pudieron aplicar los plazos automáticos.",
        (error as Error).message,
      );
    }
  }, 5000);
  const syncEvery = Math.max(5000, Number(process.env.FLASHDROP_SYNC_MS) || 30000);
  const syncTickets = () => {
    ticketSync?.syncNow().catch((error) =>
      console.error("No se pudieron sincronizar los reportes de la app.", (error as Error).message),
    );
  };
  if (ticketSync) {
    console.log("Reportes de la app: sincronizando cada " + syncEvery / 1000 + " s.");
    syncTickets();
  } else console.log("Reportes de la app: sin configurar (FLASHDROP_ORDERS_URL y FLASHDROP_INTERNAL_API_KEY).");
  const ticketJob = ticketSync ? setInterval(syncTickets, syncEvery) : undefined;
  const shutdown = () => {
    clearInterval(policyJob);
    clearInterval(ticketJob);
    listener.close(async () => {
      await closeFrontend?.();
      store.db.close();
      process.exit(0);
    });
  };
  process.once("SIGINT", shutdown);
  process.once("SIGTERM", shutdown);
}
const invoked =
  process.argv[1] &&
  resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (invoked)
  start().catch((error) => {
    console.error(error.message);
    process.exitCode = 1;
  });
