import { matchesSecret } from "./security.ts";
import { randomUUID } from "node:crypto";
import {
  can,
  ROLE_LABELS,
  type Action,
  type Data,
  type User,
  type V1Order,
  type Refund,
  type Stage,
} from "../src/v1/model.ts";
import type { Store } from "./database.ts";
import {
  amount,
  hashPassword,
  localDate,
  localTime,
  requireThat,
  text,
} from "./validation.ts";

const id = (prefix: string) => prefix + "-" + randomUUID();
export const terminal = (order: V1Order) =>
  order.stage === "entregado" || order.stage === "cancelado";

function remaining(data: Data, order: V1Order) {
  const approved = data.refunds.filter(
    (refund) =>
      refund.orderId === order.id &&
      refund.status === "aprobado_pendiente_pasarela",
  );
  return {
    food:
      order.financials.foodSubtotal -
      approved.reduce((sum, item) => sum + item.food, 0),
    delivery:
      order.financials.deliveryFee -
      approved.reduce((sum, item) => sum + item.delivery, 0),
    service:
      order.financials.serviceFee -
      approved.reduce((sum, item) => sum + item.service, 0),
  };
}
export function reserveRefund(
  data: Data,
  refund: Refund,
  order: V1Order,
  approvedBy: string,
) {
  const balance = remaining(data, order);
  requireThat(
    refund.food <= balance.food &&
      refund.delivery <= balance.delivery &&
      refund.service <= balance.service,
    "Otro reembolso ya reservó parte del saldo. Actualiza el caso.",
    409,
  );
  refund.status = "aprobado_pendiente_pasarela";
  refund.approvedBy = approvedBy;
}
function append(order: V1Order, title: string, reason: string, at: number) {
  order.timeline.push({
    time: localTime(at),
    title,
    note: reason,
    status: order.criticality,
  });
}
export function cancelOrder(
  data: Data,
  order: V1Order,
  refundParts: { food: number; delivery: number; service: number },
  reason: string,
  actor: string,
  at: number,
) {
  requireThat(!terminal(order), "El pedido ya tiene un estado final.", 409);
  const balance = remaining(data, order);
  const parts = {
    food: Math.min(balance.food, refundParts.food),
    delivery: Math.min(balance.delivery, refundParts.delivery),
    service: Math.min(balance.service, refundParts.service),
  };
  const total = parts.food + parts.delivery + parts.service;
  if (total > 0) {
    data.refunds.unshift({
      id: id("REF"),
      orderId: order.id,
      amount: total,
      ...parts,
      reason,
      disputed: false,
      responsibility: "por_investigar",
      status: "aprobado_pendiente_pasarela",
      createdBy: actor,
      approvedBy: actor,
      createdAt: at,
    });
  }
  order.stage = "cancelado";
  order.status = "cancelado";
  order.criticality = "nominal";
  order.criticalityReason = "Cancelado · devolución registrada según causa";
  append(order, "Pedido cancelado", reason, at);
}
export function applyPolicyTimers(data: Data, now: number) {
  const events: { entity: string; reason: string }[] = [];
  for (const order of data.orders) {
    if (terminal(order)) continue;
    const searchLimit = order.extensionAccepted ? 15 : 10;
    const exhausted =
      order.searchStartedAt !== null &&
      !order.courier &&
      now - order.searchStartedAt >= searchLimit * 60_000;
    const late = now - order.etaAt >= 30 * 60_000;
    if (!exhausted && !late) continue;
    const reason = exhausted
      ? "Búsqueda agotada sin repartidor."
      : "30 minutos de atraso sobre la hora original.";
    cancelOrder(
      data,
      order,
      {
        food: order.financials.foodSubtotal,
        delivery: order.financials.deliveryFee,
        service: order.financials.serviceFee,
      },
      reason,
      "Sistema",
      now,
    );
    events.push({ entity: order.id, reason });
  }
  for (const incident of data.incidents) {
    if (
      incident.firstResponseAt ||
      incident.slaEscalated ||
      ["resuelto", "cerrado"].includes(incident.status)
    )
      continue;
    const order = data.orders.find((item) => item.id === incident.orderId);
    const limit = incident.immediateRisk
      ? 0
      : order && !terminal(order)
        ? 2 * 60_000
        : 24 * 3_600_000;
    if (
      incident.receivedAt !== undefined &&
      now - incident.receivedAt >= limit
    ) {
      incident.slaEscalated = true;
      events.push({
        entity: incident.id,
        reason:
          "Objetivo de primera atención superado. Alertar a Supervisión y Administración y conservar responsable hasta el traspaso.",
      });
    }
  }
  for (const adjustment of data.adjustments) {
    if (
      adjustment.status === "notificado" &&
      adjustment.notifiedAt &&
      now - adjustment.notifiedAt >= 7 * 86_400_000
    ) {
      adjustment.status = "firme";
      adjustment.firmAt = adjustment.notifiedAt + 7 * 86_400_000;
      events.push({
        entity: adjustment.id,
        reason:
          "7 días corridos transcurridos desde notificación válida, sin disputa.",
      });
    }
  }
  return events;
}
export function execute(
  store: Store,
  data: Data,
  actor: User,
  action: Action,
  body: Record<string, unknown>,
  now: number,
  context: {demoMode?:boolean;demoPin?:string} = {},
) {
  requireThat(
    can(actor.role, action),
    "Tu perfil no tiene permiso para esta acción.",
    403,
  );
  let reason = text(body.reason, "Motivo o antecedentes");
  const find = <T extends { id: string }>(items: T[], value: unknown): T => {
    const found = items.find((item) => item.id === value);
    requireThat(found, "El registro no existe.", 404);
    return found;
  };
  const orderFor = (value: unknown) => find(data.orders, value);
  let entity =
    typeof body.id === "string"
      ? body.id
      : typeof body.orderId === "string"
        ? body.orderId
        : action;

  switch (action) {
    case "sample_order_create": {
      requireThat(context.demoMode,"Los escenarios de prueba requieren modo demostración.",403);
      const template = orderFor(body.templateId);
      requireThat(template.sample, "Selecciona un pedido de ejemplo.");
      const minutes = amount(
        body.etaMinutes,
        "Minutos hasta la hora de entrega original",
      );
      requireThat(
        minutes >= 10 && minutes <= 120,
        "El escenario requiere una ETA entre 10 y 120 minutos.",
      );
      const order = structuredClone(template);
      order.id = "#FD-" + randomUUID().toUpperCase();
      order.stage = "en_preparacion";
      order.status = "asignando";
      order.courier = undefined;
      order.incidentId = undefined;
      order.etaAt = now + minutes * 60_000;
      order.etaOriginal = localTime(order.etaAt);
      order.etaEstimated = order.etaOriginal;
      order.createdAt = localTime(now);
      order.searchStartedAt = now;
      order.extensionAccepted = false;
      order.arrivalAt = null;
      order.contacts = [];
      order.delayMinutes = 0;
      order.criticality = "nominal";
      order.criticalityReason = "Pedido local de prueba recién creado";
      order.timeline = [
        {
          time: localTime(now),
          title: "Escenario local creado",
          note: reason,
          status: "nominal",
        },
      ];
      data.orders.unshift(order);
      entity = order.id;
      break;
    }
    case "incident_create": {
      const order = orderFor(body.orderId);
      requireThat(
        !data.incidents.some(
          (item) =>
            item.orderId === order.id &&
            ["abierto", "en_atencion"].includes(item.status) &&
            item.title === body.title,
        ),
        "Ya existe un incidente activo con ese título para el pedido.",
        409,
      );
      const category = text(body.category, "Categoría");
      requireThat(
        [
          "demora",
          "entrega",
          "pedido_incorrecto",
          "cobro",
          "acceso_cuenta",
        ].includes(category),
        "Categoría inválida.",
      );
      const incidentId = id("INC");
      data.incidents.unshift({
        id: incidentId,
        orderId: order.id,
        criticality: order.criticality,
        category: category as Data["incidents"][number]["category"],
        status: "abierto",
        priority: "media",
        createdAt: new Date(now).toISOString(),
        updatedAt: new Date(now).toISOString(),
        receivedAt: now,
        immediateRisk: body.immediateRisk === true,
        originChannel: "llamada_cliente",
        responsibleAgent: actor.name,
        ownerId: actor.id,
        title: text(body.title, "Título", 3, 180),
        description: reason,
        supportNotes: "",
        communications: [],
        hashSha256: "",
      });
      order.incidentId = incidentId;
      entity = incidentId;
      break;
    }
    case "incident_take":
    case "incident_note":
    case "incident_notify":
    case "incident_resolve":
    case "incident_appeal":
    case "incident_review": {
      const incident = find(data.incidents, body.id);
      if (
        [
          "incident_take",
          "incident_note",
          "incident_resolve",
          "incident_review",
        ].includes(action) &&
        !incident.firstResponseAt
      )
        incident.firstResponseAt = now;
      if (action === "incident_take") {
        requireThat(
          !["resuelto", "cerrado"].includes(incident.status),
          "El caso necesita reapertura.",
          409,
        );
        incident.ownerId = actor.id;
        incident.responsibleAgent = actor.name;
        incident.status = "en_atencion";
      }
      if (action === "incident_note") {
        incident.communications.push({
          id: randomUUID(),
          timestamp: new Date(now).toISOString(),
          recipientType: "cliente",
          recipientName: "Registro interno",
          channel: "correo",
          summary: reason,
          agent: actor.name,
        });
        if (body.followUp) {
          const followUp = text(body.followUp, "Fecha de seguimiento");
          requireThat(
            Number.isFinite(Date.parse(followUp)) && Date.parse(followUp) > now,
            "El seguimiento debe ser una fecha futura.",
          );
          incident.nextFollowUp = followUp;
        }
      }
      if (action === "incident_notify") {
        requireThat(
          ["resuelto", "cerrado"].includes(incident.status),
          "Registra primero una resolución.",
          409,
        );
        requireThat(
          !incident.notifiedAt,
          "La notificación ya fue registrada.",
          409,
        );
        text(body.reference, "Referencia de notificación válida", 4, 300);
        incident.notifiedAt = now;
      }
      if (action === "incident_resolve") {
        requireThat(
          ["abierto", "en_atencion"].includes(incident.status),
          "El caso ya fue resuelto.",
          409,
        );
        requireThat(
          !incident.appealed,
          "Supervisión debe revisar la apelación antes de resolver.",
          409,
        );
        incident.status = "resuelto";
        incident.resolvedBy = actor.id;
        incident.notifiedAt = undefined;
        incident.resolution = {
          resolvedAt: new Date(now).toISOString(),
          code: "resolucion_documentada",
          solutionSummary: reason,
          informedChannel: "Pendiente de registrar notificación externa",
          agent: actor.name,
        };
        // Resolver el caso conserva el estado operativo y las obligaciones financieras.
      }
      if (action === "incident_appeal") {
        requireThat(
          ["resuelto", "cerrado"].includes(incident.status),
          "Solo puede apelarse una resolución.",
          409,
        );
        requireThat(
          !incident.appealed,
          "Ya hay una apelación registrada.",
          409,
        );
        if (incident.notifiedAt && now - incident.notifiedAt > 7 * 86_400_000)
          requireThat(
            body.lateJustification === true,
            "Registra una excepción tardía justificada.",
          );
        incident.appealed = true;
        incident.originalResolver = incident.resolvedBy;
        incident.status = "en_atencion";
        incident.reopenHistory ??= [];
        incident.reopenHistory.push({
          reopenedAt: new Date(now).toISOString(),
          reason,
          agent: actor.name,
        });
      }
      if (action === "incident_review") {
        requireThat(
          incident.appealed,
          "El caso no tiene una apelación pendiente.",
          409,
        );
        requireThat(
          incident.originalResolver !== actor.id,
          "Debe revisar una persona distinta de quien resolvió.",
          403,
        );
        incident.appealed = false;
        incident.resolvedBy = actor.id;
        incident.status = "resuelto";
        incident.notifiedAt = undefined;
        incident.resolution = {
          resolvedAt: new Date(now).toISOString(),
          code: "apelacion_revisada",
          solutionSummary: reason,
          informedChannel: "Pendiente de registrar notificación externa",
          agent: actor.name,
        };
      }
      incident.updatedAt = new Date(now).toISOString();
      break;
    }
    case "order_contact": {
      const order = orderFor(body.orderId);
      const recipient = text(body.recipient, "Destinatario");
      requireThat(
        ["cliente", "comercio", "repartidor"].includes(recipient),
        "Destinatario inválido.",
      );
      const channel = text(body.channel, "Canal");
      requireThat(
        ["llamada", "mensaje", "correo"].includes(channel),
        "Canal inválido.",
      );
      order.contacts.push({ at: now, recipient, channel, note: reason });
      append(order, "Contacto registrado · " + recipient, reason, now);
      break;
    }
    case "order_address": {
      const order = orderFor(body.orderId);
      requireThat(!terminal(order), "El pedido ya terminó.", 409);
      const distance = amount(body.extraMeters, "Metros adicionales");
      requireThat(
        distance <= 500,
        "La corrección permite hasta 500 metros adicionales.",
      );
      requireThat(
        body.customerAccepted === true && body.safe === true,
        "Confirma consentimiento, cobertura y viabilidad segura.",
      );
      order.customer.address = text(body.address, "Dirección", 5, 300);
      const eta = amount(body.etaMinutes, "Minutos estimados restantes");
      requireThat(
        eta > 0 && eta <= 240,
        "La ETA requiere entre 1 y 240 minutos restantes.",
      );
      order.etaEstimated = localTime(now + eta * 60_000);
      append(
        order,
        "Dirección corregida sin recargo · " + distance + " m",
        reason,
        now,
      );
      break;
    }
    case "order_assign": {
      const order = orderFor(body.orderId);
      requireThat(
        ["en_preparacion", "listo"].includes(order.stage),
        "Una reasignación tras retiro requiere un procedimiento de custodia separado.",
        409,
      );
      const courier = find(data.participants, body.courierId);
      requireThat(
        courier.type === "repartidor" && courier.status === "activo",
        "El repartidor debe estar activo.",
      );
      requireThat(
        courier.documents.every(
          (doc) =>
            doc.status === "validado" &&
            (!doc.expiresOn || doc.expiresOn >= localDate(now)),
        ),
        "El repartidor necesita documentos vigentes.",
      );
      order.courier = {
        id: courier.id,
        name: courier.name,
        vehicle: "Registrado",
        plate: "Consultar ficha",
        phone: courier.phoneMasked,
        rating: courier.rating,
        status: "en_movimiento",
      };
      order.status = "en_cocina";
      order.searchStartedAt = null;
      append(order, "Repartidor asignado · " + courier.name, reason, now);
      break;
    }
    case "order_stage": {
      const order = orderFor(body.orderId);
      requireThat(!terminal(order), "El pedido ya terminó.", 409);
      const next: Partial<Record<Stage, Stage>> = {
        en_preparacion: "listo",
        listo: "retirado",
        retirado: "en_destino",
        en_destino: "entregado",
      };
      requireThat(
        body.next === next[order.stage],
        "Transición de pedido inválida.",
        409,
      );
      if (body.next === "retirado")
        requireThat(
          order.courier,
          "Debe existir un repartidor asignado antes de retirar.",
        );
      if (body.next === "entregado") {
        const exception = data.pins.find(
          (item) => item.orderId === order.id && item.status === "autorizado",
        );
        requireThat(
          exception || (context.demoMode && order.sample && matchesSecret(body.pin,context.demoPin ?? "")),
          "PIN inválido o excepción de Supervisión pendiente.",
        );
        order.status = "entregado";
      } else if (body.next === "retirado" || body.next === "en_destino")
        order.status = "en_ruta";
      order.stage = body.next as Stage;
      if (order.stage === "en_destino") order.arrivalAt = now;
      append(order, "Etapa confirmada · " + order.stage, reason, now);
      break;
    }
    case "search_extend": {
      const order = orderFor(body.orderId);
      requireThat(
        !terminal(order) && !order.courier && order.searchStartedAt !== null,
        "El pedido no está buscando repartidor.",
        409,
      );
      requireThat(
        !order.extensionAccepted && now - order.searchStartedAt < 10 * 60_000,
        "La extensión única ya se consumió o expiró el plazo inicial.",
        409,
      );
      requireThat(
        body.customerAccepted === true && body.safe === true,
        "La extensión exige aceptación del cliente y comida apta.",
      );
      order.extensionAccepted = true;
      append(
        order,
        "Extensión consentida · máximo absoluto 15 min",
        reason,
        now,
      );
      break;
    }
    case "order_cancel": {
      const order = orderFor(body.orderId);
      requireThat(!terminal(order), "El pedido ya terminó.", 409);
      const cause = text(body.cause, "Causa");
      requireThat(
        ["servicio", "voluntaria", "ausencia"].includes(cause),
        "Causa inválida.",
      );
      let retainedFood = 0,
        retainedDelivery = 0,
        retainedService = 0;
      if (cause === "voluntaria") {
        if (order.stage === "en_preparacion") {
          requireThat(
            typeof body.preparationStarted === "boolean",
            "Confirma si la preparación ya comenzó.",
          );
          retainedFood = body.preparationStarted
            ? amount(body.preparedFood, "Comida preparada comprobada")
            : 0;
          requireThat(
            retainedFood <= order.financials.foodSubtotal,
            "La comida preparada supera el subtotal.",
          );
        } else if (order.stage === "listo")
          retainedFood = order.financials.foodSubtotal;
        else {
          retainedFood = order.financials.foodSubtotal;
          retainedDelivery = order.financials.deliveryFee;
        }
        requireThat(
          body.customerAccepted === true,
          "Registra la aceptación del cliente al importe informado.",
        );
      }
      if (cause === "ausencia") {
        requireThat(
          order.stage === "en_destino" &&
            order.arrivalAt &&
            now - order.arrivalAt >= 5 * 60_000,
          "Deben cumplirse 5 minutos desde la llegada válida.",
        );
        requireThat(
          order.contacts.filter(
            (item) =>
              item.recipient === "cliente" && item.at >= order.arrivalAt!,
          ).length >= 2,
          "Faltan dos intentos registrados desde la llegada.",
        );
        requireThat(
          body.addressVerified === true && body.communicationsOk === true,
          "Verifica destino correcto y ausencia de fallas de comunicación.",
        );
        retainedFood = order.financials.foodSubtotal;
        retainedDelivery = order.financials.deliveryFee;
        retainedService = order.financials.serviceFee;
      }
      cancelOrder(
        data,
        order,
        {
          food: order.financials.foodSubtotal - retainedFood,
          delivery: order.financials.deliveryFee - retainedDelivery,
          service: order.financials.serviceFee - retainedService,
        },
        reason,
        actor.name,
        now,
      );
      break;
    }
    case "pin_request": {
      const order = orderFor(body.orderId);
      requireThat(
        order.stage === "en_destino",
        "La excepción requiere llegada al destino.",
        409,
      );
      requireThat(
        !data.pins.some(
          (item) => item.orderId === order.id && item.status !== "rechazado",
        ),
        "Ya hay una solicitud pendiente o autorizada.",
        409,
      );
      data.pins.unshift({
        id: id("PIN"),
        orderId: order.id,
        reason,
        createdBy: actor.id,
        status: "pendiente",
      });
      break;
    }
    case "pin_decide": {
      const request = find(data.pins, body.id);
      requireThat(
        request.status === "pendiente" && !terminal(orderFor(request.orderId)),
        "La solicitud ya no está pendiente en un pedido activo.",
        409,
      );
      requireThat(
        typeof body.approved === "boolean",
        "Indica aprobación o rechazo.",
      );
      request.status = body.approved ? "autorizado" : "rechazado";
      request.decidedBy = actor.id;
      append(
        orderFor(request.orderId),
        "Excepción PIN · " + request.status,
        reason,
        now,
      );
      break;
    }
    case "refund_request": {
      const order = orderFor(body.orderId);
      requireThat(
        ["parcial", "total"].includes(String(body.scope)),
        "Alcance de devolución inválido.",
      );
      const balance = remaining(data, order);
      const parts =
        body.scope === "total"
          ? balance
          : { food: amount(body.amount), delivery: 0, service: 0 };
      requireThat(
        parts.food <= balance.food,
        "El importe afectado supera el saldo de comida.",
      );
      const total = parts.food + parts.delivery + parts.service;
      requireThat(total > 0, "No queda saldo reembolsable.", 409);
      requireThat(
        typeof body.disputed === "boolean",
        "Indica si el caso está disputado.",
      );
      requireThat(
        ["comercio", "repartidor", "plataforma", "por_investigar"].includes(
          String(body.responsibility),
        ),
        "Responsabilidad inválida.",
      );
      data.refunds.unshift({
        id: id("REF"),
        orderId: order.id,
        amount: total,
        ...parts,
        reason,
        disputed: body.disputed,
        responsibility: String(body.responsibility),
        status: "en_revision",
        createdBy: actor.id,
        createdAt: now,
      });
      break;
    }
    case "refund_approve": {
      const refund = find(data.refunds, body.id);
      requireThat(
        refund.status === "en_revision",
        "El reembolso ya fue aprobado.",
        409,
      );
      requireThat(
        !refund.disputed || actor.role === "supervision",
        "Supervisión revisa los casos disputados.",
        403,
      );
      reserveRefund(data, refund, orderFor(refund.orderId), actor.id);
      break;
    }
    case "payout_request": {
      const order = orderFor(body.orderId);
      requireThat(order.courier, "El pedido no tiene repartidor.");
      const value = amount(body.amount);
      requireThat(value > 0, "El importe debe ser mayor a cero.");
      data.payouts.unshift({
        id: id("PAG"),
        orderId: order.id,
        courier: order.courier.name,
        amount: value,
        reason,
        createdBy: actor.id,
        status: "pendiente_supervision",
      });
      break;
    }
    case "payout_decide": {
      const payout = find(data.payouts, body.id);
      requireThat(
        payout.status === "pendiente_supervision",
        "El pago ya fue decidido.",
        409,
      );
      requireThat(
        typeof body.approved === "boolean",
        "Indica aprobación o rechazo.",
      );
      payout.status = body.approved ? "aprobado" : "rechazado";
      payout.decidedBy = actor.id;
      break;
    }
    case "payout_paid": {
      const payout = find(data.payouts, body.id);
      requireThat(
        payout.status === "aprobado",
        "Solo Finanzas registra pagos aprobados y pendientes.",
        409,
      );
      const reference = text(
        body.reference,
        "Comprobante o referencia",
        4,
        300,
      );
      requireThat(
        !data.payouts.some((item) => item.reference === reference),
        "La referencia ya se usó en otro pago.",
        409,
      );
      payout.status = "pago_registrado";
      payout.reference = reference;
      payout.paidAt = now;
      break;
    }
    case "adjustment_create": {
      const refund = find(data.refunds, body.refundId);
      requireThat(
        refund.status === "aprobado_pendiente_pasarela" &&
          refund.responsibility === "comercio",
        "Requiere devolución aprobada atribuida al comercio.",
      );
      requireThat(
        !data.adjustments.some((item) => item.refundId === refund.id),
        "Ya existe un ajuste para esta devolución.",
        409,
      );
      data.adjustments.unshift({
        id: id("AJU"),
        refundId: refund.id,
        merchant: orderFor(refund.orderId).merchant.rut,
        amount: refund.amount,
        reason,
        status: "notificacion_pendiente",
      });
      break;
    }
    case "adjustment_notify": {
      const adjustment = find(data.adjustments, body.id);
      requireThat(
        adjustment.status === "notificacion_pendiente",
        "La notificación ya fue registrada.",
        409,
      );
      adjustment.noticeReference = text(
        body.reference,
        "Referencia de notificación válida",
        4,
        300,
      );
      adjustment.notifiedAt = now;
      adjustment.status = "notificado";
      break;
    }
    case "adjustment_dispute": {
      const adjustment = find(data.adjustments, body.id);
      requireThat(
        adjustment.status === "notificado" &&
          adjustment.notifiedAt &&
          now - adjustment.notifiedAt < 7 * 86_400_000,
        "La disputa ordinaria requiere notificación válida dentro de 7 días.",
        409,
      );
      adjustment.status = "disputado";
      adjustment.reason += "\nDisputa registrada: " + reason;
      break;
    }
    case "adjustment_decide": {
      const adjustment = find(data.adjustments, body.id);
      requireThat(
        adjustment.status === "disputado",
        "El ajuste no está disputado.",
        409,
      );
      const value = amount(body.amount);
      requireThat(
        value <= adjustment.amount,
        "La resolución no puede incrementar el cargo original.",
      );
      adjustment.amount = value;
      adjustment.status = value > 0 ? "firme" : "revertido";
      adjustment.firmAt = now;
      break;
    }
    case "settlement_close": {
      const period = text(body.period, "Período YYYY-MM", 7, 7);
      requireThat(/^\d{4}-(0[1-9]|1[0-2])$/.test(period), "Período inválido.");
      const today = localDate(now),
        current = today.slice(0, 7);
      const [year, month] = period.split("-").map(Number);
      const lastDay = new Date(Date.UTC(year, month, 0)).getUTCDate();
      requireThat(
        period < current ||
          (period === current && Number(today.slice(-2)) === lastDay),
        "El cierre se registra al terminar el mes o en un período anterior.",
      );
      const merchant = text(body.merchant, "RUT comercio", 3, 80);
      const entries = data.adjustments.filter(
        (item) =>
          item.merchant === merchant &&
          item.status === "firme" &&
          item.firmAt &&
          localDate(item.firmAt).slice(0, 7) <= period,
      );
      requireThat(
        entries.length,
        "No hay ajustes firmes liquidables para ese comercio y período.",
        409,
      );
      const total = entries.reduce((sum, item) => sum + item.amount, 0);
      const balance = amount(
        body.availableBalance,
        "Saldo disponible verificado",
      );
      data.settlements.unshift({
        id: id("CIE"),
        period,
        merchant,
        amount: total,
        availableBalance: balance,
        applied: Math.min(balance, total),
        receivable: Math.max(0, total - balance),
        reference: text(body.reference, "Referencia de saldo y cierre", 4, 300),
      });
      entries.forEach((item) => {
        item.status = "conciliado";
      });
      break;
    }
    case "receivable_agree": {
      const settlement = find(data.settlements, body.id);
      requireThat(
        settlement.receivable > 0,
        "El cierre no tiene cuenta por cobrar.",
      );
      settlement.agreement = reason;
      break;
    }
    case "participant_document": {
      const participant = find(data.participants, body.id);
      const index = amount(body.documentIndex, "Documento");
      requireThat(participant.documents[index], "Documento no encontrado.");
      requireThat(
        ["validado", "pendiente", "rechazado"].includes(String(body.status)),
        "Estado documental inválido.",
      );
      participant.documents[index].status = body.status as
        "validado" | "pendiente" | "rechazado";
      break;
    }
    case "participant_approve":
    case "participant_reactivate":
    case "participant_suspend": {
      const participant = find(data.participants, body.id);
      if (action === "participant_suspend") {
        participant.status = "suspendido";
        participant.suspensionReason = reason;
        for (const order of data.orders.filter(
          (item) =>
            !terminal(item) &&
            (item.merchant.rut === participant.rut ||
              item.courier?.id === participant.id),
        )) {
          const incidentId = id("INC");
          data.incidents.unshift({
            id: incidentId,
            orderId: order.id,
            criticality: "critical",
            category: "entrega",
            status: "abierto",
            priority: "alta",
            createdAt: new Date(now).toISOString(),
            updatedAt: new Date(now).toISOString(),
            originChannel: "llamada_repartidor",
            responsibleAgent: "Operaciones · pendiente de toma",
            title: "Continuidad por participante suspendido",
            description: reason,
            supportNotes:
              "Coordinar continuidad segura, reasignación o cancelación.",
            communications: [],
            hashSha256: "",
          });
          order.incidentId = incidentId;
        }
      } else {
        requireThat(
          participant.documents.length > 0 &&
            participant.documents.every(
              (doc) =>
                doc.status === "validado" &&
                (!doc.expiresOn || doc.expiresOn >= localDate(now)),
            ),
          "Todos los documentos deben estar validados y vigentes.",
        );
        participant.status = "activo";
        participant.suspensionReason = undefined;
      }
      break;
    }
    case "participant_create": {
      const rut = text(body.rut, "RUT", 3, 40);
      requireThat(
        !data.participants.some((item) => item.rut === rut),
        "Ya existe un participante con ese RUT.",
        409,
      );
      requireThat(
        ["comercio", "repartidor"].includes(String(body.type)),
        "Tipo de participante inválido.",
      );
      const documents = text(body.documents, "Lista de documentos requeridos")
        .split(",")
        .map((name) => name.trim())
        .filter(Boolean);
      requireThat(
        documents.length > 0 && documents.length <= 20,
        "Registra de 1 a 20 documentos.",
      );
      data.participants.unshift({
        id: id("PAR"),
        type: body.type as "comercio" | "repartidor",
        name: text(body.name, "Nombre", 2, 200),
        rut,
        zone: text(body.zone, "Zona", 2, 100),
        phoneMasked: text(body.phone, "Contacto", 5, 100),
        status: "en_revision",
        criticality: "warning",
        documents: documents.map((name) => ({
          name,
          status: "pendiente",
          issuedBy: "Por verificar",
        })),
        rating: 0,
        completedDeliveries: 0,
        slaRate: 0,
        settlementAccount: "Por verificar",
        pendingAmountClp: 0,
      });
      break;
    }
    case "campaign_create": {
      requireThat(
        ["flashdrop", "comercio"].includes(String(body.financier)),
        "Financiador inválido.",
      );
      requireThat(
        ["fijo", "porcentaje"].includes(String(body.type)),
        "Tipo de descuento inválido.",
      );
      const value = amount(body.value),
        minimum = amount(body.minimum),
        cap = amount(body.cap);
      requireThat(
        value > 0 && (body.type !== "porcentaje" || value <= 100),
        "El descuento debe ser positivo y el porcentaje hasta 100.",
      );
      const startsAt = text(body.startsAt, "Inicio de campaña"),
        endsAt = text(body.endsAt, "Fin de campaña");
      requireThat(
        Number.isFinite(Date.parse(startsAt)) &&
          Date.parse(endsAt) > Date.parse(startsAt),
        "Vigencia de campaña inválida.",
      );
      let merchant: string | undefined, approvalReference: string | undefined;
      if (body.financier === "comercio") {
        merchant = text(body.merchant, "RUT del comercio", 3, 40);
        requireThat(
          data.participants.some(
            (item) =>
              item.type === "comercio" &&
              item.rut === merchant &&
              item.status === "activo",
          ),
          "El comercio debe estar activo.",
        );
        approvalReference = text(
          body.approvalReference,
          "Aprobación del comercio",
          4,
          300,
        );
      }
      data.campaigns.unshift({
        id: id("CAM"),
        name: text(body.name, "Nombre", 3, 150),
        financier: body.financier as "flashdrop" | "comercio",
        merchant,
        type: body.type as "fijo" | "porcentaje",
        value,
        minimum,
        cap,
        startsAt,
        endsAt,
        approvalReference,
        active: true,
      });
      break;
    }
    case "campaign_update": {
      const campaign = find(data.campaigns, body.id);
      requireThat(
        typeof body.active === "boolean",
        "Estado de campaña inválido.",
      );
      campaign.active = body.active;
      break;
    }
    case "courtesy_request": {
      const order = orderFor(body.orderId);
      requireThat(
        ["adicional", "anticipada", "cupon_vencido"].includes(
          String(body.kind),
        ),
        "Tipo de cortesía inválido.",
      );
      data.courtesies.unshift({
        id: id("COR"),
        orderId: order.id,
        kind: body.kind as "adicional" | "anticipada" | "cupon_vencido",
        amount: amount(body.amount),
        reason,
        createdBy: actor.id,
        status: "pendiente_administracion",
      });
      break;
    }
    case "courtesy_decide": {
      const courtesy = find(data.courtesies, body.id);
      requireThat(
        courtesy.status === "pendiente_administracion",
        "La cortesía ya fue decidida.",
        409,
      );
      requireThat(
        typeof body.approved === "boolean",
        "Indica aprobación o rechazo.",
      );
      courtesy.status = body.approved ? "autorizado" : "rechazado";
      courtesy.decidedBy = actor.id;
      courtesy.decision = reason;
      break;
    }
    case "user_create": {
      const email = text(body.email, "Correo", 5, 200).toLowerCase();
      requireThat(/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email), "Correo inválido.");
      requireThat(
        Object.hasOwn(ROLE_LABELS, String(body.role)),
        "Perfil inválido.",
      );
      requireThat(
        !store.db.prepare("SELECT id FROM users WHERE email=?").get(email),
        "El correo ya existe.",
        409,
      );
      const userId = randomUUID();
      store.db
        .prepare(
          "INSERT INTO users (id,name,email,role,password) VALUES (?,?,?,?,?)",
        )
        .run(
          userId,
          text(body.name, "Nombre", 2, 100),
          email,
          String(body.role),
          hashPassword(body.password),
        );
      entity = userId;
      break;
    }
    case "user_update": {
      const user = store.userRows().find((item) => item.id === body.id);
      requireThat(user, "Usuario no encontrado.", 404);
      requireThat(
        typeof body.active === "boolean" &&
          Object.hasOwn(ROLE_LABELS, String(body.role)),
        "Perfil o estado inválido.",
      );
      if (user.role === "admin" && (body.role !== "admin" || !body.active))
        requireThat(
          store
            .userRows()
            .filter((item) => item.role === "admin" && item.active).length > 1,
          "Debe quedar una cuenta de Administración activa.",
        );
      store.db
        .prepare("UPDATE users SET role=?,active=? WHERE id=?")
        .run(String(body.role), body.active ? 1 : 0, user.id);
      if (typeof body.password === "string" && body.password.length)
        store.db
          .prepare("UPDATE users SET password=? WHERE id=?")
          .run(hashPassword(body.password), user.id);
      // Por ejemplo, si perdió el celular: al volver a entrar deberá activar el 2FA de nuevo.
      if (body.resetTotp === true) {
        store.db
          .prepare("UPDATE users SET totp_secret=NULL,totp_pending=NULL,totp_step=0 WHERE id=?")
          .run(user.id);
        reason += " Se reinició el segundo factor (2FA).";
      }
      store.db.prepare("DELETE FROM sessions WHERE user_id=?").run(user.id);
      break;
    }
  }
  return { entity, reason };
}
