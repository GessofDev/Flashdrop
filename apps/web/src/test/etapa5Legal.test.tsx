import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';

import { sessionStore } from '@/session';

import { renderApp } from './support/renderApp';

describe('public legal pages (W14)', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
  });

  it('opens the terms without a session', async () => {
    renderApp('/terminos');

    expect(await screen.findByRole('heading', { name: 'Términos y Condiciones' })).toBeInTheDocument();
  });

  it('opens the privacy policy without a session', async () => {
    renderApp('/privacidad');

    expect(await screen.findByRole('heading', { name: 'Política de Privacidad' })).toBeInTheDocument();
  });

  it('links the login page to the legal pages and shows the partner option as coming soon', async () => {
    renderApp('/login');

    expect(await screen.findByRole('link', { name: 'Términos y Condiciones' })).toHaveAttribute(
      'href',
      '/terminos',
    );
    expect(screen.getByRole('link', { name: 'Política de Privacidad' })).toHaveAttribute(
      'href',
      '/privacidad',
    );
    expect(screen.getByText(/Postula como Partner/)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Postula como Partner/ })).toBeNull();

    await userEvent.click(screen.getByRole('link', { name: 'Términos y Condiciones' }));

    expect(await screen.findByRole('heading', { name: 'Términos y Condiciones' })).toBeInTheDocument();
  });
});
