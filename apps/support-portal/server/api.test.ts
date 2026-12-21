import test from "node:test";
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { resolve, join } from "node:path";
import { createApp } from "./index.ts";
import type { Action, Role, Snapshot } from "../src/v1/model.ts";

const password = "Local-QA-Password-2026!";
type Login = { cookie: string; csrf: string; id: string };
async function fixture(t: test.TestContext, persistent = false) {
  let clock = Date.UTC(2026, 10, 11, 15);
  const folder = persistent
    ? mkdtempSync(join(tmpdir(), "flashdrop-test-"))
    : null;
  const databasePath = folder ? join(folder, "test.sqlite") : ":memory:";
  const instance = createApp({ databasePath, now: () => clock, setupToken:"qa-setup-token", demoMode:true, demoPin:"qa-demo-pin" });
  const server = instance.app.listen(0, "127.0.0.1");
  await once(server, "listening");
  const address = server.address();
  assert.ok(address && typeof address === "object");
  const base = "http://127.0.0.1:" + address.port;
  let closed = false;
  async function close() {
    if (closed) return;
    closed = true;
    await new Promise<void>((done, error) =>
      server.close((cause) => (cause ? error(cause) : done())),
    );
    instance.store.db.close();
  }
  t.after(async () => {
    await close();
    if (folder) {
      assert.ok(
        resolve(folder).startsWith(resolve(tmpdir()) + "\\") ||
          resolve(folder).startsWith(resolve(tmpdir()) + "/"),
      );
      assert.ok(folder.includes("flashdrop-test-"));
      rmSync(folder, { recursive: true, force: true });
    }
  });
  async function call(
    path: string,
    method = "GET",
    body?: unknown,
    login?: Login,
    key?: string,
  ) {
    const response = await fetch(base + path, {
      method,
      headers: {
        ...(method === "GET" ? {} : { "Content-Type": "application/json" }),
        ...(login
          ? { Cookie: login.cookie, "X-FlashDrop-CSRF": login.csrf }
          : {}),
        ...(key ? { "Idempotency-Key": key } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    return {
      status: response.status,
      data: await response.json(),
      cookie: response.headers.get("set-cookie")?.split(";")[0],
    };
  }
  const initial = await call("/api/setup", "POST", {
    setupToken:"qa-setup-token",
    name: "QA Administración",
    email: "admin@qa.test",
    password,
  });
  assert.equal(initial.status, 201);
  const admin: Login = {
    cookie: initial.cookie!,
    csrf: initial.data.csrf,
    id: initial.data.user.id,
  };
  async function snapshot(login = admin): Promise<Snapshot> {
    const response = await call("/api/snapshot", "GET", undefined, login);
    assert.equal(response.status, 200);
    return response.data;
  }
  async function command(
    login: Login,
    action: Action,
    payload: Record<string, unknown>,
  ) {
    const state = await snapshot(login);
    return call(
      "/api/commands",
      "POST",
      {
        action,
        revision: state.revision,
        payload: {
          reason: "Evidencia y motivo documentados para QA",
          ...payload,
        },
      },
      login,
      randomUUID(),
    );
  }
  const users = {} as Record<Role, Login>;
  users.admin = admin;
  for (const role of [
    "atencion",
    "operaciones",
    "supervision",
    "finanzas",
    "analisis",
  ] as Role[]) {
    const response = await command(admin, "user_create", {
      name: "QA " + role,
      email: role + "@qa.test",
      password,
      role,
    });
    assert.equal(response.status, 200, JSON.stringify(response.data));
    const login = await call("/api/login", "POST", {
      email: role + "@qa.test",
      password,
    });
    users[role] = {
      cookie: login.cookie!,
      csrf: login.data.csrf,
      id: login.data.user.id,
    };
  }
  async function renewSessions() {
    for (const role of Object.keys(users) as Role[]) {
      const login = await call("/api/login", "POST", {
        email: role === "admin" ? "admin@qa.test" : role + "@qa.test",
        password,
      });
      assert.equal(login.status, 200);
      Object.assign(users[role], {
        cookie: login.cookie!,
        csrf: login.data.csrf,
        id: login.data.user.id,
      });
    }
  }
  return {
    ...instance,
    server,
    base,
    users,
    admin,
    call,
    snapshot,
    command,
    close,
    databasePath,
    renewSessions,
    setClock: (value: number) => {
      clock = value;
    },
    now: () => clock,
  };
}

test("Sesiones, CSRF y permisos se verifican en el servidor", async (t) => {
  const f = await fixture(t);
  assert.equal((await f.call("/api/snapshot")).status, 401);
  assert.equal(
    (
      await f.call("/api/setup", "POST", {
        setupToken:"qa-setup-token",
        email: "otro@qa.test",
        password,
        name: "Otro",
      })
    ).status,
    409,
  );
  assert.equal(
    (
      await f.command(f.users.operaciones, "pin_decide", {
        id: "PIN-inexistente",
        approved: true,
      })
    ).status,
    403,
  );
  assert.equal(
    (
      await f.command(f.users.finanzas, "refund_approve", {
        id: "REF-inexistente",
      })
    ).status,
    403,
  );
  assert.equal(
    (
      await f.command(f.users.atencion, "payout_decide", {
        id: "PAG-inexistente",
        approved: true,
      })
    ).status,
    403,
  );
  const analyst = await f.snapshot(f.users.analisis);
  assert.equal(analyst.orders.length, 0);
  assert.equal(analyst.users.length, 0);
  assert.equal("audit" in analyst, false);
  assert.ok(analyst.metrics.orders > 0);
  const csrf = await f.call(
    "/api/commands",
    "POST",
    { action: "incident_create", payload: {} },
    { ...f.admin, csrf: "incorrecto" },
    randomUUID(),
  );
  assert.equal(csrf.status, 403);
  assert.equal(
    (
      await f.command(f.admin, "user_update", {
        id: f.admin.id,
        role: "admin",
        active: false,
      })
    ).status,
    400,
  );
  const revoked = await f.command(f.admin, "user_update", {
    id: f.users.operaciones.id,
    role: "operaciones",
    active: false,
  });
  assert.equal(revoked.status, 200);
  assert.equal(
    (await f.call("/api/snapshot", "GET", undefined, f.users.operaciones))
      .status,
    401,
  );
});

test("Pago excepcional separa preparación, aprobación y comprobante, con idempotencia", async (t) => {
  const f = await fixture(t);
  const order = (await f.snapshot()).orders.find((item) => item.courier)!;
  assert.equal(
    (
      await f.command(f.users.operaciones, "payout_request", {
        orderId: order.id,
        amount: 2500,
      })
    ).status,
    200,
  );
  const payout = (await f.snapshot()).payouts[0];
  assert.equal(
    (
      await f.command(f.users.finanzas, "payout_paid", {
        id: payout.id,
        reference: "QA-COMPROBANTE-01",
      })
    ).status,
    409,
  );
  assert.equal(
    (
      await f.command(f.users.supervision, "payout_decide", {
        id: payout.id,
        approved: true,
      })
    ).status,
    200,
  );
  const state = await f.snapshot(f.users.finanzas),
    key = randomUUID();
  const body = {
    action: "payout_paid",
    revision: state.revision,
    payload: {
      id: payout.id,
      reference: "QA-COMPROBANTE-01",
      reason: "Transferencia externa comprobada",
    },
  };
  const first = await f.call(
    "/api/commands",
    "POST",
    body,
    f.users.finanzas,
    key,
  );
  const second = await f.call(
    "/api/commands",
    "POST",
    body,
    f.users.finanzas,
    key,
  );
  assert.equal(first.status, 200);
  assert.deepEqual(first.data, second.data);
  assert.equal((await f.snapshot()).payouts[0].status, "pago_registrado");
  const different = await f.call(
    "/api/commands",
    "POST",
    { ...body, payload: { ...body.payload, reference: "OTRA" } },
    f.users.finanzas,
    key,
  );
  assert.equal(different.status, 409);
});

test("Aprobaciones concurrentes respetan saldo y casos disputados requieren Supervisión", async (t) => {
  const f = await fixture(t);
  const order = (await f.snapshot()).orders.find(
    (item) => item.financials.foodSubtotal > 1000,
  )!;
  const amount = Math.floor(order.financials.foodSubtotal * 0.6);
  for (let index = 0; index < 2; index++)
    assert.equal(
      (
        await f.command(f.users.atencion, "refund_request", {
          orderId: order.id,
          scope: "parcial",
          amount,
          disputed: false,
          responsibility: "comercio",
        })
      ).status,
      200,
    );
  const pending = (await f.snapshot()).refunds.filter(
    (item) => item.orderId === order.id,
  );
  assert.equal(
    (await f.command(f.users.atencion, "refund_approve", { id: pending[0].id }))
      .status,
    200,
  );
  assert.equal(
    (await f.command(f.users.atencion, "refund_approve", { id: pending[1].id }))
      .status,
    409,
  );
  await f.command(f.users.atencion, "refund_request", {
    orderId: order.id,
    scope: "parcial",
    amount: 100,
    disputed: true,
    responsibility: "por_investigar",
  });
  const disputed = (await f.snapshot()).refunds[0];
  assert.equal(
    (await f.command(f.users.atencion, "refund_approve", { id: disputed.id }))
      .status,
    403,
  );
  assert.equal(
    (
      await f.command(f.users.supervision, "refund_approve", {
        id: disputed.id,
      })
    ).status,
    200,
  );
  assert.equal(
    (await f.snapshot()).refunds[0].status,
    "aprobado_pendiente_pasarela",
  );
});

test("PIN requiere llegada y autorización de Supervisión. Resolver incidente conserva entrega final", async (t) => {
  const f = await fixture(t),
    ops = f.users.operaciones;
  const order = (await f.snapshot()).orders.find(
    (item) => item.stage === "retirado",
  )!;
  assert.ok(order);
  assert.equal(
    (await f.command(ops, "pin_request", { orderId: order.id })).status,
    409,
  );
  assert.equal(
    (
      await f.command(ops, "order_stage", {
        orderId: order.id,
        next: "en_destino",
      })
    ).status,
    200,
  );
  assert.equal(
    (
      await f.command(ops, "order_stage", {
        orderId: order.id,
        next: "entregado",
        pin: "9999",
      })
    ).status,
    400,
  );
  await f.command(ops, "pin_request", { orderId: order.id });
  const pin = (await f.snapshot()).pins[0];
  await f.command(f.users.supervision, "pin_decide", {
    id: pin.id,
    approved: true,
  });
  assert.equal(
    (
      await f.command(ops, "order_stage", {
        orderId: order.id,
        next: "entregado",
      })
    ).status,
    200,
  );
  assert.equal(
    (
      await f.command(ops, "order_cancel", {
        orderId: order.id,
        cause: "servicio",
      })
    ).status,
    409,
  );
  await f.command(f.users.atencion, "incident_create", {
    orderId: order.id,
    title: "Reclamo QA tras entrega",
    category: "entrega",
  });
  const incident = (await f.snapshot()).incidents[0];
  await f.command(f.users.atencion, "incident_resolve", { id: incident.id });
  assert.equal(
    (await f.snapshot()).orders.find((item) => item.id === order.id)!.stage,
    "entregado",
  );
  await f.command(f.users.atencion, "incident_appeal", { id: incident.id });
  assert.equal(
    (
      await f.command(f.users.supervision, "incident_review", {
        id: incident.id,
      })
    ).status,
    200,
  );
});

test("Ausencia exige cinco minutos, dos contactos y verificación. Límite de dirección se aplica", async (t) => {
  const f = await fixture(t),
    ops = f.users.operaciones;
  const order = (await f.snapshot()).orders.find(
    (item) => item.stage === "retirado",
  )!;
  assert.equal(
    (
      await f.command(ops, "order_address", {
        orderId: order.id,
        address: "Destino QA 123",
        extraMeters: 501,
        etaMinutes: 10,
        customerAccepted: true,
        safe: true,
      })
    ).status,
    400,
  );
  await f.command(ops, "order_stage", {
    orderId: order.id,
    next: "en_destino",
  });
  const body = {
    orderId: order.id,
    cause: "ausencia",
    addressVerified: true,
    communicationsOk: true,
  };
  assert.equal((await f.command(ops, "order_cancel", body)).status, 400);
  await f.command(ops, "order_contact", {
    orderId: order.id,
    recipient: "cliente",
    channel: "llamada",
  });
  await f.command(ops, "order_contact", {
    orderId: order.id,
    recipient: "cliente",
    channel: "mensaje",
  });
  f.setClock(f.now() + 5 * 60_000 + 1);
  assert.equal((await f.command(ops, "order_cancel", body)).status, 200);
  const state = await f.snapshot();
  assert.equal(
    state.orders.find((item) => item.id === order.id)!.stage,
    "cancelado",
  );
  assert.equal(
    state.refunds.filter((item) => item.orderId === order.id).length,
    0,
  );
});

test("Plazos automáticos cancelan sin reabrir terminales y guardan devolución pendiente", async (t) => {
  const f = await fixture(t);
  const before = await f.snapshot();
  const order = before.orders.find((item) => item.stage === "retirado")!;
  f.setClock(order.etaAt + 30 * 60_000 + 1);
  const after = await f.snapshot();
  assert.equal(
    after.orders.find((item) => item.id === order.id)!.stage,
    "cancelado",
  );
  const refund = after.refunds.find((item) => item.orderId === order.id)!;
  assert.equal(refund.amount, order.financials.totalClp);
  assert.equal(refund.status, "aprobado_pendiente_pasarela");
  const unchanged = before.orders.filter((item) =>
    ["entregado", "cancelado"].includes(item.stage),
  );
  for (const terminal of unchanged)
    assert.equal(
      after.orders.find((item) => item.id === terminal.id)!.stage,
      terminal.stage,
    );
});

test("Notificación inicia disputa. Cierre mensual y cuenta por cobrar son trazables", async (t) => {
  const f = await fixture(t);
  const order = (await f.snapshot()).orders[0];
  await f.command(f.users.atencion, "refund_request", {
    orderId: order.id,
    scope: "parcial",
    amount: 1000,
    disputed: false,
    responsibility: "comercio",
  });
  const refund = (await f.snapshot()).refunds[0];
  await f.command(f.users.atencion, "refund_approve", { id: refund.id });
  await f.command(f.users.finanzas, "adjustment_create", {
    refundId: refund.id,
  });
  const adjustment = (await f.snapshot()).adjustments[0];
  assert.equal(
    (
      await f.command(f.users.supervision, "adjustment_dispute", {
        id: adjustment.id,
      })
    ).status,
    409,
  );
  await f.command(f.users.finanzas, "adjustment_notify", {
    id: adjustment.id,
    reference: "NOTIFICACION-QA-01",
  });
  f.setClock(f.now() + 7 * 86_400_000 + 1);
  await f.renewSessions();
  assert.equal((await f.snapshot()).adjustments[0].status, "firme");
  assert.equal(
    (
      await f.command(f.users.finanzas, "settlement_close", {
        period: "2026-11",
        merchant: order.merchant.rut,
        availableBalance: 0,
        reference: "SALDO-QA-01",
      })
    ).status,
    400,
  );
  f.setClock(Date.UTC(2026, 10, 30, 18));
  await f.renewSessions();
  assert.equal(
    (
      await f.command(f.users.finanzas, "settlement_close", {
        period: "2026-11",
        merchant: order.merchant.rut,
        availableBalance: 0,
        reference: "SALDO-QA-01",
      })
    ).status,
    200,
  );
  const settlement = (await f.snapshot()).settlements[0];
  assert.equal(settlement.receivable, 1000);
  assert.equal(
    (await f.command(f.admin, "receivable_agree", { id: settlement.id }))
      .status,
    200,
  );
  assert.equal((await f.snapshot()).adjustments[0].status, "conciliado");
});

test("Datos y cuentas sobreviven al cierre y reapertura de SQLite", async (t) => {
  const f = await fixture(t, true);
  const order = (await f.snapshot()).orders[0];
  await f.command(f.users.atencion, "incident_create", {
    orderId: order.id,
    title: "Persistencia QA",
    category: "cobro",
  });
  const snapshot = await f.snapshot();
  await f.close();
  const second = createApp({ databasePath: f.databasePath, now: f.now });
  try {
    const stored = second.store.read();
    assert.equal(stored.revision, snapshot.revision);
    assert.ok(
      stored.data.incidents.some((item) => item.title === "Persistencia QA"),
    );
    assert.equal(second.store.userRows().length, 6);
  } finally {
    second.store.db.close();
  }
});

test("El objetivo de primera atención genera alerta y la toma del caso registra atención", async (t) => {
  const f = await fixture(t);
  const order = (await f.snapshot()).orders.find(
    (item) => item.stage === "retirado",
  )!;
  const created = await f.command(f.users.atencion, "incident_create", {
    orderId: order.id,
    title: "Atención inicial QA",
    category: "entrega",
  });
  assert.equal(created.status, 200);
  const incident = (await f.snapshot()).incidents[0];
  f.setClock(f.now() + 2 * 60_000 + 1);
  const escalated = (await f.snapshot()).incidents.find(
    (item) => item.id === incident.id,
  )!;
  assert.equal(escalated.slaEscalated, true);
  assert.equal(
    (await f.command(f.users.operaciones, "incident_take", { id: incident.id }))
      .status,
    200,
  );
  const attended = (await f.snapshot()).incidents.find(
    (item) => item.id === incident.id,
  )!;
  assert.equal(attended.ownerId, f.users.operaciones.id);
  assert.ok(attended.firstResponseAt);
});

test("Administración crea un escenario local nuevo con plazos vigentes", async (t) => {
  const f = await fixture(t);
  const template = (await f.snapshot()).orders[0];
  const created = await f.command(f.admin, "sample_order_create", {
    templateId: template.id,
    etaMinutes: 25,
  });
  assert.equal(created.status, 200);
  const sample = (await f.snapshot()).orders[0];
  assert.notEqual(sample.id, template.id);
  assert.equal(sample.stage, "en_preparacion");
  assert.equal(sample.courier, undefined);
  assert.equal(sample.etaAt, f.now() + 25 * 60_000);
  assert.equal(sample.searchStartedAt, f.now());
  assert.equal(sample.financials.tip, 0);
  assert.equal(
    (
      await f.command(f.users.atencion, "sample_order_create", {
        templateId: template.id,
        etaMinutes: 25,
      })
    ).status,
    403,
  );
});

test("Instalación requiere secreto fuera de banda y la base normal comienza sin ejemplos", async (t) => {
  const instance=createApp({databasePath:":memory:",setupToken:"test-bootstrap-secret"});
  assert.equal(instance.store.read().data.orders.length,0);
  const server=instance.app.listen(0,"127.0.0.1");
  await once(server,"listening");
  t.after(async()=>{await new Promise<void>(resolve=>server.close(()=>resolve()));instance.store.db.close();});
  const address=server.address();assert.ok(address && typeof address==="object");
  const base="http://127.0.0.1:"+address.port;
  const payload={name:"Test Administrator",email:"setup@test.example",password};
  const rejected=await fetch(base+"/api/setup",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(payload)});
  assert.equal(rejected.status,403);
  const publicSession=await (await fetch(base+"/api/session")).json();
  assert.equal(JSON.stringify(publicSession).includes("test-bootstrap-secret"),false);
  assert.equal(instance.store.userRows().length,0);
});

test("Host, origen, tamaño y forma de solicitudes se validan antes de operar", async(t)=>{
  const f=await fixture(t);
  for(const headers of [{Host:"evil.example",Origin:"http://evil.example"},{Origin:"https://127.0.0.1:"+ (f.server.address() as {port:number}).port},{"Sec-Fetch-Site":"cross-site"}] as Record<string,string>[]) {
    const response=await fetch(f.base+"/api/session",{headers});assert.equal(response.status,403);
  }
  assert.equal((await f.call("/api/login","POST",[])).status,400);
  const large=await f.call("/api/login","POST",{email:"x@test.example",password:"x".repeat(9000)});
  assert.equal(large.status,413);
  const response=await fetch(f.base+"/api/session");
  assert.match(response.headers.get("content-security-policy") ?? "",/frame-ancestors 'none'/);
});

test("La respuesta de cada perfil excluye datos bancarios y notas que no necesita",async(t)=>{
  const f=await fixture(t);
  const state=f.store.read();
  state.data.participants[0].settlementAccount="CANARY-BANK-SECRET";
  state.data.orders[0].diagnosis.problemSummary="CANARY-CUSTOMER-SECRET";
  f.store.save(state.data,state.revision+1);
  for(const role of ["atencion","operaciones","supervision","analisis"] as Role[]) {
    assert.equal(JSON.stringify(await f.snapshot(f.users[role])).includes("CANARY-BANK-SECRET"),false);
  }
  const finance=await f.snapshot(f.users.finanzas);
  assert.equal(JSON.stringify(finance).includes("CANARY-CUSTOMER-SECRET"),false);
  assert.ok(finance.participants.length>0);
});

test("La limitación por IP resiste intentos que cambian de correo",async(t)=>{
  const f=await fixture(t);let limited=false;
  for(let i=0;i<45;i++) {
    const result=await f.call("/api/login","POST",{email:"unknown-"+i+"@qa.test",password:"x".repeat(201)});
    if(result.status===429) {limited=true;break;}
    assert.equal(result.status,401);
  }
  assert.equal(limited,true);
});

test("Una respuesta idempotente no se recupera después de perder el permiso",async(t)=>{
  const f=await fixture(t);
  const actor=f.users.operaciones,state=await f.snapshot(actor),key=randomUUID();
  const body={action:"sample_order_create",revision:state.revision,payload:{templateId:state.orders[0].id,etaMinutes:25,reason:"Escenario autorizado para QA"}};
  assert.equal((await f.call("/api/commands","POST",body,actor,key)).status,200);
  assert.equal((await f.command(f.admin,"user_update",{id:actor.id,role:"atencion",active:true})).status,200);
  const login=await f.call("/api/login","POST",{email:"operaciones@qa.test",password});
  assert.equal(login.status,200);
  const downgraded={id:actor.id,cookie:login.cookie!,csrf:login.data.csrf};
  assert.equal((await f.call("/api/commands","POST",body,downgraded,key)).status,403);
});

test("Las contraseñas conservan espacios y siguen verificando hashes anteriores",async()=>{
  const {hashPassword,checkPassword}=await import("./validation.ts");
  const {scryptSync}=await import("node:crypto");
  const exact="  Contraseña exacta 2026!  ";
  const hash=hashPassword(exact);
  assert.equal(await checkPassword(exact,hash),true);
  assert.equal(await checkPassword(exact.trim(),hash),false);
  const salt="01".repeat(16),legacy=salt+":"+scryptSync(password,salt,64).toString("hex");
  assert.equal(await checkPassword(password,legacy),true);
});
