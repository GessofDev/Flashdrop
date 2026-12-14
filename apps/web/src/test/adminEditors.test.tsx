import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { sessionStore } from '@/session';

import { jsonResponse, mockFetch } from './support/fetchMock';
import type { RecordedCall } from './support/fetchMock';
import { renderApp, signIn } from './support/renderApp';

interface Options {
  failTariffOnce?: boolean;
  failPolicy?: boolean;
  rejectTariff?: string;
}

function responder(options: Options = {}) {
  let tariffFailures = options.failTariffOnce === true ? 1 : 0;
  const ok = (data: unknown) => jsonResponse({ success: true, message: 'OK', data });
  const fail = (message: string, status: number) => jsonResponse({ status, message }, status);

  return (call: RecordedCall): Response => {
    const { pathname } = new URL(call.url, 'http://flashdrop.test');

    if (pathname === '/api/catalog/admin/restaurants') {
      const base = { address: null, acceptingOrders: false, open: false, latitude: null, longitude: null };
      return jsonResponse([
        { ...base, id: 1, name: 'Con dueño', ownerUserId: 10 },
        { ...base, id: 2, name: 'Sin dueño', ownerUserId: null },
      ]);
    }

    if (pathname === '/api/admin/delivery-tariff') {
      if (call.method === 'PUT') {
        return options.rejectTariff !== undefined ? fail(options.rejectTariff, 400) : ok(call.body);
      }
      if (tariffFailures > 0) {
        tariffFailures -= 1;
        return fail('No se pudo leer la tarifa', 500);
      }
      return ok({ dimensionRanges: [], distanceRanges: [] });
    }

    if (pathname === '/api/admin/order-policy') {
      if (call.method === 'PUT') return ok(call.body);
      if (options.failPolicy === true) return fail('No se pudieron leer los plazos', 500);
      return ok({
        paymentExpirationMinutes: 15,
        customerCancelWindowMinutes: 10,
        courierWaitMinutes: 20,
        storeResponseMinutes: 7,
      });
    }

    return fail('No encontrado', 404);
  };
}

async function openAdmin(options?: Options) {
  signIn({ roles: ['CLIENTE', 'RESTAURANTE', 'REPARTIDOR'], activeRole: 'CLIENTE' });
  const fetchMock = mockFetch(responder(options));
  renderApp('/admin');
  const tariff = await screen.findByRole('region', { name: 'Tarifa de despacho' });
  const policy = screen.getByRole('region', { name: 'Política de plazos' });
  return { fetchMock, tariff, policy };
}

const puts = (calls: RecordedCall[]) => calls.filter((call) => call.method === 'PUT');

describe('administration editors', () => {
  beforeEach(() => {
    sessionStore.reset();
    window.sessionStorage.clear();
    window.localStorage.clear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('creates both tariff tables from an empty tariff', async () => {
    const { fetchMock, tariff } = await openAdmin();
    const view = within(tariff);

    await userEvent.click(await view.findByRole('button', { name: 'Agregar tramo por dimensión' }));
    await userEvent.type(view.getByLabelText('Dimensión máxima 1'), '4');
    await userEvent.type(view.getByLabelText('Precio dimensión 1'), '1000');
    await userEvent.click(view.getByRole('button', { name: 'Agregar tramo por dimensión' }));
    expect(view.getByLabelText('Dimensión mínima 2')).toHaveValue(5);
    await userEvent.selectOptions(view.getByLabelText('Vehículo tramo 2'), 'AUTO');
    await userEvent.type(view.getByLabelText('Precio dimensión 2'), '2000');

    await userEvent.click(view.getByRole('button', { name: 'Agregar tramo por distancia' }));
    await userEvent.type(view.getByLabelText('Precio distancia 1'), '500');
    await userEvent.click(view.getByRole('button', { name: 'Guardar tarifa' }));

    expect(await view.findByRole('status')).toHaveTextContent('Tarifa de despacho actualizada.');
    expect(puts(fetchMock.calls)[0]?.body).toEqual({
      dimensionRanges: [
        { minDimension: 0, maxDimension: 4, vehicle: 'MOTO', price: 1000 },
        { minDimension: 5, maxDimension: null, vehicle: 'AUTO', price: 2000 },
      ],
      distanceRanges: [{ minKm: 0, maxKm: null, price: 500 }],
    });
  });

  it('offers the vehicles of the tariff and sends the bicycle as the service names it', async () => {
    const { fetchMock, tariff } = await openAdmin();
    const view = within(tariff);

    await userEvent.click(await view.findByRole('button', { name: 'Agregar tramo por dimensión' }));
    const select = view.getByLabelText('Vehículo tramo 1');

    expect(within(select).getAllByRole('option').map((o) => o.textContent)).toEqual([
      'Moto',
      'Bicicleta',
      'Auto',
    ]);

    await userEvent.selectOptions(select, 'Bicicleta');
    await userEvent.type(view.getByLabelText('Precio dimensión 1'), '1000');
    await userEvent.click(view.getByRole('button', { name: 'Guardar tarifa' }));

    await view.findByRole('status');
    expect(puts(fetchMock.calls)[0]?.body).toMatchObject({
      dimensionRanges: [{ vehicle: 'BICI' }],
    });
  });

  it('removes a row and does not send a range without price', async () => {
    const { fetchMock, tariff } = await openAdmin();
    const view = within(tariff);

    await userEvent.click(await view.findByRole('button', { name: 'Agregar tramo por distancia' }));
    await userEvent.click(view.getByRole('button', { name: 'Guardar tarifa' }));
    expect(puts(fetchMock.calls)).toHaveLength(0);

    await userEvent.click(view.getByRole('button', { name: 'Quitar tramo por distancia 1' }));
    await userEvent.click(view.getByRole('button', { name: 'Guardar tarifa' }));

    await waitFor(() => expect(puts(fetchMock.calls)).toHaveLength(1));
    expect(puts(fetchMock.calls)[0]?.body).toEqual({ dimensionRanges: [], distanceRanges: [] });
  });

  it('shows the rule that the service rejects and keeps what was typed', async () => {
    const message = 'La tarifa debe definir rangos de dimension y de distancia';
    const { tariff } = await openAdmin({ rejectTariff: message });
    const view = within(tariff);

    await userEvent.click(await view.findByRole('button', { name: 'Agregar tramo por distancia' }));
    await userEvent.type(view.getByLabelText('Precio distancia 1'), '500');
    await userEvent.click(view.getByRole('button', { name: 'Guardar tarifa' }));

    expect(await view.findByRole('alert')).toHaveTextContent(message);
    expect(view.getByLabelText('Precio distancia 1')).toHaveValue(500);
  });

  it('offers no save button after a failed load, and retries', async () => {
    const { tariff, policy } = await openAdmin({ failTariffOnce: true, failPolicy: true });

    const retry = await within(tariff).findByRole('button', { name: 'Reintentar' });
    expect(within(tariff).queryByRole('button', { name: 'Guardar tarifa' })).not.toBeInTheDocument();
    expect(await within(policy).findByRole('button', { name: 'Reintentar' })).toBeInTheDocument();
    expect(within(policy).queryByRole('button', { name: 'Guardar plazos' })).not.toBeInTheDocument();

    await userEvent.click(retry);

    expect(await within(tariff).findByRole('button', { name: 'Guardar tarifa' })).toBeInTheDocument();
  });

  it('edits the time the store has to answer', async () => {
    const { fetchMock, policy } = await openAdmin();
    const view = within(policy);
    const input = await view.findByLabelText('Respuesta de la tienda (min)');

    expect(input).toHaveValue(7);
    await userEvent.clear(input);
    await userEvent.type(input, '12');
    await userEvent.click(view.getByRole('button', { name: 'Guardar plazos' }));

    await waitFor(() => expect(puts(fetchMock.calls)).toHaveLength(1));
    expect(puts(fetchMock.calls)[0]?.body).toMatchObject({ storeResponseMinutes: 12, courierWaitMinutes: 20 });
  });

  it('only offers to assign an owner to a store without one', async () => {
    await openAdmin();
    const stores = screen.getByRole('region', { name: 'Restaurantes' });

    expect(await within(stores).findByRole('button', { name: 'Asignar dueño a Sin dueño' })).toBeInTheDocument();
    expect(
      within(stores).queryByRole('button', { name: 'Asignar dueño a Con dueño' }),
    ).not.toBeInTheDocument();
  });
});
