import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { sessionStore } from '@/session';

import { jsonResponse, mockFetch } from './support/fetchMock';
import { renderApp } from './support/renderApp';

/** QA de casos de borde de la web: ingreso y registro (X06, X07, M01). */
describe('sign-in and sign-up edge cases', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('shows the password on demand and hides it again (M01)', async () => {
    mockFetch(() => jsonResponse({}));
    renderApp('/login');

    const password = screen.getByLabelText('Contraseña');
    await userEvent.type(password, 'Segura1234');

    expect(password).toHaveAttribute('type', 'password');

    await userEvent.click(screen.getByRole('button', { name: 'Mostrar contraseña' }));
    expect(password).toHaveAttribute('type', 'text');

    await userEvent.click(screen.getByRole('button', { name: 'Ocultar contraseña' }));
    expect(password).toHaveAttribute('type', 'password');
  });

  it('removes "Credenciales inválidas" as soon as the person types again (X07)', async () => {
    mockFetch(() =>
      jsonResponse({ code: 'AUTH_INVALID_CREDENTIALS', message: 'Credenciales inválidas' }, 401),
    );
    renderApp('/login');

    await userEvent.type(screen.getByLabelText('Correo electrónico'), 'demo@flashdrop.cl');
    await userEvent.type(screen.getByLabelText('Contraseña'), 'Mala12345');
    await userEvent.click(screen.getByRole('button', { name: 'Iniciar Sesión en FlashDrop' }));

    await waitFor(() =>
      expect(screen.getByRole('alert')).toHaveTextContent('Credenciales inválidas'),
    );

    await userEvent.type(screen.getByLabelText('Contraseña'), '9');

    expect(screen.queryByText('Credenciales inválidas')).toBeNull();
  });

  it('marks every wrong field of the sign-up at once (X06)', async () => {
    const fetchMock = mockFetch(() => jsonResponse({}, 201));
    renderApp('/login');

    await userEvent.click(screen.getByRole('button', { name: 'Crear Cuenta' }));
    await userEvent.type(screen.getByLabelText('Correo electrónico'), 'noesuncorreo');
    await userEvent.type(screen.getByLabelText('RUT'), '11111111-2');
    await userEvent.type(screen.getByLabelText('Teléfono'), '12');
    await userEvent.type(screen.getByLabelText('Contraseña'), 'corta');
    await userEvent.click(screen.getByRole('button', { name: 'Crear Cuenta en FlashDrop' }));

    expect(screen.getByText(/Revisa el correo/)).toBeInTheDocument();
    expect(screen.getByText(/Revisa el RUT/)).toBeInTheDocument();
    expect(screen.getByText(/entre 8 y 15 dígitos/)).toBeInTheDocument();
    expect(screen.getByText(/10 caracteres o más/)).toBeInTheDocument();
    expect(screen.getByLabelText('Correo electrónico')).toHaveAttribute('aria-invalid', 'true');
    expect(fetchMock.calls).toHaveLength(0);

    await userEvent.clear(screen.getByLabelText('Correo electrónico'));
    await userEvent.type(screen.getByLabelText('Correo electrónico'), 'nuevo@flashdrop.cl');

    expect(screen.queryByText(/Revisa el correo/)).toBeNull();
    expect(screen.getByText(/Revisa el RUT/)).toBeInTheDocument();
  });
});
