import { act, render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';

import { ApiError } from '@/api/ApiError';
import { NETWORK_ERROR_MESSAGE } from '@/api/client';
import { readErrorMessage, unwrapNestedMessage } from '@/api/errorBody';
import { ApiErrorNotice } from '@/components/errors/ApiErrorNotice';
import { newestRoutesFirst } from '@/lib/courierStatus';
import { formatElapsed } from '@/lib/elapsed';
import { formatDistanceKm } from '@/lib/format';

/** QA de casos de borde de la web: mensajes, orden y formatos. */
describe('edge-case QA messages', () => {
  it('shows only the inner message of a body forwarded as a message (N07)', () => {
    const forwarded = JSON.stringify({
      status: 409,
      error: 'CONFLICT',
      message: 'Ya tienes pedidos en ruta. Termina tu ruta antes de tomar más pedidos',
    });

    expect(readErrorMessage({ status: 409, message: forwarded })).toBe(
      'Ya tienes pedidos en ruta. Termina tu ruta antes de tomar más pedidos',
    );
    expect(unwrapNestedMessage(`409 CONFLICT: ${forwarded}`)).toBe(
      'Ya tienes pedidos en ruta. Termina tu ruta antes de tomar más pedidos',
    );
    expect(unwrapNestedMessage('Precio: {no es JSON}')).toBe('Precio: {no es JSON}');
  });

  it('hides "No hay conexión" once the connection comes back (N11)', () => {
    const error = new ApiError(NETWORK_ERROR_MESSAGE, { status: 0, kind: 'network' });
    render(<ApiErrorNotice error={error} />);

    expect(screen.getByText(NETWORK_ERROR_MESSAGE)).toBeInTheDocument();
    expect(NETWORK_ERROR_MESSAGE).not.toMatch(/backend/);

    act(() => {
      window.dispatchEvent(new Event('online'));
    });

    expect(screen.queryByText(NETWORK_ERROR_MESSAGE)).toBeNull();
  });

  it('puts the newest deliveries first (N06)', () => {
    const routes = [
      { id: 1, createdAt: '2026-10-29T10:00:00Z' },
      { id: 2, createdAt: '2026-12-17T15:00:00Z' },
      { id: 3, createdAt: 'sin fecha' },
      { id: 4, createdAt: '2026-11-16T10:00:00Z' },
    ];

    expect(newestRoutesFirst(routes).map((route) => route.id)).toEqual([2, 4, 1, 3]);
  });

  it('says days instead of thousands of hours in the kitchen (N17)', () => {
    const hour = 60 * 60 * 1000;

    expect(formatElapsed(2679 * hour)).toBe('hace 111 días');
    expect(formatElapsed(30 * hour)).toBe('hace 1 día');
    expect(formatElapsed(2 * hour + 61_000)).toBe('2:01:01');
  });

  it('writes the distance the Chilean way (X09)', () => {
    expect(formatDistanceKm(1.4)).toBe('1,4 km');
    expect(formatDistanceKm(1.11)).toBe('1,1 km');
  });
});
