import { useCallback, useEffect, useMemo, useRef, useState } from 'react';

import { asApiError, ordersApi, storeCatalogApi } from '@/api';
import type { ApiError, OrderDetail, OrderListItem, OwnerRestaurantResponse } from '@/api';
import { ApiErrorNotice } from '@/components/errors/ApiErrorNotice';
import { useStoreContext } from '@/components/store';
import { Button, Skeleton } from '@/components/ui';
import { createKitchenChime } from '@/lib/kitchenChime';
import type { KitchenChime } from '@/lib/kitchenChime';
import { isKitchenStatus, KITCHEN_COLUMNS, KITCHEN_STATUSES, matchesKitchenColumn, nextKitchenTransition } from '@/lib/kitchenStatus';
import { useSession } from '@/session';
import type { Role } from '@/session';

import { KitchenColumn } from './KitchenColumn';
import { KitchenOrderCard } from './KitchenOrderCard';
import { OrderDetailDrawer } from './OrderDetailDrawer';
import { RejectOrderDialog } from './RejectOrderDialog';

/** Orders from the one that waits the longest; an unreadable date goes last. */
function oldestFirst(orders: OrderListItem[]): OrderListItem[] {
  const time = (value: string): number => {
    const parsed = Date.parse(value);

    return Number.isNaN(parsed) ? Number.POSITIVE_INFINITY : parsed;
  };

  return [...orders].sort((a, b) => time(a.createdAt) - time(b.createdAt));
}

/** How often the board asks for the orders on its own. */
const REFRESH_INTERVAL_MS = 30_000;

interface KitchenState {
  /** Orders the backend answered with. */
  orders: OrderListItem[];
  /** Failure of the call, with the message of the backend. */
  error: ApiError | null;
  /** Whether the first call is still in flight. */
  loading: boolean;
}

/**
 * The current instant, in epoch milliseconds.
 *
 * The board measures the elapsed time of every card, so it needs a clock. It
 * ticks once per second and it is the only place of the board that keeps a
 * timer alive.
 */
function useNow(intervalMs = 1000): number {
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    const timer = setInterval(() => {
      setNow(Date.now());
    }, intervalMs);

    return () => {
      clearInterval(timer);
    };
  }, [intervalMs]);

  return now;
}

/**
 * Whether the keyboard event happened inside a field.
 *
 * The shortcut of the board must never swallow a space the user is typing, so
 * the fields are left alone.
 */
function isEditableTarget(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) {
    return false;
  }

  const tag = target.tagName;

  return tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || target.isContentEditable;
}

/**
 * Monitor de cocina of the restaurant (spec S6 and S12).
 *
 * The board is built from the mockup
 * `monitor_de_cocina_y_gestor_de_pedidos_mi_tienda`: three columns — the
 * orders to accept, the ones in the kitchen and the ones waiting for the
 * courier —, the elapsed time of every card measured from its creation, the
 * chime of a new order and the keyboard shortcut that advances a card.
 *
 * The board reads the orders of the restaurant with `view=restaurant`, again
 * every 30 seconds so a new order rings without anybody touching it, and it
 * moves them with the only two statuses the role may set.
 */
export function KitchenBoardPage() {
  const { activeRole } = useSession();
  const { selectedStoreId } = useStoreContext();
  const role: Role = activeRole ?? 'CLIENTE';

  const [state, setState] = useState<KitchenState>({ orders: [], error: null, loading: true });
  const [details, setDetails] = useState<Record<string, OrderDetail>>({});
  const [detailErrors, setDetailErrors] = useState<Record<string, ApiError>>({});
  const [actionError, setActionError] = useState<ApiError | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [pendingOrderId, setPendingOrderId] = useState<string | null>(null);
  const [openOrderId, setOpenOrderId] = useState<string | null>(null);
  const [selectedOrderId, setSelectedOrderId] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [muted, setMuted] = useState(false);
  const [chime] = useState<KitchenChime>(() => createKitchenChime());
  const [reloadToken, setReloadToken] = useState(0);
  const [refreshFailed, setRefreshFailed] = useState(false);
  const [store, setStore] = useState<OwnerRestaurantResponse | null>(null);
  const [reopening, setReopening] = useState(false);

  // The kitchen says when the local does not take new orders, so a store
  // that closed it and forgot keeps finding out (QA de casos de borde, M06).
  useEffect(() => {
    let active = true;

    const read = (): void => {
      storeCatalogApi
        .getMyRestaurant()
        .then((answer) => {
          if (active) {
            setStore(answer);
          }
        })
        .catch(() => {
          // Without the local the board still works; the banner just waits.
        });
    };

    read();
    const timer = setInterval(read, REFRESH_INTERVAL_MS);

    return () => {
      active = false;
      clearInterval(timer);
    };
  }, [selectedStoreId, reloadToken]);

  const reopenStore = (): void => {
    setReopening(true);
    storeCatalogApi
      .setOpenStatus(true)
      .then((answer) => setStore(answer))
      .catch((cause: unknown) => setActionError(asApiError(cause)))
      .finally(() => setReopening(false));
  };
  const [rejectTarget, setRejectTarget] = useState<OrderListItem | null>(null);
  const [rejectError, setRejectError] = useState<ApiError | null>(null);

  const now = useNow();
  const mounted = useRef(true);
  const requestedDetails = useRef<Set<string>>(new Set());
  const knownPending = useRef<Set<string>>(new Set());

  useEffect(() => {
    mounted.current = true;

    return () => {
      mounted.current = false;
      chime.dispose();
    };
  }, [chime]);

  useEffect(() => {
    let active = true;
    // A refresh never overlaps the first load nor the previous refresh.
    let busy = true;
    setRefreshFailed(false);
    requestedDetails.current.clear();
    setDetails({});
    setDetailErrors({});
    setState((current) => ({ ...current, loading: true, error: null }));

    // The board only shows the active statuses, so the backend answers with those
    // alone: asking for the whole history made the kitchen wait for orders it
    // discarded afterwards.
    const readOrders = () =>
      ordersApi.listOrders('restaurant', { statuses: KITCHEN_STATUSES });

    readOrders()
      .then((orders) => {
        if (active) {
          setState({ orders, error: null, loading: false });
        }
      })
      .catch((cause: unknown) => {
        if (active) {
          setState((current) => ({
            ...current,
            error: asApiError(cause),
            loading: false,
          }));
        }
      })
      .finally(() => {
        busy = false;
      });

    // The refresh is silent: no skeleton, and a failure keeps the orders on screen.
    const timer = setInterval(() => {
      if (busy) {
        return;
      }

      busy = true;

      readOrders()
        .then((orders) => {
          if (active) {
            setState({ orders, error: null, loading: false });
            setRefreshFailed(false);
          }
        })
        .catch(() => {
          if (active) {
            setRefreshFailed(true);
          }
        })
        .finally(() => {
          busy = false;
        });
    }, REFRESH_INTERVAL_MS);

    return () => {
      active = false;
      clearInterval(timer);
    };
  }, [reloadToken, selectedStoreId]);

  /**
   * Read the detail of every order the board shows.
   *
   * The listing of the backend carries no dishes, so the board reads the
   * detail of every card once: the card shows the dishes and the drawer
   * reuses the same answer instead of asking again.
   */
  useEffect(() => {
    for (const order of state.orders) {
      // Closed orders are not on the board: reading their detail would flood the
      // server when the store has a long history.
      if (!isKitchenStatus(order.status) || requestedDetails.current.has(order.id)) {
        continue;
      }

      requestedDetails.current.add(order.id);

      ordersApi
        .getOrder(order.id)
        .then((detail) => {
          if (mounted.current) {
            setDetails((current) => ({ ...current, [order.id]: detail }));
          }
        })
        .catch((cause: unknown) => {
          if (mounted.current) {
            setDetailErrors((current) => ({ ...current, [order.id]: asApiError(cause) }));
          }
        });
    }
  }, [state.orders]);

  /**
   * Ring the chime when a new order enters the board.
   *
   * The chime is silent when the kitchen silenced it; the mute lives in the
   * chime itself, so the effect does not have to repeat the rule.
   */
  useEffect(() => {
    const pending = new Set(
      state.orders
        .filter((order) => order.status.trim().toLowerCase() === 'nuevo pedido')
        .map((order) => order.id),
    );

    const fresh = [...pending].filter((orderId) => !knownPending.current.has(orderId));

    if (fresh.length > 0) {
      chime.play();
    }

    knownPending.current = pending;
  }, [chime, state.orders]);

  useEffect(() => {
    chime.setMuted(muted);
  }, [chime, muted]);

  /**
   * Move an order to the next status of the kitchen.
   *
   * The endpoint answers without the new status, so the board reads the
   * listing again: the card moves to the column the backend answers with.
   */
  const advance = useCallback(async (order: OrderListItem, target: string): Promise<void> => {
    setPendingOrderId(order.id);
    setActionError(null);
    setNotice(null);

    try {
      await ordersApi.updateOrderStatus(order.id, target);
      setNotice(`Pedido ${order.code} movido a ${target}`);
      setReloadToken((token) => token + 1);
    } catch (cause: unknown) {
      setActionError(asApiError(cause));
    } finally {
      setPendingOrderId(null);
    }
  }, []);

  const openRejectDialog = useCallback((order: OrderListItem) => {
    setRejectError(null);
    setRejectTarget(order);
  }, []);

  const closeRejectDialog = useCallback(() => {
    setRejectError(null);
    setRejectTarget(null);
  }, []);

  /** Reject an order with the reason the store gave. */
  const reject = useCallback(
    async (order: OrderListItem, reasonCode: string, reasonText: string | undefined) => {
      setPendingOrderId(order.id);
      setActionError(null);
      setRejectError(null);
      setNotice(null);

      try {
        await ordersApi.updateOrderStatus(order.id, 'Rechazado', {
          reasonCode,
          ...(reasonText !== undefined ? { reasonText } : {}),
        });
        setNotice(`Pedido ${order.code} rechazado`);
        setRejectTarget(null);
        setOpenOrderId(null);
        setReloadToken((token) => token + 1);
      } catch (cause: unknown) {
        // The dialog stays open with what the store wrote, so it can try again.
        setRejectError(asApiError(cause));
      } finally {
        setPendingOrderId(null);
      }
    },
    [],
  );

  /**
   * The shortcut of the keyboard: the space key advances the selected card.
   *
   * The shortcut is ignored inside a field, so it never swallows a space the
   * user is typing.
   */
  useEffect(() => {
    const handler = (event: KeyboardEvent): void => {
      if (event.key !== ' ' && event.code !== 'Space') {
        return;
      }

      if (event.defaultPrevented || isEditableTarget(event.target)) {
        return;
      }

      if (selectedOrderId === null) {
        return;
      }

      const order = state.orders.find((candidate) => candidate.id === selectedOrderId);

      if (order === undefined) {
        return;
      }

      const target = nextKitchenTransition(order.status, role);

      if (target === null) {
        return;
      }

      event.preventDefault();
      void advance(order, target);
    };

    document.addEventListener('keydown', handler);

    return () => {
      document.removeEventListener('keydown', handler);
    };
  }, [advance, role, selectedOrderId, state.orders]);

  const visibleOrders = useMemo(() => {
    const needle = search.trim().toLowerCase();

    // The order that waits the longest goes on top: it is the next one to
    // attend (QA de casos de borde, M12).
    return oldestFirst(
      state.orders.filter((order) => {
        if (!isKitchenStatus(order.status)) {
          return false;
        }

        if (needle.length === 0) {
          return true;
        }

        return (
          order.code.toLowerCase().includes(needle) ||
          order.clientName.toLowerCase().includes(needle)
        );
      }),
    );
  }, [search, state.orders]);

  const openOrder =
    openOrderId === null ? null : state.orders.find((order) => order.id === openOrderId) ?? null;

  return (
    <div className="mx-auto w-full max-w-app px-4 py-6 md:px-8">
      <header className="mb-6 flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
        <div className="flex flex-col gap-1">
          <h1 className="font-display text-2xl font-bold text-foreground">Monitor de cocina</h1>
          <p className="text-sm text-foreground-secondary">
            Los pedidos de tu local, de la recepción a la entrega al repartidor. Se actualiza
            sola cada 30 segundos.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-3">
          <span className="rounded-control bg-surface px-3 py-2 text-sm text-foreground-secondary shadow-card">
            Pedidos activos:{' '}
            <span className="nums-tabular font-bold text-foreground">{visibleOrders.length}</span>
          </span>

          <input
            type="search"
            aria-label="Buscar pedido"
            placeholder="Buscar por código o cliente"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            className="h-10 rounded-control border border-border bg-surface px-3 text-sm text-foreground placeholder:text-foreground-muted"
          />

          <Button
            variant="secondary"
            size="sm"
            onClick={() => setReloadToken((token) => token + 1)}
          >
            Actualizar
          </Button>

          <Button
            variant="secondary"
            size="sm"
            aria-pressed={muted}
            onClick={() => {
              setMuted((value) => !value);
            }}
          >
            {muted ? 'Aviso sonoro: silenciado' : 'Aviso sonoro: activo'}
          </Button>
        </div>
      </header>

      {store !== null && store.acceptingOrders === false ? (
        <div
          role="alert"
          className="mb-6 flex flex-wrap items-center justify-between gap-3 rounded-container border border-warning bg-warning-surface p-4"
        >
          <p className="text-sm font-semibold text-warning">
            Tu local no está recibiendo pedidos. Los clientes no pueden pedir hasta que lo vuelvas a abrir.
          </p>
          <Button size="sm" disabled={reopening} onClick={reopenStore}>
            {reopening ? 'Abriendo...' : 'Volver a recibir pedidos'}
          </Button>
        </div>
      ) : store !== null && store.open === false ? (
        <p
          role="status"
          className="mb-6 rounded-container border border-warning bg-warning-surface p-4 text-sm font-semibold text-warning"
        >
          Tu local está fuera de su horario: no entran pedidos nuevos.
        </p>
      ) : null}

      {actionError !== null ? (
        <div className="mb-6">
          <ApiErrorNotice error={actionError} />
        </div>
      ) : null}

      {notice !== null ? (
        <p role="status" className="mb-6 text-sm font-medium text-success">
          {notice}
        </p>
      ) : null}

      {refreshFailed ? (
        <p role="alert" className="mb-6 text-sm font-medium text-destructive">
          No se pudo actualizar la cocina. Se volverá a intentar en 30 segundos.
        </p>
      ) : null}

      {state.error !== null ? (
        <div className="mb-6">
          <ApiErrorNotice error={state.error} />
        </div>
      ) : null}

      {state.loading ? (
        <Skeleton label="Cargando pedidos" blocks={3} height="h-36" />
      ) : (
        <div className="grid grid-cols-1 items-start gap-4 lg:grid-cols-3">
          {KITCHEN_COLUMNS.map((column) => {
            const orders = visibleOrders.filter((order) =>
              matchesKitchenColumn(order.status, column.status),
            );

            return (
              <KitchenColumn key={column.key} column={column} count={orders.length}>
                {orders.length === 0 ? (
                  <p
                    className={`rounded-container border border-dashed bg-surface p-6 text-center text-sm text-foreground-secondary ${column.accent.empty}`}
                  >
                    Sin pedidos
                  </p>
                ) : (
                  orders.map((order) => (
                    <KitchenOrderCard
                      key={order.id}
                      order={order}
                      detail={details[order.id] ?? null}
                      detailError={detailErrors[order.id] ?? null}
                      detailLoading={
                        details[order.id] === undefined && detailErrors[order.id] === undefined
                      }
                      now={now}
                      role={role}
                      accent={column.accent}
                      selected={selectedOrderId === order.id}
                      pending={pendingOrderId === order.id}
                      onSelect={(orderId) => {
                        setSelectedOrderId(orderId);
                      }}
                      onOpenDetail={(orderId) => {
                        setOpenOrderId(orderId);
                      }}
                      onAdvance={(targetOrder, target) => {
                        void advance(targetOrder, target);
                      }}
                      onReject={openRejectDialog}
                    />
                  ))
                )}
              </KitchenColumn>
            );
          })}
        </div>
      )}

      <OrderDetailDrawer
        order={openOrder}
        detail={openOrderId === null ? null : details[openOrderId] ?? null}
        error={openOrderId === null ? null : detailErrors[openOrderId] ?? null}
        loading={
          openOrderId !== null &&
          details[openOrderId] === undefined &&
          detailErrors[openOrderId] === undefined
        }
        role={role}
        pending={pendingOrderId !== null}
        onClose={() => {
          setOpenOrderId(null);
        }}
        onAdvance={(targetOrder, target) => {
          void advance(targetOrder, target);
        }}
        onReject={openRejectDialog}
      />

      {rejectTarget !== null ? (
        <RejectOrderDialog
          order={rejectTarget}
          pending={pendingOrderId === rejectTarget.id}
          error={rejectError}
          onConfirm={(code, text) => {
            void reject(rejectTarget, code, text);
          }}
          onClose={closeRejectDialog}
        />
      ) : null}
    </div>
  );
}
