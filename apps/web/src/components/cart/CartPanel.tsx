import { useCallback, useEffect, useMemo, useRef, useState } from 'react';

import { ApiError, asApiError, catalogApi, EMPTY_ORDER_MESSAGE, ordersApi } from '@/api';
import type {
  CreateOrderRequest,
  CreatedOrderResult,
  DeliveryQuote,
  RestaurantResponse,
} from '@/api';
import { useCart } from '@/cart';
import type { CartItem } from '@/cart';
import type { Coordinates } from '@/lib/geolocation';
import { formatClp } from '@/lib/format';
import { clearLastAddress, readLastAddress, writeLastAddress } from '@/lib/lastAddress';
import { useSilentRefresh } from '@/lib/useSilentRefresh';
import { Button } from '@/components/ui';
import { useSession } from '@/session';

import { CartItemRow } from './CartItemRow';
import { CheckoutForm } from './CheckoutForm';
import type { CheckoutValues } from './CheckoutForm';
import { OrderConfirmation } from './OrderConfirmation';

export interface CartPanelProps {
  /** Name of every restaurant of the catalog, to name the local of the cart. */
  restaurantNames: Map<number, string>;
}

/**
 * Message shown when the server answers the quote without data.
 *
 * The quote of the server is the only source of the price of the dispatch,
 * so the app never calculates one of its own.
 */
const NO_QUOTE_MESSAGE = 'No pudimos calcular el envío. Inténtalo de nuevo.';

/** Message shown when the customer confirms without a confirmed place. */
export const LOCATION_REQUIRED_MESSAGE =
  'Busca la dirección y confirma la ubicación antes de confirmar el pedido.';

/** Message shown while the local of the cart does not take orders. */
export const STORE_CLOSED_MESSAGE =
  'El local está cerrado en este momento: no podrás confirmar el pedido hasta que vuelva a abrir.';

/** State of the quote of the dispatch. */
interface DeliveryQuoteState {
  /** Quote of the server, or null when there is none. */
  quote: DeliveryQuote | null;
  /** Literal message of the server when the quote fails. */
  quoteError: string | null;
  /** Show a quote the panel asked for itself. */
  replaceQuote: (quote: DeliveryQuote) => void;
}

function quoteItems(items: readonly CartItem[]) {
  return items.map((item) => ({ product_id: item.productId, quantity: item.quantity }));
}

/**
 * Ask the server for the price of the dispatch.
 *
 * The quote needs the coordinates of the destination and the items of the
 * cart, so it is asked when both are there and forgotten when one of them
 * is gone.
 */
function useDeliveryQuote(
  items: readonly CartItem[],
  coordinates: Coordinates | null,
): DeliveryQuoteState {
  const [quote, setQuote] = useState<DeliveryQuote | null>(null);
  const [quoteError, setQuoteError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;

    if (coordinates !== null && items.length > 0) {
      void ordersApi
        .quoteDelivery({
          items: quoteItems(items),
          latitude: coordinates.latitude,
          longitude: coordinates.longitude,
        })
        .then((answer) => {
          if (cancelled) {
            return;
          }

          setQuote(answer);
          setQuoteError(answer === null ? NO_QUOTE_MESSAGE : null);
        })
        .catch((cause) => {
          if (cancelled) {
            return;
          }

          setQuote(null);
          setQuoteError(asApiError(cause).message);
        });
    } else {
      setQuote(null);
      setQuoteError(null);
    }

    return () => {
      cancelled = true;
    };
  }, [coordinates, items]);

  const replaceQuote = useCallback((next: DeliveryQuote) => {
    setQuote(next);
    setQuoteError(null);
  }, []);

  return { quote, quoteError, replaceQuote };
}

/**
 * Dishes of the cart the server said are sold out.
 *
 * The orders service names them ("Ya no está disponible: Combo Flash"), so
 * the panel can offer to take them out (QA de casos de borde, M10).
 */
export function soldOutItems(message: string | null, items: readonly CartItem[]): CartItem[] {
  if (message === null || !/^ya no est[aá]n? disponibles?/i.test(message.trim())) {
    return [];
  }

  // Longest names first, taking each one out of the list: "Pizza" must not
  // match "Pizza Napolitana", and a name with a comma still matches whole.
  let list = `, ${message.slice(message.indexOf(':') + 1).trim()}, `.toLowerCase();
  const found = new Set<number>();

  for (const item of [...items].sort((a, b) => b.name.length - a.name.length)) {
    const segment = `, ${item.name.trim().toLowerCase()}, `;

    if (list.includes(segment)) {
      found.add(item.productId);
      list = list.replace(segment, ', ');
    }
  }

  return items.filter((item) => found.has(item.productId));
}

/** Whether the local of the cart says it does not take orders now. */
function isClosed(restaurant: RestaurantResponse | undefined): boolean {
  return restaurant !== undefined && (restaurant.open === false || restaurant.acceptingOrders === false);
}

/**
 * A total the customer has to see before paying it: it changed, or there was
 * no quote on screen (`from` is null).
 */
interface PriceChange {
  from: number | null;
  to: number;
}

/**
 * Cart of the customer and its checkout (spec S9).
 *
 * The cart lives in the browser. The checkout sends the address, the payment
 * method and the items to `POST /api/orders`; the total the customer sees
 * after the order is the one the server answered with.
 *
 * The panel owns the items, so it is the one that asks for the quote of the
 * dispatch (`POST /api/orders/delivery-quote`) once the checkout resolves the
 * coordinates of the destination. Right before creating the order it quotes
 * again: a price the store changed meanwhile is shown before the customer
 * pays it (QA de casos de borde, N01).
 */
export function CartPanel({ restaurantNames }: CartPanelProps) {
  const {
    items,
    itemCount,
    subtotal,
    increaseItem,
    decreaseItem,
    removeItem,
    clear,
    updatePrices,
  } = useCart();
  const { session } = useSession();
  const userId = session?.userId ?? null;

  const [error, setError] = useState<ApiError | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [createdOrder, setCreatedOrder] = useState<CreatedOrderResult | null>(null);
  const [coordinates, setCoordinates] = useState<Coordinates | null>(null);
  const [priceChange, setPriceChange] = useState<PriceChange | null>(null);
  const [restaurants, setRestaurants] = useState<RestaurantResponse[] | null>(null);
  const { quote, quoteError, replaceQuote } = useDeliveryQuote(items, coordinates);

  // An error belongs to the cart and the place it was answered for: when
  // either changes, it is no longer true (QA de casos de borde, X03).
  const errorContext = useRef({ items, coordinates });

  useEffect(() => {
    if (errorContext.current.items !== items || errorContext.current.coordinates !== coordinates) {
      errorContext.current = { items, coordinates };
      setError(null);
    }
  }, [items, coordinates]);

  // The pending confirmation belongs to these dishes, quantities and place.
  // New prices alone keep it: they arrive together with it.
  const orderContext = `${items.map((item) => `${item.productId}x${item.quantity}`).join()}@${
    coordinates?.latitude
  },${coordinates?.longitude}`;

  useEffect(() => {
    setPriceChange(null);
  }, [orderContext]);

  // Read while rendering, so another user in the same tab never starts with
  // the address of the previous one. The form only reads it when it mounts:
  // for a new user and after an order.
  // `createdOrder` is there to read again once an order was made.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const lastAddress = useMemo(() => readLastAddress(userId), [userId, createdOrder]);

  // After an order, adding a dish starts the next one (QA de casos de borde, X02).
  useEffect(() => {
    if (createdOrder !== null && items.length > 0) {
      setCreatedOrder(null);
    }
  }, [createdOrder, items.length]);

  const localNames = [
    ...new Set(
      items.map((item) => restaurantNames.get(item.restaurantId) ?? `Local ${item.restaurantId}`),
    ),
  ];

  const merchantLabel =
    localNames.length === 1 ? (localNames[0] ?? '') : 'Varios locales';

  /**
   * A pedido belongs to a single local: the server rejects the one that
   * mixes two of them. The cart says it before the customer confirms, but
   * the answer of the server is the one that ends up on the screen.
   */
  const mixedLocals = localNames.length > 1;

  // The local may close while the customer fills the cart: the panel reads
  // the catalog again and says it before the customer confirms (M11).
  const restaurantId = items[0]?.restaurantId ?? null;
  const hasItems = items.length > 0;
  const readRestaurants = useCallback(() => catalogApi.listRestaurants(), []);

  useEffect(() => {
    if (!hasItems) {
      return undefined;
    }

    let active = true;

    readRestaurants()
      .then((answer) => {
        if (active) {
          setRestaurants(answer);
        }
      })
      .catch(() => {
        // Without the catalog the panel says nothing: the server still
        // rejects an order to a closed local.
      });

    return () => {
      active = false;
    };
  }, [hasItems, readRestaurants]);

  useSilentRefresh(readRestaurants, setRestaurants, hasItems);

  const storeClosed =
    !mixedLocals &&
    restaurantId !== null &&
    isClosed(restaurants?.find((restaurant) => restaurant.id === restaurantId));

  /**
   * Keep the coordinates the checkout resolved.
   *
   * The same place is kept as it is, so the quote is not asked again for the
   * same destination.
   */
  const handleCoordinatesChange = useCallback((next: Coordinates | null): void => {
    setCoordinates((current) => {
      if (current === null || next === null) {
        return next;
      }

      return current.latitude === next.latitude && current.longitude === next.longitude
        ? current
        : next;
    });
  }, []);

  const handleAddressEdit = useCallback(() => {
    setError(null);
  }, []);

  const handleForgetAddress = useCallback(() => {
    clearLastAddress(userId);
  }, [userId]);

  /** Read the prices of the local again, so the lines match the new total. */
  const refreshPrices = async (): Promise<void> => {
    if (restaurantId === null) {
      return;
    }

    try {
      const products = await catalogApi.listProducts({ restaurantId });
      updatePrices(new Map(products.map((product) => [product.id, product.price])));
    } catch {
      // The total of the server is what counts; the lines are a preview.
    }
  };

  const handleSubmit = async (values: CheckoutValues): Promise<void> => {
    setError(null);

    if (items.length === 0) {
      setError(new ApiError(EMPTY_ORDER_MESSAGE, { status: 400, kind: 'badRequest' }));
      return;
    }

    if (values.coordinates === null) {
      setError(new ApiError(LOCATION_REQUIRED_MESSAGE, { status: 400, kind: 'badRequest' }));
      return;
    }

    setSubmitting(true);

    try {
      // Quote again: the store may have changed a price since the customer
      // read the total. A different total is shown and confirmed first.
      const fresh = await ordersApi.quoteDelivery({
        items: quoteItems(items),
        latitude: values.coordinates.latitude,
        longitude: values.coordinates.longitude,
      });

      if (fresh === null) {
        setError(new ApiError(NO_QUOTE_MESSAGE, { status: 502, kind: 'serverError' }));
        return;
      }

      // Nobody pays a total they did not see: without a quote on screen, or
      // with a different one, the new total is shown and confirmed first.
      if (quote === null || fresh.total !== quote.total) {
        setPriceChange({ from: quote?.total ?? null, to: fresh.total });
        replaceQuote(fresh);
        await refreshPrices();
        return;
      }

      const body: CreateOrderRequest = {
        address: values.address.trim(),
        payment_method: values.paymentMethod,
        items: quoteItems(items),
        latitude: values.coordinates.latitude,
        longitude: values.coordinates.longitude,
      };

      const order = await ordersApi.createOrder(body);

      const remembered = { address: body.address, coordinates: values.coordinates };
      writeLastAddress(userId, remembered);
      setPriceChange(null);
      setCreatedOrder(order);
      clear();
    } catch (cause) {
      setError(asApiError(cause));
    } finally {
      setSubmitting(false);
    }
  };

  const soldOut = useMemo(
    () => {
      const fromError = soldOutItems(error?.message ?? null, items);
      return fromError.length > 0 ? fromError : soldOutItems(quoteError, items);
    },
    [error, quoteError, items],
  );

  const notices = (
    <>
      {storeClosed ? (
        <p
          role="alert"
          className="rounded-control border border-warning bg-warning-surface px-3 py-2 text-sm font-semibold text-warning"
        >
          {STORE_CLOSED_MESSAGE}
        </p>
      ) : null}

      {priceChange !== null ? (
        <div
          role="alert"
          className="flex flex-col gap-1 rounded-control border border-warning bg-warning-surface px-3 py-2 text-sm"
        >
          <p className="font-semibold text-warning">
            {priceChange.from !== null
              ? 'El local cambió el precio de tu pedido.'
              : 'Revisa el total antes de confirmar.'}
          </p>
          <p className="text-foreground">
            {priceChange.from !== null ? (
              <>
                Antes: <span className="nums-tabular">{formatClp(priceChange.from)}</span> · Nuevo
                total:{' '}
              </>
            ) : (
              'Total: '
            )}
            <span className="nums-tabular font-bold">{formatClp(priceChange.to)}</span>
          </p>
          <p className="text-xs text-foreground-secondary">
            Presiona el botón para confirmar con este total.
          </p>
        </div>
      ) : null}

      {soldOut.length > 0 ? (
        <div className="flex flex-wrap gap-2">
          {soldOut.map((item) => (
            <Button
              key={item.productId}
              variant="secondary"
              size="sm"
              onClick={() => removeItem(item.productId)}
            >
              Quitar {item.name} (agotado)
            </Button>
          ))}
        </div>
      ) : null}
    </>
  );

  return (
    <aside
      aria-labelledby="cart-title"
      className="flex flex-col gap-4 rounded-container border border-border bg-surface p-5 shadow-card"
    >
      <div className="flex items-center justify-between gap-3">
        <h2 id="cart-title" className="font-display text-lg font-bold text-foreground">
          Mi Carrito
        </h2>
        <span className="rounded-full bg-surface-hover px-2.5 py-0.5 text-xs font-semibold text-foreground-secondary">
          {itemCount} {itemCount === 1 ? 'ítem' : 'ítems'}
        </span>
      </div>

      {createdOrder !== null ? (
        <OrderConfirmation order={createdOrder} onNewOrder={() => setCreatedOrder(null)} />
      ) : (
        <>
          {items.length === 0 ? (
            <div className="flex flex-col gap-1">
              <p className="text-sm font-semibold text-foreground">Tu carrito está vacío</p>
              <p className="text-sm text-foreground-secondary">
                Agrega platos del catálogo para continuar.
              </p>
            </div>
          ) : (
            <>
              <p className="rounded-control bg-surface-hover px-3 py-2 text-sm font-semibold text-foreground-secondary">
                {merchantLabel}
              </p>

              {mixedLocals ? (
                <p
                  role="status"
                  className="rounded-control bg-warning-surface px-3 py-2 text-sm font-semibold text-warning"
                >
                  Un pedido es de un solo local: quita los platos del otro local.
                </p>
              ) : null}

              <ul className="flex flex-col gap-2">
                {items.map((item) => (
                  <CartItemRow
                    key={item.productId}
                    item={item}
                    onIncrease={() => increaseItem(item.productId)}
                    onDecrease={() => decreaseItem(item.productId)}
                    onRemove={() => removeItem(item.productId)}
                  />
                ))}
              </ul>

              <div className="flex items-baseline justify-between gap-3 border-t border-border pt-3">
                <span className="text-sm text-foreground-secondary">Subtotal</span>
                <span className="nums-tabular font-display text-lg font-bold text-foreground">
                  {formatClp(subtotal)}
                </span>
              </div>
            </>
          )}

          <CheckoutForm
            key={userId ?? 'guest'}
            onSubmit={handleSubmit}
            submitting={submitting}
            error={error}
            onCoordinatesChange={handleCoordinatesChange}
            quote={quote}
            quoteError={quoteError}
            initialLocation={lastAddress}
            onAddressEdit={handleAddressEdit}
            onForgetAddress={handleForgetAddress}
            notices={notices}
            submitLabel={
              priceChange === null
                ? 'Confirmar pedido'
                : priceChange.from !== null
                  ? 'Confirmar con el precio nuevo'
                  : 'Confirmar este total'
            }
          />
        </>
      )}
    </aside>
  );
}
