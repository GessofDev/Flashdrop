import React from "react";
import type { SupportOrder } from "../../server/flashdrop";
import { clp, orderDiagnosis, orderTimeline } from "../v1/orderStory";
import { ErrorNotice, type ShownError } from "./ErrorNotice";

export type OrderState =
  | { status: "none" }
  | { status: "loading" }
  | { status: "error"; error: ShownError }
  | { status: "ready"; order: SupportOrder };

const when = (value: string) => new Date(value).toLocaleString("es-CL", { timeZone: "America/Santiago" });

/** Pedido del reporte: lo que el ejecutivo necesita para responder sin preguntarle a nadie. */
export function TicketOrderPanel({ state, category, onRetry, onOpenCourier, onOpenRestaurant }: { state: OrderState; category?: string; onRetry: () => void; onOpenCourier?: (id: number) => void; onOpenRestaurant?: (id: number) => void }) {
  if (state.status === "none") return null;
  if (state.status === "loading") return <div className="fd-meta">Cargando el pedido…</div>;
  if (state.status === "error")
    return (
      <div className="fd-order">
        <ErrorNotice error={state.error} prefix="No se pudo cargar el pedido: " />
        <button type="button" className="fd-button" onClick={onRetry}>Reintentar</button>
      </div>
    );
  const order = state.order;
  const diagnosis = orderDiagnosis(order, category);
  return (
    <section className="fd-order" aria-label={"Pedido " + order.code}>
      <div className={"fd-diagnosis " + diagnosis.tone}>{diagnosis.text}</div>
      <div className="fd-order-grid">
        <div className="fd-order-box">
          <h4>Pedido {order.code} · {order.status}</h4>
          <dl className="fd-kv">
            <dt>Cliente</dt>
            <dd>{order.clientName ?? "Sin nombre"}{order.clientId ? " (usuario " + order.clientId + ")" : ""}</dd>
            <dt>Restaurante</dt>
            <dd>
              {order.restaurantName ?? "—"}{order.restaurantId ? " (id " + order.restaurantId + ")" : ""}
              {order.restaurantId && onOpenRestaurant && <> · <button type="button" className="fd-link" onClick={() => onOpenRestaurant(order.restaurantId!)}>ver ficha</button></>}
            </dd>
            <dt>Repartidor</dt>
            <dd>
              {!order.courierId ? "Sin asignar" : onOpenCourier
                ? <button type="button" className="fd-link" onClick={() => onOpenCourier(order.courierId!)}>Id {order.courierId} · ver ficha</button>
                : "Id " + order.courierId}
            </dd>
            <dt>Dirección</dt>
            <dd>{[order.address, order.commune].filter(Boolean).join(", ") || "—"}</dd>
            <dt>Recepción</dt>
            <dd>{order.receptionMode === "SEGURO" ? "Con código de entrega" : order.receptionMode === "NORMAL" ? "Sin código de entrega" : "—"}</dd>
            <dt>Pago</dt>
            <dd>{order.paymentMethod ?? "—"}</dd>
            {order.deliveredAt && <><dt>Entregado</dt><dd>{when(order.deliveredAt)}</dd></>}
          </dl>
          <table className="fd-order-items">
            <thead>
              <tr><th>Producto</th><th>Cant.</th><th>Total</th></tr>
            </thead>
            <tbody>
              {order.items.map((item, index) => (
                <tr key={index}><td>{item.name}</td><td>{item.quantity}</td><td>{clp(item.lineTotal)}</td></tr>
              ))}
              <tr><td>Subtotal</td><td /><td>{clp(order.subtotal)}</td></tr>
              <tr><td>Envío</td><td /><td>{clp(order.deliveryFee)}</td></tr>
              <tr className="fd-order-total"><td>Total</td><td /><td>{clp(order.total)}</td></tr>
            </tbody>
          </table>
        </div>
        <div className="fd-order-box">
          <h4>Qué pasó</h4>
          <ol className="fd-timeline">
            {orderTimeline(order).map((step, index) => (
              <li key={index} className={step.tone}>
                <small>{step.at ? when(step.at) : "Ahora"}</small>
                <span>{step.title}</span>
                {step.detail && <em>{step.detail}</em>}
              </li>
            ))}
          </ol>
        </div>
      </div>
    </section>
  );
}
