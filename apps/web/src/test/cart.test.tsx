import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { soldOutItems } from '@/components/cart/CartPanel';
import { sessionStore } from '@/session';

import { catalogResponse, PRODUCTS, RESTAURANTS } from './support/catalogMock';
import { jsonResponse, mockFetch } from './support/fetchMock';
import type { RecordedCall } from './support/fetchMock';
import { renderApp, signIn } from './support/renderApp';

/** Answer of `POST /api/orders`: the envelope of `orders-service`. */
function orderCreated(total: number): Response {
  return jsonResponse({
    success: true,
    message: 'Pedido creado',
    data: { id: '00000000-0000-0000-0000-00000000002a', total },
  });
}

/** Answer of `POST /api/orders` when the rule of the backend rejects the order. */
function orderRejected(message: string): Response {
  return jsonResponse({ status: 400, error: 'BAD_REQUEST', message }, 400);
}

/**
 * Answer of `GET /api/orders/{id}`: the envelope of `orders-service`.
 *
 * The detail carries the code of the order, which the create endpoint does
 * not answer with.
 */
function orderDetail(code: string): Response {
  return jsonResponse({
    success: true,
    message: 'Pedido encontrado',
    data: {
      id: '00000000-0000-0000-0000-00000000002a',
      code,
      status: 'Nuevo pedido',
      total: 13980,
    },
  });
}

/**
 * Answers the calls of the checkout: the created order, the detail that
 * carries its code and the catalog of the marketplace.
 */
/** Answer of `POST /api/orders/delivery-quote`. */
function quoteAnswer(total = 10490): Response {
  return jsonResponse({
    success: true,
    message: 'Cotización calculada',
    data: {
      subtotal: total - 2500,
      deliveryFee: 2500,
      total,
      defaultFee: false,
      vehicle: 'MOTO',
      dimension: 1,
      distanceKm: 1.4,
      dimensionCost: 1000,
      distanceCost: 1500,
    },
  });
}

/** Answer of the geocoder: the first result of the address typed. */
function geocodeAnswer(): Response {
  return jsonResponse([
    { lat: '-33.4500', lon: '-70.6600', display_name: 'Av. Pedro de Valdivia 1234, Santiago' },
  ]);
}

function checkoutResponder(
  options: { created?: Response; detail?: Response; quote?: () => Response } = {},
): (call: RecordedCall) => Response {
  return (call: RecordedCall) => {
    const { pathname } = new URL(call.url, 'http://flashdrop.test');

    if (pathname === '/search') {
      return geocodeAnswer();
    }

    if (pathname === '/api/orders/delivery-quote') {
      return options.quote?.() ?? quoteAnswer();
    }

    if (call.method === 'POST' && call.url.startsWith('/api/orders')) {
      return options.created ?? orderCreated(13980);
    }

    if (call.method === 'GET' && call.url.startsWith('/api/orders/')) {
      return options.detail ?? orderDetail('FD-42');
    }

    return catalogResponse(call);
  };
}

/**
 * Cart and declarative checkout of the customer (spec S9): local cart,
 * `POST /api/orders` and the total of the backend.
 */
describe('cart and checkout', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ activeRole: 'CLIENTE' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  async function addProduct(name: string): Promise<void> {
    await userEvent.click(
      await screen.findByRole('button', { name: `Añadir ${name} al carrito` }),
    );
  }

  /** Type the address and search it, as the checkout asks before confirming. */
  async function confirmAddress(cart: HTMLElement, address: string): Promise<void> {
    await userEvent.type(within(cart).getByLabelText('Dirección de entrega'), address);
    await userEvent.click(within(cart).getByRole('button', { name: 'Buscar dirección' }));
    await waitFor(() =>
      expect(within(cart).getByText(/Ubicación confirmada/)).toBeInTheDocument(),
    );
  }

  it('reflects the quantities and the subtotal of the cart', async () => {
    mockFetch(catalogResponse);
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    expect(within(cart).getByText('Doble Smash Cheddar Bacon')).toBeInTheDocument();
    expect(within(cart).getByText('$7.990')).toBeInTheDocument();
    expect(within(cart).getByText('Subtotal')).toBeInTheDocument();

    await userEvent.click(
      within(cart).getByRole('button', { name: 'Aumentar cantidad de Doble Smash Cheddar Bacon' }),
    );

    expect(within(cart).getByText('$15.980')).toBeInTheDocument();

    const quantity = within(cart).getByRole('group', {
      name: 'Cantidad de Doble Smash Cheddar Bacon',
    });

    expect(within(quantity).getByText('2')).toBeInTheDocument();

    await userEvent.click(
      within(cart).getByRole('button', { name: 'Disminuir cantidad de Doble Smash Cheddar Bacon' }),
    );

    expect(within(cart).getByText('$7.990')).toBeInTheDocument();
  });

  it('removes a dish from the cart', async () => {
    mockFetch(catalogResponse);
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await userEvent.click(
      within(cart).getByRole('button', { name: 'Quitar Doble Smash Cheddar Bacon del carrito' }),
    );

    expect(within(cart).queryByText('Doble Smash Cheddar Bacon')).toBeNull();
    expect(within(cart).getByText('Tu carrito está vacío')).toBeInTheDocument();
  });

  it('shows the literal message of the backend when the cart mixes two restaurants', async () => {
    const fetchMock = mockFetch(
      checkoutResponder({
        created: orderRejected('El pedido debe contener productos de un mismo local'),
      }),
    );
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');
    await addProduct('Pizza Napolitana Da Luigi');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));

    await waitFor(() =>
      expect(within(cart).getByRole('alert')).toHaveTextContent(
        'El pedido debe contener productos de un mismo local',
      ),
    );

    const orderCall = fetchMock.calls.find(
      (call) => call.method === 'POST' && call.url === '/api/orders',
    );

    expect(orderCall?.method).toBe('POST');
    expect(orderCall?.body).toEqual({
      address: 'Av. Pedro de Valdivia 1234',
      payment_method: 'Tarjeta',
      latitude: -33.45,
      longitude: -70.66,
      items: [
        { product_id: 10, quantity: 1 },
        { product_id: 11, quantity: 1 },
      ],
    });
  });

  it('shows the literal message of the backend when the cart is empty', async () => {
    const fetchMock = mockFetch(catalogResponse);
    renderApp('/');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));

    await waitFor(() =>
      expect(within(cart).getByRole('alert')).toHaveTextContent(
        'El pedido debe contener al menos un producto',
      ),
    );
    expect(fetchMock.calls.some((call) => call.url.startsWith('/api/orders'))).toBe(false);
  });

  it('sends the address with the place found for it', async () => {
    const fetchMock = mockFetch(checkoutResponder());
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');
    await addProduct('Papas Rústicas Trufadas');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));

    await waitFor(() =>
      expect(fetchMock.calls.some((call) => call.url === '/api/orders')).toBe(true),
    );

    const orderCall = fetchMock.calls.find(
      (call) => call.method === 'POST' && call.url === '/api/orders',
    );

    expect(orderCall?.body).toEqual({
      address: 'Av. Pedro de Valdivia 1234',
      payment_method: 'Tarjeta',
      latitude: -33.45,
      longitude: -70.66,
      items: [
        { product_id: 10, quantity: 1 },
        { product_id: 12, quantity: 1 },
      ],
    });
  });

  it('shows the total of the backend after the order is created, not the local subtotal', async () => {
    mockFetch(checkoutResponder());
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');
    await addProduct('Papas Rústicas Trufadas');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    expect(within(cart).getByText('$11.480')).toBeInTheDocument();

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));

    await waitFor(() => expect(within(cart).getByText('$13.980')).toBeInTheDocument());
    expect(within(cart).queryByText('$11.480')).toBeNull();
  });

  it('shows the code the backend answers with and the way to the orders of the customer', async () => {
    mockFetch(checkoutResponder());
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));

    await waitFor(() => expect(within(cart).getByText('#FD-42')).toBeInTheDocument());
    expect(within(cart).getByRole('link', { name: 'Ir a pagar mi pedido' })).toHaveAttribute(
      'href',
      expect.stringMatching(/^\/pedidos\/.+/),
    );
    expect(within(cart).getByRole('link', { name: 'Ver mis pedidos' })).toHaveAttribute(
      'href',
      '/pedidos',
    );
  });

  it('does not invent a code when the detail of the order cannot be read', async () => {
    mockFetch(
      checkoutResponder({
        detail: jsonResponse(
          { status: 403, error: 'FORBIDDEN', message: 'No puedes consultar este pedido' },
          403,
        ),
      }),
    );
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));

    await waitFor(() =>
      expect(within(cart).getByText('No puedes consultar este pedido')).toBeInTheDocument(),
    );
    expect(within(cart).queryByText('#FD-42')).toBeNull();
    expect(
      within(cart).getByText('Identificador: 00000000-0000-0000-0000-00000000002a'),
    ).toBeInTheDocument();
  });
  it('starts another order after the first one (X02)', async () => {
    mockFetch(checkoutResponder());
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));
    await waitFor(() => expect(within(cart).getByText('Pedido creado')).toBeInTheDocument());

    await addProduct('Papas Rústicas Trufadas');

    expect(within(cart).queryByText('Pedido creado')).toBeNull();
    expect(within(cart).getByText('Papas Rústicas Trufadas')).toBeInTheDocument();
    expect(within(cart).getByRole('button', { name: 'Confirmar pedido' })).toBeInTheDocument();
  });

  it('offers a button to start another order (X02)', async () => {
    mockFetch(checkoutResponder());
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));
    await userEvent.click(await within(cart).findByRole('button', { name: 'Hacer otro pedido' }));

    expect(within(cart).getByText('Tu carrito está vacío')).toBeInTheDocument();
  });

  it('clears the error once the address is searched (X03)', async () => {
    mockFetch(checkoutResponder());
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await userEvent.type(within(cart).getByLabelText('Dirección de entrega'), 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));
    expect(await within(cart).findByText(/Busca la dirección y confirma/)).toBeInTheDocument();

    await userEvent.click(within(cart).getByRole('button', { name: 'Buscar dirección' }));

    await waitFor(() => expect(within(cart).queryByText(/Busca la dirección y confirma/)).toBeNull());
  });

  it('shows a new price before creating the order (N01)', async () => {
    let total = 10490;
    const fetchMock = mockFetch(checkoutResponder({ quote: () => quoteAnswer(total) }));
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await screen.findByRole('region', { name: 'Cotización del envío' });

    total = 10590;
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));

    expect(await within(cart).findByText('El local cambió el precio de tu pedido.')).toBeInTheDocument();
    expect(
      fetchMock.calls.some((call) => call.method === 'POST' && call.url === '/api/orders'),
    ).toBe(false);

    await userEvent.click(
      within(cart).getByRole('button', { name: 'Confirmar con el precio nuevo' }),
    );

    await waitFor(() =>
      expect(
        fetchMock.calls.some((call) => call.method === 'POST' && call.url === '/api/orders'),
      ).toBe(true),
    );
  });

  const orderSent = (calls: RecordedCall[]) =>
    calls.some((call) => call.method === 'POST' && call.url === '/api/orders');

  it('asks to confirm the total when no quote was on screen', async () => {
    let failing = true;
    const fetchMock = mockFetch(
      checkoutResponder({
        quote: () =>
          failing
            ? jsonResponse({ status: 500, message: 'Sin cotización' }, 500)
            : quoteAnswer(),
      }),
    );
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    expect(await within(cart).findByText('Sin cotización')).toBeInTheDocument();

    failing = false;
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));

    expect(await within(cart).findByText('Revisa el total antes de confirmar.')).toBeInTheDocument();
    expect(orderSent(fetchMock.calls)).toBe(false);

    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar este total' }));

    await waitFor(() => expect(orderSent(fetchMock.calls)).toBe(true));
  });

  it('forgets the pending new price when the dishes change', async () => {
    let total = 10490;
    mockFetch(checkoutResponder({ quote: () => quoteAnswer(total) }));
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await screen.findByRole('region', { name: 'Cotización del envío' });

    total = 10590;
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));
    await within(cart).findByText('El local cambió el precio de tu pedido.');

    await addProduct('Papas Rústicas Trufadas');

    expect(within(cart).queryByText('El local cambió el precio de tu pedido.')).toBeNull();
  });

  it('does not show the address of the previous user', async () => {
    window.localStorage.setItem(
      'flashdrop.lastAddress.v1.42',
      JSON.stringify({ address: 'Calle Privada 1', coordinates: { latitude: -33.4, longitude: -70.6 } }),
    );
    mockFetch(checkoutResponder());
    renderApp('/');

    const address = () => screen.getByLabelText('Dirección de entrega');
    expect(await screen.findByLabelText('Dirección de entrega')).toHaveValue('Calle Privada 1');

    act(() => {
      const { session } = sessionStore.getSnapshot();
      sessionStore.setSession({ ...session!, userId: '99' });
    });

    expect(address()).toHaveValue('');
  });

  it('matches sold-out dishes by their whole name', () => {
    const dish = (productId: number, name: string) => ({
      productId,
      name,
      price: 1000,
      quantity: 1,
      restaurantId: 1,
      image: null,
    });
    const items = [dish(1, 'Pizza'), dish(2, 'Pizza Napolitana'), dish(3, 'Arroz, pollo y papas')];
    const names = (message: string) => soldOutItems(message, items).map((item) => item.name);

    expect(names('Ya no está disponible: Pizza Napolitana')).toEqual(['Pizza Napolitana']);
    expect(names('Ya no están disponibles: Arroz, pollo y papas, Pizza')).toEqual([
      'Pizza',
      'Arroz, pollo y papas',
    ]);
  });

  it('keeps the cart after a reload (N03)', async () => {
    mockFetch(catalogResponse);
    const first = renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');
    first.unmount();

    renderApp('/');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    expect(within(cart).getByText('Doble Smash Cheddar Bacon')).toBeInTheDocument();
  });

  it('remembers the last address and lets the customer type another (M02)', async () => {
    mockFetch(checkoutResponder());
    const first = renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    let cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));
    await waitFor(() => expect(within(cart).getByText('Pedido creado')).toBeInTheDocument());
    first.unmount();

    renderApp('/');
    cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    expect(within(cart).getByLabelText('Dirección de entrega')).toHaveValue(
      'Av. Pedro de Valdivia 1234',
    );
    expect(within(cart).getByText('Usamos la dirección de tu último pedido.')).toBeInTheDocument();

    await userEvent.click(within(cart).getByRole('button', { name: '✕ Usar otra dirección' }));

    expect(within(cart).getByLabelText('Dirección de entrega')).toHaveValue('');
  });

  it('names a sold-out dish and offers to remove it (M10)', async () => {
    mockFetch(
      checkoutResponder({
        created: jsonResponse(
          { status: 404, error: 'NOT_FOUND', message: 'Ya no está disponible: Doble Smash Cheddar Bacon' },
          404,
        ),
      }),
    );
    renderApp('/');

    await addProduct('Doble Smash Cheddar Bacon');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    await confirmAddress(cart, 'Av. Pedro de Valdivia 1234');
    await userEvent.click(within(cart).getByRole('button', { name: 'Confirmar pedido' }));

    await userEvent.click(
      await within(cart).findByRole('button', { name: 'Quitar Doble Smash Cheddar Bacon (agotado)' }),
    );

    await waitFor(() => expect(within(cart).getByText('Tu carrito está vacío')).toBeInTheDocument());
  });

  it('says the local closed before the customer confirms (M11)', async () => {
    mockFetch((call) => {
      if (new URL(call.url, 'http://flashdrop.test').pathname === '/catalog/restaurants') {
        return jsonResponse(RESTAURANTS.map((r) => (r.id === 1 ? { ...r, open: false } : r)));
      }

      return catalogResponse(call);
    });
    // The cart was filled while the local was open; now it closed.
    const dish = PRODUCTS[0]!;
    window.localStorage.setItem(
      'flashdrop.cart.v1.42',
      JSON.stringify({
        savedAt: Date.now(),
        items: [{ productId: dish.id, name: dish.name, price: dish.price, quantity: 1, restaurantId: dish.restaurantId, image: null }],
      }),
    );
    renderApp('/');

    const cart = screen.getByRole('complementary', { name: 'Mi Carrito' });

    expect(await within(cart).findByText(/El local está cerrado en este momento/)).toBeInTheDocument();
  });
});
