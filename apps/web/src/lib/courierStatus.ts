import type { Role } from '@/session';

/** Order labels the courier is allowed to set. */
export type CourierOrderTransition = 'Retirado' | 'Entregado';

function routeStatusKey(status: string): string {
  return status.trim().toUpperCase().replace(/\s+/g, '_');
}

/**
 * Next order transition allowed from the status of a route.
 *
 * `orders-service` synchronizes the route when the order changes:
 * `Listo para retiro` becomes `RETIRAR_PEDIDO`, `Retirado` becomes
 * `EN_CAMINO`, and `Entregado` becomes `ENTREGADO`. The route status is
 * therefore the only state the routes endpoint needs to expose the next
 * action of the courier.
 */
export function nextCourierTransition(
  routeStatus: string,
  role: Role,
): CourierOrderTransition | null {
  if (role !== 'REPARTIDOR') {
    return null;
  }

  switch (routeStatusKey(routeStatus)) {
    case 'ASSIGNED':
    case 'ASIGNADO':
    case 'RETIRAR_PEDIDO':
    case 'LISTO_PARA_RETIRO':
      return 'Retirado';
    case 'EN_CAMINO':
      return 'Entregado';
    default:
      return null;
  }
}

/** Whether a route belongs to the completed-delivery history. */
export function isCompletedCourierRoute(routeStatus: string): boolean {
  return routeStatusKey(routeStatus) === 'ENTREGADO';
}

/**
 * Whether a route died with its order (`Cancelado` or `Rechazado`).
 *
 * There is nothing left to deliver, so the route is neither an active route
 * nor a completed delivery. A route the courier releases goes back to
 * `Pendiente` and stays active for someone to take it again.
 */
export function isVoidedCourierRoute(routeStatus: string): boolean {
  const key = routeStatusKey(routeStatus);

  return key === 'CANCELADO' || key === 'RECHAZADO';
}
