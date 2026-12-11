import { useEffect, useMemo, useRef, useState } from 'react';

import { asApiError, ordersApi } from '@/api';
import type { ApiError, OrderListItem } from '@/api';
import { ApiErrorNotice } from '@/components/errors/ApiErrorNotice';
import { OrderStatusBadge } from '@/components/orders/OrderStatusBadge';
import { Button, Skeleton } from '@/components/ui';
import { formatClp, formatOrderDate } from '@/lib/format';
import { CLOSED_ORDER_STATUSES, isClosedOrderStatus } from '@/lib/orderStatus';

import { useStoreContext } from './StoreContext';

/** Orders the history asks for each time: small enough to answer fast. */
const PAGE_SIZE = 30;

/**
 * Dispatch history of the store.
 *
 * It lists the orders of the local that are already closed — delivered,
 * cancelled or rejected — one page at a time: a store with a long history
 * would otherwise wait for every order it ever received. A page shorter than
 * `PAGE_SIZE` is the last one, because the backend sends no total.
 */
export function StoreDispatchHistoryPage() {
  const { selectedStoreId } = useStoreContext();
  const [orders, setOrders] = useState<OrderListItem[]>([]);
  const [error, setError] = useState<ApiError | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [nextPage, setNextPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;

    return () => {
      mounted.current = false;
    };
  }, []);

  useEffect(() => {
    let active = true;

    setLoading(true);
    setError(null);
    setOrders([]);
    setNextPage(0);
    setHasMore(false);

    ordersApi
      .listOrders('restaurant', { statuses: CLOSED_ORDER_STATUSES, page: 0, size: PAGE_SIZE })
      .then((list) => {
        if (active) {
          setOrders(list);
          setNextPage(1);
          setHasMore(list.length >= PAGE_SIZE);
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

  const loadMore = () => {
    setLoadingMore(true);
    setError(null);

    ordersApi
      .listOrders('restaurant', { statuses: CLOSED_ORDER_STATUSES, page: nextPage, size: PAGE_SIZE })
      .then((list) => {
        if (!mounted.current) {
          return;
        }

        setOrders((current) => {
          const known = new Set(current.map((order) => order.id));

          return [...current, ...list.filter((order) => !known.has(order.id))];
        });
        setNextPage((current) => current + 1);
        setHasMore(list.length >= PAGE_SIZE);
        setLoadingMore(false);
      })
      .catch((cause: unknown) => {
        if (mounted.current) {
          setError(asApiError(cause));
          setLoadingMore(false);
        }
      });
  };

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

      {!loading && hasMore ? (
        <div className="mt-4 flex justify-center">
          <Button variant="secondary" disabled={loadingMore} onClick={loadMore}>
            {loadingMore ? 'Cargando…' : 'Cargar más'}
          </Button>
        </div>
      ) : null}
    </div>
  );
}
