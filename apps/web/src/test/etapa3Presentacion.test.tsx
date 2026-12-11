import { screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { sessionStore } from '@/session';

import { jsonResponse, mockFetch } from './support/fetchMock';
import type { RecordedCall } from './support/fetchMock';
import { kitchenMockState, kitchenResponse } from './support/kitchenMock';
import { renderApp, signIn } from './support/renderApp';

describe('web presentation (W9)', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('lists only the closed orders of the store in the dispatch history', async () => {
    signIn({ activeRole: 'RESTAURANTE' });
    const state = kitchenMockState();
    state.orders = [
      ...state.orders,
      {
        ...(state.orders[0] as object),
        id: 'closed-1',
        code: 'FD-90',
        status: 'Rechazado',
      },
    ];
    mockFetch((call: RecordedCall) => kitchenResponse(call, state));
    renderApp('/tienda/despachos');

    const list = await screen.findByRole('list', { name: 'Pedidos despachados' });

    expect(within(list).getByText('#FD-90')).toBeInTheDocument();
    expect(within(list).getByText('Rechazado')).toBeInTheDocument();
    expect(within(list).queryByText('#FD-46')).toBeNull();
  });

  it('shows a clean not-found page without internal mockup text', async () => {
    signIn({ activeRole: 'CLIENTE' });
    mockFetch(() => jsonResponse({ success: true, message: 'ok', data: [] }));
    renderApp('/no-existe-esta-pagina');

    expect(await screen.findByRole('heading', { name: 'Página no encontrada' })).toBeInTheDocument();
    expect(screen.queryByText(/Maqueta de origen/)).toBeNull();
  });
});
