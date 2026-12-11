import { useEffect, useMemo, useState } from 'react';

import { asApiError, ordersApi } from '@/api';
import type { ApiError, OrderListItem } from '@/api';
import { ApiErrorNotice } from '@/components/errors/ApiErrorNotice';
import { OrderStatusBadge } from '@/components/orders/OrderStatusBadge';
import { Skeleton } from '@/components/ui';
import { formatClp, formatOrderDate } from '@/lib/format';
import { isClosedOrderStatus } from '@/lib/orderStatus';

import { useStoreContext } from './StoreContext';

/**
 * Dispatch history of the store.
 *
 * It lists the orders of the local that are already closed — delivered,
 * cancelled or rejected — from the same listing the kitchen reads.
 */
export function StoreDispatchHistoryPage() {
  const { selectedStoreId } = useStoreContext();
  const [orders, setOrders] = useState<OrderListItem[]>([]);
  const [error, setError] = useState<ApiError | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;

    setLoading(true);
    setError(null);

    ordersApi
      .listOrders('restaurant')
      .then((list) => {
        if (active) {
          setOrders(list);
          setLoading(false);
        }
      })
      .catch((cause: unknown) => {
        if (active) {
          setError(asApiError(cause));
          setLoading(false);
        }
      });

    return () => {
      active = false;
    };
  }, [selectedStoreId]);

  const closed = useMemo(
    () =>
      orders
        .filter((order) => isClosedOrderStatus(order.status))
        .sort((a, b) => b.createdAt.localeCompare(a.createdAt)),
    [orders],
  );

  return (
    <div className="mx-auto w-full max-w-app px-4 py-6 md:px-8">
      <header className="mb-6 flex flex-col gap-1">
        <h1 className="font-display text-2xl font-bold text-foreground">Historial de despachos</h1>
        <p className="text-sm text-foreground-secondary">
          Pedidos de tu local que ya terminaron, con su estado final.
        </p>
      </header>

      {error !== null ? <ApiErrorNotice error={error} /> : null}

      {loading ? (
        <Skeleton label="Cargando historial" blocks={3} height="h-20" />
      ) : closed.length === 0 && error === null ? (
        <div className="rounded-container border border-dashed border-border bg-surface p-8 text-center">
          <p className="font-display text-lg font-bold text-foreground">
            Todavía no hay pedidos terminados
          </p>
          <p className="mt-1 text-sm text-foreground-secondary">
            Los pedidos entregados, cancelados o rechazados aparecerán aquí.
          </p>
        </div>
      ) : (
        <ul aria-label="Pedidos despachados" className="flex flex-col gap-3">
          {closed.map((order) => (
            <li key={order.id}>
              <article
                aria-label={`Pedido ${order.code}`}
                className="flex flex-col gap-3 rounded-container border border-border bg-surface p-4 shadow-card sm:flex-row sm:items-center sm:justify-between"
              >
                <div className="flex flex-col gap-1">
                  <span className="nums-tabular font-display text-base font-bold text-foreground">
                    #{order.code}
                  </span>
                  <span className="text-sm text-foreground-secondary">{order.clientName}</span>
                  <span className="text-xs text-foreground-muted">
                    {formatOrderDate(order.createdAt)}
                  </span>
                </div>
                <div className="flex items-center gap-4">
                  <span className="nums-tabular font-display text-base font-bold text-foreground">
                    {formatClp(order.total)}
                  </span>
                  <OrderStatusBadge status={order.status} />
                </div>
              </article>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
