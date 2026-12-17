import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { sessionStore } from '@/session';

import { jsonResponse, mockFetch } from './support/fetchMock';
import type { RecordedCall } from './support/fetchMock';
import { kitchenMockState, kitchenResponse } from './support/kitchenMock';
import { ORDER_DETAIL, ORDER_ID, orderDetailResponse, orderListResponse } from './support/ordersMock';
import { renderApp, signIn } from './support/renderApp';

describe('store rejects an order (W5)', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ activeRole: 'RESTAURANTE' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('rejects a new order with the reason, and the order leaves the board', async () => {
    const state = kitchenMockState();
    const fetchMock = mockFetch((call: RecordedCall) => kitchenResponse(call, state));
    renderApp('/tienda/kds');

    const column = await screen.findByRole('region', { name: 'Columna POR ACEPTAR' });
    await userEvent.click(await within(column).findByRole('button', { name: /Rechazar pedido FD-46/ }));

    const dialog = await screen.findByRole('dialog', { name: /Rechazar pedido FD-46/ });
    await userEvent.selectOptions(within(dialog).getByLabelText('Motivo del rechazo'), 'SIN_STOCK');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Confirmar rechazo' }));

    await waitFor(() => {
      const call = fetchMock.calls.find(
        (item) => item.method === 'PUT' && item.url.endsWith('/status'),
      );

      expect(call?.body).toEqual({ status: 'Rechazado', reasonCode: 'SIN_STOCK' });
    });

    await waitFor(() => expect(screen.queryByText('#FD-46')).toBeNull());
  });

  it('requires a detail when the reason is "Otro"', async () => {
    mockFetch((call: RecordedCall) => kitchenResponse(call, kitchenMockState()));
    renderApp('/tienda/kds');

    const column = await screen.findByRole('region', { name: 'Columna POR ACEPTAR' });
    await userEvent.click(await within(column).findByRole('button', { name: /Rechazar pedido FD-46/ }));

    const dialog = await screen.findByRole('dialog', { name: /Rechazar pedido FD-46/ });
    await userEvent.selectOptions(within(dialog).getByLabelText('Motivo del rechazo'), 'OTRO');

    expect(within(dialog).getByRole('button', { name: 'Confirmar rechazo' })).toBeDisabled();

    await userEvent.type(within(dialog).getByLabelText('Detalle del motivo'), 'Se rompió la plancha');

    expect(within(dialog).getByRole('button', { name: 'Confirmar rechazo' })).toBeEnabled();
  });

  async function openRejectDialog(state: ReturnType<typeof kitchenMockState>, failing = false) {
    const fetchMock = mockFetch((call: RecordedCall) => {
      if (failing && call.method === 'PUT' && call.url.endsWith('/status')) {
        return jsonResponse({ status: 409, error: 'CONFLICT', message: 'No se pudo rechazar' }, 409);
      }

      return kitchenResponse(call, state);
    });
    renderApp('/tienda/kds');

    const column = await screen.findByRole('region', { name: 'Columna POR ACEPTAR' });
    await userEvent.click(await within(column).findByRole('button', { name: /Rechazar pedido FD-46/ }));

    return { fetchMock, dialog: await screen.findByRole('dialog', { name: /Rechazar pedido FD-46/ }) };
  }

  it('closes the reject dialog with Escape', async () => {
    await openRejectDialog(kitchenMockState());

    await userEvent.keyboard('{Escape}');

    expect(screen.queryByRole('dialog', { name: /Rechazar pedido FD-46/ })).toBeNull();
  });

  it('closes the reject dialog on a click outside, but not on a click inside', async () => {
    const { dialog } = await openRejectDialog(kitchenMockState());

    await userEvent.click(within(dialog).getByText(/El cliente verá que el pedido fue rechazado/));
    expect(screen.getByRole('dialog', { name: /Rechazar pedido FD-46/ })).toBeInTheDocument();

    await userEvent.click(dialog);
    expect(screen.queryByRole('dialog', { name: /Rechazar pedido FD-46/ })).toBeNull();
  });

  it('keeps the dialog and the text of "Otro" when the rejection fails', async () => {
    const { dialog } = await openRejectDialog(kitchenMockState(), true);
    await userEvent.selectOptions(within(dialog).getByLabelText('Motivo del rechazo'), 'OTRO');
    await userEvent.type(within(dialog).getByLabelText('Detalle del motivo'), 'Se rompió la plancha');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Confirmar rechazo' }));

    expect(await within(dialog).findByText(/No se pudo rechazar/)).toBeInTheDocument();
    expect(screen.getByRole('dialog', { name: /Rechazar pedido FD-46/ })).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Detalle del motivo')).toHaveValue('Se rompió la plancha');
    expect(within(dialog).getByLabelText('Motivo del rechazo')).toHaveValue('OTRO');
  });

  it('does not offer rejecting an order already in the kitchen', async () => {
    mockFetch((call: RecordedCall) => kitchenResponse(call, kitchenMockState()));
    renderApp('/tienda/kds');

    const column = await screen.findByRole('region', { name: 'Columna EN COCINA' });
    await within(column).findByText('#FD-42');

    expect(within(column).queryByRole('button', { name: /Rechazar pedido/ })).toBeNull();
  });
});

describe('customer cancels an order (W6) and closed orders (W7)', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ activeRole: 'CLIENTE' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function trackingMock(status: string) {
    return mockFetch((call: RecordedCall) => {
      const { pathname } = new URL(call.url, 'http://flashdrop.test');

      if (call.method === 'PUT' && pathname.endsWith('/status')) {
        return jsonResponse({ success: true, message: 'ok', data: null });
      }

      if (pathname.startsWith('/api/delivery/')) {
        return jsonResponse({ status: 404, error: 'NOT_FOUND', message: 'Sin ubicación' }, 404);
      }

      if (pathname.endsWith('/payments')) {
        return jsonResponse({
          success: true,
          message: 'ok',
          data: {
            orderStatus: status,
            paymentStatus: null,
            paymentId: null,
            paymentUrl: null,
            paymentExpiresAt: null,
          },
        });
      }

      if (pathname.startsWith('/api/orders/')) {
        return orderDetailResponse({
          ...ORDER_DETAIL,
          status,
          route: { ...ORDER_DETAIL.route, id: 5 },
        });
      }

      return orderListResponse();
    });
  }

  it('cancels a new order after confirming', async () => {
    const fetchMock = trackingMock('Nuevo pedido');
    renderApp(`/pedidos/${ORDER_ID}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Cancelar pedido' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Sí, cancelar pedido' }));

    await waitFor(() => {
      const call = fetchMock.calls.find((item) => item.method === 'PUT');

      expect(call?.url).toBe(`/api/orders/${ORDER_ID}/status`);
      expect(call?.body).toEqual({ status: 'Cancelado' });
    });
  });

  it('says what happens with the money of a paid order (M05)', async () => {
    trackingMock('Nuevo pedido');
    renderApp(`/pedidos/${ORDER_ID}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Cancelar pedido' }));

    expect(
      screen.getByText('Si ya pagaste, la devolución se gestiona con soporte.'),
    ).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Sí, cancelar pedido' }));

    expect(
      await screen.findByText(/Pedido cancelado\. Si ya pagaste, la devolución se gestiona con soporte\./),
    ).toBeInTheDocument();
  });

  it('says nothing about money for an unpaid order', async () => {
    trackingMock('Pendiente de pago');
    renderApp(`/pedidos/${ORDER_ID}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Cancelar pedido' }));

    expect(screen.queryByText(/la devolución se gestiona con soporte/)).toBeNull();
  });

  it('does not offer cancelling once the kitchen is preparing', async () => {
    trackingMock('Preparando');
    renderApp(`/pedidos/${ORDER_ID}`);

    await screen.findByRole('region', { name: 'Pago del pedido' });

    expect(screen.queryByRole('button', { name: 'Cancelar pedido' })).toBeNull();
  });

  it('does not say "en vivo" for a cancelled order without cancellation date', async () => {
    trackingMock('Cancelado');
    renderApp(`/pedidos/${ORDER_ID}`);

    await screen.findByRole('region', { name: 'Pago del pedido' });

    expect(screen.queryByText('Seguimiento en vivo activo')).toBeNull();
    expect(screen.queryByLabelText('Mapa en vivo del repartidor')).toBeNull();
  });
});
