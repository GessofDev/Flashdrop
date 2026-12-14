import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { ordersApi } from '@/api';
import { readErrorMessage } from '@/api/errorBody';
import { sessionStore } from '@/session';

import { CATEGORIES, PRODUCTS } from './support/catalogMock';
import { jsonResponse, mockFetch } from './support/fetchMock';
import type { RecordedCall } from './support/fetchMock';
import { kitchenMockState, kitchenResponse } from './support/kitchenMock';
import { ORDER_LIST, orderListResponse } from './support/ordersMock';
import { renderApp, signIn } from './support/renderApp';

/**
 * Screens that follow the corrections of the services (S6, S8, S12 and S15).
 *
 * `orders-service` now filters its listing by status, pages it and sorts it
 * newest first, and `catalog-service` refuses pictures above 2 MB. The web
 * asks for what it needs instead of downloading the whole history.
 */

/** Query of the first call that reads the order listing, parsed. */
function listQueryOf(calls: RecordedCall[]): URLSearchParams | null {
  const call = calls.find(
    (item) => item.url.startsWith('/api/orders?') && !item.url.startsWith('/api/orders/'),
  );

  return call === undefined ? null : new URL(call.url, 'http://flashdrop.test').searchParams;
}

describe('order listing options', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ activeRole: 'RESTAURANTE' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('sends the statuses, the page and the size the caller asked for', async () => {
    const fetchMock = mockFetch(() => orderListResponse());

    await ordersApi.listOrders('restaurant', {
      statuses: ['Entregado', 'Cancelado'],
      page: 2,
      size: 30,
    });

    const query = listQueryOf(fetchMock.calls);

    expect(query?.get('view')).toBe('restaurant');
    expect(query?.get('status')).toBe('Entregado,Cancelado');
    expect(query?.get('page')).toBe('2');
    expect(query?.get('size')).toBe('30');
  });

  it('sends nothing but the view when no option is given', async () => {
    const fetchMock = mockFetch(() => orderListResponse());

    await ordersApi.listOrders('client');

    const query = listQueryOf(fetchMock.calls);

    expect(query?.get('view')).toBe('client');
    expect(query?.has('status')).toBe(false);
    expect(query?.has('page')).toBe(false);
    expect(query?.has('size')).toBe(false);
  });

  it('starts at page 0 when only the size is given', async () => {
    const fetchMock = mockFetch(() => orderListResponse());

    await ordersApi.listOrders('restaurant', { size: 10 });

    const query = listQueryOf(fetchMock.calls);

    expect(query?.get('page')).toBe('0');
    expect(query?.get('size')).toBe('10');
  });

  it('asks the kitchen only for the active statuses', async () => {
    const fetchMock = mockFetch((call: RecordedCall) => kitchenResponse(call, kitchenMockState()));
    renderApp('/tienda/kds');

    await screen.findByRole('region', { name: 'Columna POR ACEPTAR' });

    const query = listQueryOf(fetchMock.calls);

    expect(query?.get('status')).toBe('Nuevo pedido,Preparando,Listo para retiro');
    expect(query?.has('size')).toBe(false);
  });
});

describe('dispatch history paging', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ activeRole: 'RESTAURANTE' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  /** A closed order of the store, numbered from `number`. */
  function closedOrder(number: number) {
    return {
      ...ORDER_LIST[1],
      id: `closed-${number}`,
      code: `FD-${number}`,
      status: 'Entregado',
      createdAt: `2026-10-28T${String(10 + (number % 10)).padStart(2, '0')}:00:00Z`,
    };
  }

  it('asks for the closed statuses by pages and appends the next page on demand', async () => {
    const firstPage = Array.from({ length: 30 }, (_, index) => closedOrder(100 + index));
    const secondPage = [closedOrder(200), closedOrder(201)];
    const fetchMock = mockFetch((call: RecordedCall) => {
      const { pathname, searchParams } = new URL(call.url, 'http://flashdrop.test');

      if (pathname === '/api/orders') {
        return orderListResponse(searchParams.get('page') === '0' ? firstPage : secondPage);
      }

      return kitchenResponse(call, kitchenMockState());
    });
    renderApp('/tienda/despachos');

    const list = await screen.findByRole('list', { name: 'Pedidos despachados' });

    expect(within(list).getAllByRole('article')).toHaveLength(30);

    const first = listQueryOf(fetchMock.calls);

    expect(first?.get('status')).toBe('Entregado,Cancelado,Rechazado');
    expect(first?.get('page')).toBe('0');
    expect(first?.get('size')).toBe('30');

    await userEvent.click(screen.getByRole('button', { name: 'Cargar más' }));

    await waitFor(() => expect(within(list).getAllByRole('article')).toHaveLength(32));

    const pages = fetchMock.calls
      .filter((call) => call.url.startsWith('/api/orders?'))
      .map((call) => new URL(call.url, 'http://flashdrop.test').searchParams.get('page'));

    expect(pages).toEqual(['0', '1']);
    // The second page is shorter than the size, so it was the last one.
    expect(screen.queryByRole('button', { name: 'Cargar más' })).not.toBeInTheDocument();
  });

  it('offers no "Cargar más" when the first page is not full', async () => {
    mockFetch((call: RecordedCall) => {
      const { pathname } = new URL(call.url, 'http://flashdrop.test');

      return pathname === '/api/orders'
        ? orderListResponse([closedOrder(1)])
        : kitchenResponse(call, kitchenMockState());
    });
    renderApp('/tienda/despachos');

    await screen.findByRole('list', { name: 'Pedidos despachados' });

    expect(screen.queryByRole('button', { name: 'Cargar más' })).not.toBeInTheDocument();
  });

  it('keeps the loaded orders and shows the message when a page fails', async () => {
    const firstPage = Array.from({ length: 30 }, (_, index) => closedOrder(300 + index));
    mockFetch((call: RecordedCall) => {
      const { pathname, searchParams } = new URL(call.url, 'http://flashdrop.test');

      if (pathname === '/api/orders' && searchParams.get('page') === '1') {
        return jsonResponse({ status: 400, error: 'BAD_REQUEST', message: 'Pagina invalida' }, 400);
      }

      return pathname === '/api/orders'
        ? orderListResponse(firstPage)
        : kitchenResponse(call, kitchenMockState());
    });
    renderApp('/tienda/despachos');

    const list = await screen.findByRole('list', { name: 'Pedidos despachados' });

    await userEvent.click(screen.getByRole('button', { name: 'Cargar más' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Pagina invalida');
    expect(within(list).getAllByRole('article')).toHaveLength(30);
    expect(screen.getByRole('button', { name: 'Cargar más' })).toBeEnabled();
  });
});

describe('customer order list', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ activeRole: 'CLIENTE' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('shows the orders in the order the service sent them', async () => {
    const newest = { ...ORDER_LIST[0], id: 'o-new', code: 'FD-90', createdAt: '2026-12-02T10:00:00Z' };
    const oldest = { ...ORDER_LIST[1], id: 'o-old', code: 'FD-10', createdAt: '2026-11-01T10:00:00Z' };

    mockFetch(() => orderListResponse([newest, oldest]));
    renderApp('/pedidos');

    await screen.findByText('FD-90', { exact: false });

    const codes = screen
      .getAllByText(/FD-(90|10)/)
      .map((node) => node.textContent ?? '');

    expect(codes.findIndex((text) => text.includes('FD-90'))).toBeLessThan(
      codes.findIndex((text) => text.includes('FD-10')),
    );
  });
});

describe('product photo size', () => {
  const OWNER_PRODUCTS = PRODUCTS.map((product) => ({ ...product, restaurantId: 1 }));

  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ activeRole: 'RESTAURANTE' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function catalogResponse(call: RecordedCall): Response {
    const { pathname } = new URL(call.url, 'http://flashdrop.test');

    if (pathname === '/api/catalog/my/products') {
      return jsonResponse(OWNER_PRODUCTS);
    }

    if (pathname === '/catalog/categories') {
      return jsonResponse(CATEGORIES);
    }

    return jsonResponse([]);
  }

  /** A file that reports `bytes` as its size without allocating them. */
  function pictureOf(bytes: number): File {
    const file = new File(['x'], 'plato.png', { type: 'image/png' });

    Object.defineProperty(file, 'size', { value: bytes });

    return file;
  }

  it('refuses a picture above 2 MB without sending it', async () => {
    const fetchMock = mockFetch(catalogResponse);
    renderApp('/tienda/catalogo');

    await userEvent.click(await screen.findByRole('button', { name: 'Nuevo producto' }));
    const dialog = await screen.findByRole('dialog', { name: 'Nuevo producto' });

    await userEvent.upload(
      within(dialog).getByLabelText('Imagen del producto'),
      pictureOf(2 * 1024 * 1024 + 1),
    );

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      'La foto no puede superar 2 MB.',
    );
    expect(fetchMock.calls.some((call) => call.url.includes('/products/image'))).toBe(false);
  });

  it('sends a picture of exactly 2 MB', async () => {
    const fetchMock = mockFetch((call) => {
      const { pathname } = new URL(call.url, 'http://flashdrop.test');

      return pathname === '/api/catalog/my/products/image'
        ? jsonResponse({ objectKey: 'products/a.png', url: '/catalog/images/products/a.png' }, 201)
        : catalogResponse(call);
    });
    renderApp('/tienda/catalogo');

    await userEvent.click(await screen.findByRole('button', { name: 'Nuevo producto' }));
    const dialog = await screen.findByRole('dialog', { name: 'Nuevo producto' });

    await userEvent.upload(
      within(dialog).getByLabelText('Imagen del producto'),
      pictureOf(2 * 1024 * 1024),
    );

    expect(await within(dialog).findByText('Imagen lista')).toBeInTheDocument();
    expect(fetchMock.calls.some((call) => call.url.includes('/products/image'))).toBe(true);
  });
});

describe('validation messages of the catalog', () => {
  it('shows the field label before the Spanish text the service sends', () => {
    const message = readErrorMessage({
      status: 400,
      error: 'BAD_REQUEST',
      message: 'price: debe ser mayor a 0; name: no puede estar vacío',
    });

    expect(message).toBe('Precio: debe ser mayor a 0; Nombre: no puede estar vacío');
  });
});
