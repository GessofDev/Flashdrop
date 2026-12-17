import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { sessionStore } from '@/session';

import { courierMockState, courierResponse } from './support/courierMock';
import { jsonResponse, mockFetch } from './support/fetchMock';
import type { RecordedCall } from './support/fetchMock';
import {
  ORDER_DETAIL,
  ORDER_ID,
  ORDER_LIST,
  orderDetailResponse,
  orderListResponse,
  orderPaymentResponse,
} from './support/ordersMock';
import { renderApp, signIn } from './support/renderApp';

/**
 * Screens whose data other users change: they read it again every 30 seconds,
 * without anybody touching them.
 */
const NOTICE = /No se pudo actualizar/;

const nextTurn = () => act(() => vi.advanceTimersByTimeAsync(30_000));

describe('silent refresh', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    vi.useFakeTimers({ shouldAdvanceTime: true });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  describe('tracking of an order', () => {
    function mockOrder(order: { status: string; failing: boolean }) {
      return mockFetch((call: RecordedCall) => {
        if (call.url.includes('/payments')) {
          return orderPaymentResponse();
        }

        return order.failing
          ? jsonResponse({ status: 500, message: 'Error interno' }, 500)
          : orderDetailResponse({ ...ORDER_DETAIL, status: order.status });
      });
    }

    const reads = (calls: RecordedCall[], suffix = '') =>
      calls.filter((call) => call.url === `/api/orders/${ORDER_ID}${suffix}`).length;

    beforeEach(() => signIn({ activeRole: 'CLIENTE' }));

    it('follows the status, reads the payment again and stops when the order closes', async () => {
      const order = { status: 'Preparando', failing: false };
      const fetchMock = mockOrder(order);
      renderApp(`/pedidos/${ORDER_ID}`);

      await screen.findByText('Estado del pedido');
      await waitFor(() => expect(reads(fetchMock.calls, '/payments')).toBe(1));

      order.status = 'Cancelado';
      await nextTurn();

      await waitFor(() => expect(reads(fetchMock.calls, '/payments')).toBe(2));
      expect(screen.getAllByText('Cancelado').length).toBeGreaterThan(0);

      const after = reads(fetchMock.calls);
      await act(() => vi.advanceTimersByTimeAsync(90_000));

      expect(reads(fetchMock.calls)).toBe(after);
    });

    it('keeps the order on screen when a turn fails, and recovers on the next one', async () => {
      const order = { status: 'Preparando', failing: false };
      mockOrder(order);
      renderApp(`/pedidos/${ORDER_ID}`);

      await screen.findByText('Estado del pedido');

      order.failing = true;
      await nextTurn();

      expect(await screen.findByText(NOTICE)).toBeInTheDocument();
      expect(screen.getByText('Estado del pedido')).toBeInTheDocument();

      order.failing = false;
      await nextTurn();

      await waitFor(() => expect(screen.queryByText(NOTICE)).not.toBeInTheDocument());
    });
  });

  describe('orders of the customer (QA de casos de borde, N05 and M04)', () => {
    beforeEach(() => signIn({ activeRole: 'CLIENTE' }));

    it('shows the new status of an order without a reload', async () => {
      const list = { status: 'Nuevo pedido' };
      mockFetch(() =>
        orderListResponse([{ ...ORDER_LIST[0], status: list.status }, ORDER_LIST[1]]),
      );
      renderApp('/pedidos');

      expect(await screen.findByText('FD-42', { exact: false })).toBeInTheDocument();

      list.status = 'Preparando';
      await act(() => vi.advanceTimersByTimeAsync(10_000));

      await waitFor(() => expect(screen.getAllByText('Preparando').length).toBeGreaterThan(0));
    });

    it('reads the order again as soon as the customer comes back to the tab', async () => {
      const fetchMock = mockFetch((call: RecordedCall) =>
        call.url.includes('/payments')
          ? orderPaymentResponse()
          : orderDetailResponse({ ...ORDER_DETAIL, status: 'Preparando' }),
      );
      renderApp(`/pedidos/${ORDER_ID}`);

      await screen.findByText('Estado del pedido');
      // The order is on screen once its payment was read.
      await waitFor(() =>
        expect(fetchMock.calls.some((call) => call.url.endsWith('/payments'))).toBe(true),
      );
      const before = fetchMock.calls.filter((call) => call.url === `/api/orders/${ORDER_ID}`).length;

      // jsdom is not a visible document: pretend the tab came to the front.
      Object.defineProperty(document, 'visibilityState', {
        configurable: true,
        get: () => 'visible',
      });
      act(() => {
        document.dispatchEvent(new Event('visibilitychange'));
      });
      Reflect.deleteProperty(document, 'visibilityState');

      await waitFor(() =>
        expect(
          fetchMock.calls.filter((call) => call.url === `/api/orders/${ORDER_ID}`).length,
        ).toBeGreaterThan(before),
      );
    });
  });

  describe('courier screens', () => {
    beforeEach(() => signIn({ activeRole: 'REPARTIDOR' }));

    it('brings the orders that got ready and forgets a selected one that is gone', async () => {
      const state = courierMockState();
      const all = state.availableOrders;
      state.availableOrders = [];
      mockFetch((call: RecordedCall) => courierResponse(call, state));
      renderApp('/repartidor/pedidos');

      await screen.findByText('No hay pedidos disponibles');

      state.availableOrders = all;
      await nextTurn();

      const list = await screen.findByRole('list', { name: 'Pedidos disponibles' });
      await userEvent.click(
        within(list).getByRole('checkbox', { name: 'Seleccionar pedido FD-50' }),
      );
      expect(screen.getByRole('button', { name: 'Tomar 1 pedido' })).toBeEnabled();

      state.availableOrders = [];
      await nextTurn();

      expect(await screen.findByText('No hay pedidos disponibles')).toBeInTheDocument();
      state.availableOrders = all;
      await nextTurn();

      expect(await screen.findByRole('button', { name: /Tomar 0 pedidos/ })).toBeDisabled();
    });

    it('notices a delivery that was taken away from the courier', async () => {
      const state = courierMockState();
      mockFetch((call: RecordedCall) => courierResponse(call, state));
      renderApp('/repartidor');

      const active = await screen.findByRole('region', { name: 'Rutas activas' });
      expect(within(active).getByRole('article', { name: 'Ruta FD-50' })).toBeInTheDocument();

      state.routes = [];
      await nextTurn();

      expect(await screen.findByText('No tienes rutas activas')).toBeInTheDocument();
    });
  });
});
