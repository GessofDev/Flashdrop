/**
 * The order machine, as the customer sees it (spec S6).
 *
 * `orders-service` owns the statuses of an order and the transitions between
 * them. The app does not reimplement them: it only reads the status the
 * backend sends and shows how far the order got.
 *
 * The statuses of the backend are, in order:
 * `Nuevo pedido`, `Preparando`, `Listo para retiro`, `Retirado`, `En camino`
 * and `Entregado`. `En camino` is legacy — no role can set it anymore — so it
 * is **not** a step of the tracking: the phase of the transit comes from the
 * status of the route (see `src/lib/routeStatus.ts`).
 */

/**
 * The five steps of the tracking of an order.
 *
 * They are the states the customer follows, in order, from the reception of
 * the order to its delivery.
 */
export const ORDER_STEPS = [
  'Confirmado',
  'En cocina',
  'Listo para retiro',
  'Retirado',
  'Entregado',
] as const;

/** One step of the tracking. */
export type OrderStep = (typeof ORDER_STEPS)[number];

/**
 * Steps already done, by status of the backend.
 *
 * The count is the number of steps the order completed, so the stepper shows
 * the milestone reached and the one that comes next. A legacy `En camino` has
 * the same progress as `Retirado`: the order is already on its way.
 */
const COMPLETED_STEPS_BY_STATUS: Readonly<Record<string, number>> = {
  'nuevo pedido': 1,
  preparando: 2,
  'listo para retiro': 3,
  retirado: 4,
  'en camino': 4,
  entregado: 5,
};

/**
 * How many steps of the tracking the order completed.
 *
 * An unknown status completes no step: the app never guesses the progress of
 * an order it cannot read.
 */
export function completedStepsForStatus(status: string): number {
  return COMPLETED_STEPS_BY_STATUS[status.trim().toLowerCase()] ?? 0;
}

/**
 * Whether the order was delivered.
 *
 * The order is delivered when its status is `Entregado`; the comparison
 * ignores the case and the spaces, because the backend spells the status
 * with the label of its enum.
 */
export function isDeliveredStatus(status: string): boolean {
  return status.trim().toLowerCase() === 'entregado';
}

/**
 * Whether the status is one of the statuses of the backend.
 *
 * The screens use it to tell a known milestone from a value nobody can
 * explain.
 */
export function isKnownOrderStatus(status: string): boolean {
  return status.trim().toLowerCase() in COMPLETED_STEPS_BY_STATUS;
}

/** Labels of the statuses that close an order, as the backend spells them. */
export const CLOSED_ORDER_STATUSES = ['Entregado', 'Cancelado', 'Rechazado'] as const;

/**
 * Whether the order is over: delivered, cancelled or rejected.
 *
 * A closed order has no live route to follow, even when the backend sends no
 * cancellation date (the courier can cancel after pickup without one).
 */
export function isClosedOrderStatus(status: string): boolean {
  const key = status.trim().toLowerCase();

  return key === 'entregado' || key === 'cancelado' || key === 'rechazado';
}

/** Whether the customer can still cancel the order by himself. */
export function isCancellableByCustomer(status: string): boolean {
  const key = status.trim().toLowerCase();

  return key === 'pendiente de pago' || key === 'nuevo pedido';
}
