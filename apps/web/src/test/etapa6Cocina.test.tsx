import { screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { sessionStore } from '@/session';

import { mockFetch } from './support/fetchMock';
import type { RecordedCall } from './support/fetchMock';
import { KITCHEN_CLOSED_ID, KITCHEN_PENDING_ID, kitchenMockState, kitchenResponse } from './support/kitchenMock';
import { renderApp, signIn } from './support/renderApp';

describe('kitchen board with a long history', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
    signIn({ activeRole: 'RESTAURANTE' });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('reads the detail only of the orders that are on the board', async () => {
    const fetchMock = mockFetch((call: RecordedCall) => kitchenResponse(call, kitchenMockState()));
    renderApp('/tienda/kds');

    await screen.findByText('#FD-46');

    const detailCalls = (): RecordedCall[] =>
      fetchMock.calls.filter((call) => /^\/api\/orders\/[^?/]+$/.test(call.url));

    // The details are asked for once the cards are on screen.
    await waitFor(() =>
      expect(detailCalls().some((call) => call.url.endsWith(KITCHEN_PENDING_ID))).toBe(true),
    );
    expect(detailCalls().some((call) => call.url.endsWith(KITCHEN_CLOSED_ID))).toBe(false);
  });
});
