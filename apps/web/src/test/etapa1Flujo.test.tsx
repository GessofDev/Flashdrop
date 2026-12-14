import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { sessionStore } from '@/session';

import { COURIER_ROUTES, courierMockState, courierResponse } from './support/courierMock';
import { jsonResponse, mockFetch } from './support/fetchMock';
import type { RecordedCall } from './support/fetchMock';
import { ORDER_DETAIL, ORDER_ID, orderDetailResponse, orderListResponse } from './support/ordersMock';
import { renderApp, signIn } from './support/renderApp';

/**
 * Flow of an order (QA W1–W4): the texts here are the ones the real server
 * sends (`Asignado`, `Cancelado`, `Rechazado`, simulated payment).
 */
describe('courier routes with the status the server sends', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ roles: ['REPARTIDOR'], activeRole: 'REPARTIDOR' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('offers pickup and release on an "Asignado" route', async () => {
    const state = courierMockState();
    mockFetch((call: RecordedCall) => courierResponse(call, state));
    renderApp('/repartidor');

    const card = await screen.findByRole('article', { name: /Ruta FD-50/i });

    expect(within(card).getByRole('button', { name: 'Confirmar retiro' })).toBeInTheDocument();
    expect(within(card).getByRole('button', { name: 'Liberar pedido' })).toBeInTheDocument();
  });

  it('does not list cancelled or rejected routes as active, but keeps pending ones', async () => {
    const state = courierMockState();
    state.routes = [
      ...COURIER_ROUTES,
      { ...COURIER_ROUTES[0], id: 1, orderId: 11, code: 'FD-11', status: 'Cancelado' },
      { ...COURIER_ROUTES[0], id: 2, orderId: 12, code: 'FD-12', status: 'Rechazado' },
      { ...COURIER_ROUTES[0], id: 3, orderId: 13, code: 'FD-13', status: 'Pendiente' },
    ];
    mockFetch((call: RecordedCall) => courierResponse(call, state));
    renderApp('/repartidor');

    expect(await screen.findByText('Rutas activas: 2')).toBeInTheDocument();
    expect(screen.queryByRole('article', { name: /Ruta FD-11/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('article', { name: /Ruta FD-12/i })).not.toBeInTheDocument();
    expect(screen.getByRole('article', { name: /Ruta FD-13/i })).toBeInTheDocument();
  });
});

describe('simulated payment of the customer', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ activeRole: 'CLIENTE' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function paymentMock(state: { paid: boolean }, paymentUrl = 'fake://flashdrop-pay/tx-77') {
    return mockFetch((call: RecordedCall) => {
      const { pathname } = new URL(call.url, 'http://flashdrop.test');

      if (pathname === '/api/payments/fake/tx-77/resolve') {
        state.paid = true;
        return jsonResponse({ success: true, message: 'ok', data: null });
      }

      if (pathname.endsWith('/payments')) {
        return jsonResponse({
          success: true,
          message: 'Pago consultado',
          data: state.paid
            ? {
                orderStatus: 'Nuevo pedido',
                paymentStatus: 'APROBADO',
                paymentId: 5,
                paymentUrl: null,
                paymentExpiresAt: null,
              }
            : {
                orderStatus: 'Pendiente de pago',
                paymentStatus: 'PENDIENTE',
                paymentId: 5,
                paymentUrl,
                paymentExpiresAt: '2099-12-31T22:15:00Z',
              },
        });
      }

      if (pathname.startsWith('/api/orders/')) {
        return orderDetailResponse({
          ...ORDER_DETAIL,
          status: state.paid ? 'Nuevo pedido' : 'Pendiente de pago',
        });
      }

      return orderListResponse();
    });
  }

  it('approves the simulated payment and reloads the state', async () => {
    const fetchMock = paymentMock({ paid: false });
    renderApp(`/pedidos/${ORDER_ID}`);

    const panel = await screen.findByRole('region', { name: 'Pago del pedido' });
    await userEvent.click(await within(panel).findByRole('button', { name: 'Aprobar pago' }));

    await waitFor(() => {
      const call = fetchMock.calls.find(
        (item) => item.method === 'POST' && item.url === '/api/payments/fake/tx-77/resolve',
      );

      expect(call?.body).toEqual({ outcome: 'APPROVED' });
    });

    expect(await within(panel).findByText('Pago aprobado')).toBeInTheDocument();
    expect(within(panel).queryByRole('button', { name: 'Aprobar pago' })).not.toBeInTheDocument();
  });

  it('can reject the simulated payment', async () => {
    const fetchMock = paymentMock({ paid: false });
    renderApp(`/pedidos/${ORDER_ID}`);

    const panel = await screen.findByRole('region', { name: 'Pago del pedido' });
    await userEvent.click(await within(panel).findByRole('button', { name: 'Rechazar pago' }));

    await waitFor(() => {
      const call = fetchMock.calls.find((item) => item.url.endsWith('/resolve'));

      expect(call?.body).toEqual({ outcome: 'REJECTED' });
    });
  });

  it('shows a notice instead of the payment buttons once the deadline passed', async () => {
    mockFetch((call: RecordedCall) => {
      const { pathname } = new URL(call.url, 'http://flashdrop.test');

      if (pathname.endsWith('/payments')) {
        return jsonResponse({
          success: true,
          message: 'Pago consultado',
          data: {
            orderStatus: 'Pendiente de pago',
            paymentStatus: 'PENDIENTE',
            paymentId: 5,
            paymentUrl: 'fake://flashdrop-pay/tx-77',
            paymentExpiresAt: '2020-01-01T00:00:00Z',
          },
        });
      }

      if (pathname.startsWith('/api/orders/')) {
        return orderDetailResponse({ ...ORDER_DETAIL, status: 'Pendiente de pago' });
      }

      return orderListResponse();
    });
    renderApp(`/pedidos/${ORDER_ID}`);

    const panel = await screen.findByRole('region', { name: 'Pago del pedido' });

    expect(await within(panel).findByText('El plazo para pagar venció.')).toBeInTheDocument();
    expect(within(panel).queryByRole('button', { name: 'Aprobar pago' })).not.toBeInTheDocument();
    expect(within(panel).queryByRole('button', { name: 'Rechazar pago' })).not.toBeInTheDocument();
  });

  it('shows the message of the backend and reads the order again when the approval is refused', async () => {
    let paymentReads = 0;
    const fetchMock = mockFetch((call: RecordedCall) => {
      const { pathname } = new URL(call.url, 'http://flashdrop.test');

      if (pathname === '/api/payments/fake/tx-77/resolve') {
        return jsonResponse(
          {
            status: 400,
            error: 'BAD_REQUEST',
            message: 'El plazo para pagar este pedido ya venció',
          },
          400,
        );
      }

      if (pathname.endsWith('/payments')) {
        paymentReads += 1;

        return jsonResponse({
          success: true,
          message: 'Pago consultado',
          data: {
            orderStatus: 'Pendiente de pago',
            paymentStatus: 'PENDIENTE',
            paymentId: 5,
            paymentUrl: 'fake://flashdrop-pay/tx-77',
            paymentExpiresAt: '2099-12-31T22:15:00Z',
          },
        });
      }

      if (pathname.startsWith('/api/orders/')) {
        return orderDetailResponse({ ...ORDER_DETAIL, status: 'Pendiente de pago' });
      }

      return orderListResponse();
    });
    renderApp(`/pedidos/${ORDER_ID}`);

    const panel = await screen.findByRole('region', { name: 'Pago del pedido' });

    await userEvent.click(await within(panel).findByRole('button', { name: 'Aprobar pago' }));

    expect(await screen.findByText('El plazo para pagar este pedido ya venció')).toBeInTheDocument();
    await waitFor(() => expect(paymentReads).toBeGreaterThan(1));
    expect(fetchMock.calls.some((call) => call.url.endsWith('/resolve'))).toBe(true);
  });

  it.each(['fake://', 'fake:///'])('offers no simulated payment for the empty url %s', async (emptyUrl) => {
    paymentMock({ paid: false }, emptyUrl);
    renderApp(`/pedidos/${ORDER_ID}`);

    const panel = await screen.findByRole('region', { name: 'Pago del pedido' });

    expect(within(panel).queryByRole('button', { name: 'Aprobar pago' })).not.toBeInTheDocument();
    expect(within(panel).queryByRole('button', { name: 'Rechazar pago' })).not.toBeInTheDocument();
  });
});
