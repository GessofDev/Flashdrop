import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { readErrorMessage } from '@/api/errorBody';
import { LocationError, requestBrowserLocation } from '@/lib/geolocation';
import { sessionStore } from '@/session';

import { mockFetch } from './support/fetchMock';
import { renderApp } from './support/renderApp';

describe('login keyboard order (W12)', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('goes from the email to the password with Tab, before the recovery link', async () => {
    renderApp('/login');

    await userEvent.click(await screen.findByLabelText('Correo electrónico'));
    await userEvent.tab();

    expect(screen.getByLabelText('Contraseña')).toHaveFocus();
  });
});

describe('password recovery email check (W13)', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('does not send a badly written email', async () => {
    const fetchMock = mockFetch(() => new Response('{}', { status: 200 }));
    renderApp('/recuperar-clave');

    await userEvent.type(await screen.findByLabelText('Correo electrónico'), 'correo-malo');
    await userEvent.click(screen.getByRole('button', { name: /enviar|recuperar/i }));

    expect(await screen.findByText('Revisa el correo: no parece válido.')).toBeInTheDocument();
    expect(fetchMock.calls).toHaveLength(0);
  });
});

describe('friendly error messages (W16)', () => {
  it('replaces the internal field name with its label', () => {
    expect(readErrorMessage({ message: 'price: El precio debe ser en pesos' })).toBe(
      'Precio: El precio debe ser en pesos',
    );
  });

  it('fixes every field of a message with several', () => {
    expect(readErrorMessage({ message: 'price: debe ser mayor a 0; categoryId: no puede ser nulo' })).toBe(
      'Precio: debe ser mayor a 0; Categoría: no puede ser nulo',
    );
  });

  it('drops an unknown internal prefix and leaves normal messages alone', () => {
    expect(readErrorMessage({ message: 'unitCode: Valor no válido' })).toBe('Valor no válido');
    expect(readErrorMessage({ message: 'Medio de pago no disponible: solo Tarjeta' })).toBe(
      'Medio de pago no disponible: solo Tarjeta',
    );
  });
});

describe('location on a page that is not secure (W18)', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('explains that HTTPS is needed', async () => {
    vi.stubGlobal('isSecureContext', false);

    const failure = await requestBrowserLocation().catch((cause: unknown) => cause);

    expect(failure).toBeInstanceOf(LocationError);
    expect((failure as LocationError).code).toBe('insecure');
    await waitFor(() =>
      expect((failure as LocationError).message).toBe(
        'La ubicación solo funciona con conexión segura (HTTPS).',
      ),
    );
  });
});
