import "dotenv/config";
import express from "express";
import { createHash, randomBytes, randomUUID, randomInt } from "node:crypto";
import { fileURLToPath } from "node:url";
import { resolve } from "node:path";
import { existsSync, readFileSync } from "node:fs";
import { createServer as createHttpServer } from "node:http";
import { installHttpSecurity, consumeRate, ratePrincipal, matchesSecret, withScriptNonce } from "./security.ts";
import { projectSnapshot } from "./projection.ts";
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
  PERMISSIONS, can,
  type User,
  type Action,
} from "../src/v1/model.ts";

export function createApp(
  options: { databasePath?: string; now?: () => number; setupToken?: string; demoMode?: boolean; demoPin?: string } = {},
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
  const app = express();
  app.disable("x-powered-by");
  installHttpSecurity(app);
  app.use(["/api/setup","/api/login"], (req, _res, next) => {
    try { if(req.method==="POST") consumeRate(store,"auth-ip",ratePrincipal(req),40,now()); next(); }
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
  function login(req: express.Request, res: express.Response, user: User) {
    const previous=req.headers.cookie?.split(";").map(value=>value.trim()).find(value=>value.startsWith("flashdrop_session="))?.slice("flashdrop_session=".length);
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
      secure: false,
      path: "/",
      maxAge: 8 * 3_600_000,
    });
    return { user, csrf, needsSetup: false, demoMode };
  }
  function session(req: express.Request) {
    const cookie = req.headers.cookie
      ?.split(";")
      .map((value) => value.trim())
      .find((value) => value.startsWith("flashdrop_session="));
    if (!cookie) return null;
    const token = cookie.slice("flashdrop_session=".length);
    const row = store.db
      .prepare(
        "SELECT s.user_id,s.csrf,s.expires,u.name,u.email,u.role,u.active FROM sessions s JOIN users u ON u.id=s.user_id WHERE s.token=?",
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
      },
      csrf: row.csrf,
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
      res.json(login(req,res,{id:fresh.id,name:fresh.name,email:fresh.email,role:fresh.role,active:true}));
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
    next();
  });
  app.post("/api/logout", (req, res) => {
    const token = req.headers.cookie
      ?.split(";")
      .map((value) => value.trim())
      .find((value) => value.startsWith("flashdrop_session="));
    if (token)
      store.db
        .prepare("DELETE FROM sessions WHERE token=?")
        .run(digest(token.slice("flashdrop_session=".length)));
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
  app.use("/api", (_req, res) =>
    res.status(404).json({ error: "Ruta no encontrada." }),
  );
  app.use(
    (
      error: Error & { type?: string },
      _req: express.Request,
      res: express.Response,
      _next: express.NextFunction,
    ) => {
      const status =
        error instanceof ApiError
          ? error.status
          : error.type === "entity.too.large" ? 413 : error.type === "entity.parse.failed"
            ? 400
            : 500;
      if (status === 500) console.error(error.message);
      res
        .status(status)
        .json({
          error:
            status === 500
              ? "No se pudo completar la operación."
              : error.message,
        });
    },
  );
  return { app, store, timers, setupToken, demoPin, demoMode };
}

async function start() {
  const { app, store, timers, setupToken, demoPin, demoMode } = createApp({demoMode:process.env.FLASHDROP_DEMO==="true"});
  const listener=createHttpServer(app);
  listener.requestTimeout=15000; listener.headersTimeout=10000; listener.keepAliveTimeout=5000; listener.maxHeadersCount=40; listener.maxRequestsPerSocket=100;
  let closeFrontend: (() => Promise<void>) | undefined;
  if (
    process.env.NODE_ENV === "production" ||
    process.argv.includes("--production")
  ) {
    requireThat(
      existsSync(resolve("dist/index.html")),
      "Ejecuta npm run build antes de iniciar.",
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
  listener.listen(port,"127.0.0.1",()=>{
    console.log("FlashDrop V1 local · http://127.0.0.1:"+port);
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
  const shutdown = () => {
    clearInterval(policyJob);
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
