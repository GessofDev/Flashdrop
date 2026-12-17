import { useCallback, useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';

import { adminApi, ApiError as ApiErrorClass, asApiError, TARIFF_VEHICLES } from '@/api';
import type { ApiError, DeliveryTariff, TariffVehicle } from '@/api';
import { ApiErrorNotice } from '@/components/errors/ApiErrorNotice';
import { Button, Skeleton } from '@/components/ui';
import { useUnsavedChangesGuard } from '@/lib/useUnsavedChangesGuard';

const INPUT = 'w-28 rounded-control border border-border bg-canvas px-2.5 py-1.5 text-sm text-foreground';

/** Rows keep the typed text: an empty maximum means "no limit", not zero. */
interface DimensionRow {
  id: number;
  min: string;
  max: string;
  vehicle: TariffVehicle;
  price: string;
}

interface DistanceRow {
  id: number;
  min: string;
  max: string;
  price: string;
}

interface Draft {
  dimensions: DimensionRow[];
  distances: DistanceRow[];
}

const VEHICLE_LABELS: Record<TariffVehicle, string> = { MOTO: 'Moto', BICI: 'Bicicleta', AUTO: 'Auto' };

/** Message of a range with an empty or negative number. */
const INCOMPLETE_ROW_MESSAGE =
  'Completa el mínimo y el precio de cada tramo con números desde 0.';

/** Whether a field holds a number from zero. */
const isAmount = (value: string): boolean =>
  value.trim() !== '' && Number.isFinite(Number(value)) && Number(value) >= 0;

const text = (value: number | null): string => (value === null || value === undefined ? '' : String(value));
const limit = (value: string): number | null => (value.trim() === '' ? null : Number(value));

/** Start of the next range: distances are contiguous, dimensions are whole numbers. */
function nextMin(rows: Array<{ max: string }>, step: number): string {
  const last = rows[rows.length - 1];
  if (last === undefined) return '0';
  return last.max.trim() === '' ? '' : String(Number(last.max) + step);
}

/**
 * Admin panel for viewing and replacing the delivery tariff table (`GET|PUT /api/admin/delivery-tariff`, S11).
 *
 * The form only exists once the current table was read: the `PUT` replaces both tables, so saving
 * over a failed load would delete them. The rules of the ranges are checked by the service.
 */
export function AdminTariffPanel() {
  const [draft, setDraftState] = useState<Draft | null>(null);
  // What the server holds: an edit makes "actualizado" untrue until it is
  // saved, and leaving asks first (QA de casos de borde, X04).
  const [saved, setSaved] = useState<Draft | null>(null);
  const dirty = draft !== null && saved !== null && JSON.stringify(draft) !== JSON.stringify(saved);

  useUnsavedChangesGuard(dirty);

  /** Keep what the server answered with, as the draft and as the saved state. */
  const takeServer = (next: Draft): void => {
    setDraftState(next);
    setSaved(next);
  };

  /** An edit of the person: the last confirmation no longer applies. */
  const setDraft = (next: Draft): void => {
    setNotice(null);
    setDraftState(next);
  };
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const rowId = useRef(0);

  const toDraft = useCallback((tariff: DeliveryTariff): Draft => {
    return {
      dimensions: tariff.dimensionRanges.map((range) => ({
        id: ++rowId.current,
        min: text(range.minDimension),
        max: text(range.maxDimension),
        vehicle: range.vehicle,
        price: text(range.price),
      })),
      distances: tariff.distanceRanges.map((range) => ({
        id: ++rowId.current,
        min: text(range.minKm),
        max: text(range.maxKm),
        price: text(range.price),
      })),
    };
  }, []);

  const load = useCallback(async (): Promise<void> => {
    setLoading(true);
    setError(null);

    try {
      takeServer(toDraft(await adminApi.getDeliveryTariff()));
    } catch (cause: unknown) {
      setError(asApiError(cause));
    } finally {
      setLoading(false);
    }
  }, [toDraft]);

  useEffect(() => {
    void load();
  }, [load]);

  const handleSave = async (event: FormEvent<HTMLFormElement>): Promise<void> => {
    event.preventDefault();
    if (draft === null) return;

    // The checks of the browser speak English ("Please fill out this field"),
    // so the panel says it in Spanish itself (QA de casos de borde, N13).
    const missing = [...draft.dimensions, ...draft.distances].some(
      (row) => !isAmount(row.min) || !isAmount(row.price) || (row.max.trim() !== '' && !isAmount(row.max)),
    );

    if (missing) {
      setNotice(null);
      setError(new ApiErrorClass(INCOMPLETE_ROW_MESSAGE, { status: 400, kind: 'badRequest' }));
      return;
    }

    setSaving(true);
    setError(null);
    setNotice(null);

    try {
      const updated = await adminApi.replaceDeliveryTariff({
        dimensionRanges: draft.dimensions.map((row) => ({
          minDimension: Number(row.min),
          maxDimension: limit(row.max),
          vehicle: row.vehicle,
          price: Number(row.price),
        })),
        distanceRanges: draft.distances.map((row) => ({
          minKm: Number(row.min),
          maxKm: limit(row.max),
          price: Number(row.price),
        })),
      });
      takeServer(toDraft(updated));
      setNotice('Tarifa de despacho actualizada.');
    } catch (cause: unknown) {
      setError(asApiError(cause));
    } finally {
      setSaving(false);
    }
  };

  const editDimension = (id: number, change: Partial<DimensionRow>): void => {
    if (draft === null) return;
    setDraft({
      ...draft,
      dimensions: draft.dimensions.map((row) => (row.id === id ? { ...row, ...change } : row)),
    });
  };

  const editDistance = (id: number, change: Partial<DistanceRow>): void => {
    if (draft === null) return;
    setDraft({
      ...draft,
      distances: draft.distances.map((row) => (row.id === id ? { ...row, ...change } : row)),
    });
  };

  return (
    <section
      role="region"
      aria-label="Tarifa de despacho"
      className="flex flex-col gap-4 rounded-container border border-border bg-surface p-6 shadow-card"
    >
      <h2 className="font-display text-lg font-bold text-foreground">Tarifa de despacho</h2>

      {error !== null ? <ApiErrorNotice error={error} /> : null}
      {notice !== null ? <p role="status" className="text-sm font-medium text-success">{notice}</p> : null}

      {loading ? (
        <Skeleton label="Cargando tarifa" blocks={1} height="h-24" />
      ) : draft === null ? (
        <div>
          <Button variant="secondary" size="sm" onClick={() => void load()}>
            Reintentar
          </Button>
        </div>
      ) : (
        <form noValidate onSubmit={(e) => void handleSave(e)} className="flex flex-col gap-4">
          <p className="text-xs text-foreground-secondary">
            Los tramos parten en 0, van seguidos y el último queda sin máximo. Si quitas todos los tramos de
            ambas tablas, se cobra el envío de respaldo.
          </p>

          <fieldset className="flex flex-col gap-2" disabled={saving}>
            <legend className="mb-2 text-sm font-semibold text-foreground">Tramos por dimensión</legend>
            {draft.dimensions.map((row, index) => (
              <div key={row.id} className="flex flex-wrap items-center gap-2">
                <input
                  type="number"
                  required
                  min={0}
                  step={1}
                  aria-label={`Dimensión mínima ${index + 1}`}
                  placeholder="Desde"
                  value={row.min}
                  onChange={(e) => editDimension(row.id, { min: e.target.value })}
                  className={INPUT}
                />
                <input
                  type="number"
                  min={0}
                  step={1}
                  aria-label={`Dimensión máxima ${index + 1}`}
                  placeholder="Sin máximo"
                  value={row.max}
                  onChange={(e) => editDimension(row.id, { max: e.target.value })}
                  className={INPUT}
                />
                <select
                  aria-label={`Vehículo tramo ${index + 1}`}
                  value={row.vehicle}
                  onChange={(e) => editDimension(row.id, { vehicle: e.target.value as TariffVehicle })}
                  className="rounded-control border border-border bg-canvas px-2.5 py-1.5 text-sm text-foreground"
                >
                  {TARIFF_VEHICLES.map((v) => (
                    <option key={v} value={v}>{VEHICLE_LABELS[v]}</option>
                  ))}
                </select>
                <input
                  type="number"
                  required
                  min={0}
                  step="any"
                  aria-label={`Precio dimensión ${index + 1}`}
                  placeholder="Precio"
                  value={row.price}
                  onChange={(e) => editDimension(row.id, { price: e.target.value })}
                  className={INPUT}
                />
                <Button
                  variant="secondary"
                  size="sm"
                  aria-label={`Quitar tramo por dimensión ${index + 1}`}
                  onClick={() =>
                    setDraft({ ...draft, dimensions: draft.dimensions.filter((r) => r.id !== row.id) })
                  }
                >
                  Quitar
                </Button>
              </div>
            ))}
            <div>
              <Button
                variant="secondary"
                size="sm"
                onClick={() =>
                  setDraft({
                    ...draft,
                    dimensions: [
                      ...draft.dimensions,
                      { id: ++rowId.current, min: nextMin(draft.dimensions, 1), max: '', vehicle: 'MOTO', price: '' },
                    ],
                  })
                }
              >
                Agregar tramo por dimensión
              </Button>
            </div>
          </fieldset>

          <fieldset className="flex flex-col gap-2" disabled={saving}>
            <legend className="mb-2 text-sm font-semibold text-foreground">Tramos por distancia (km)</legend>
            {draft.distances.map((row, index) => (
              <div key={row.id} className="flex flex-wrap items-center gap-2">
                <input
                  type="number"
                  required
                  min={0}
                  step="any"
                  aria-label={`Kilómetro inicial ${index + 1}`}
                  placeholder="Desde km"
                  value={row.min}
                  onChange={(e) => editDistance(row.id, { min: e.target.value })}
                  className={INPUT}
                />
                <input
                  type="number"
                  min={0}
                  step="any"
                  aria-label={`Kilómetro final ${index + 1}`}
                  placeholder="Sin máximo"
                  value={row.max}
                  onChange={(e) => editDistance(row.id, { max: e.target.value })}
                  className={INPUT}
                />
                <input
                  type="number"
                  required
                  min={0}
                  step="any"
                  aria-label={`Precio distancia ${index + 1}`}
                  placeholder="Precio"
                  value={row.price}
                  onChange={(e) => editDistance(row.id, { price: e.target.value })}
                  className={INPUT}
                />
                <Button
                  variant="secondary"
                  size="sm"
                  aria-label={`Quitar tramo por distancia ${index + 1}`}
                  onClick={() =>
                    setDraft({ ...draft, distances: draft.distances.filter((r) => r.id !== row.id) })
                  }
                >
                  Quitar
                </Button>
              </div>
            ))}
            <div>
              <Button
                variant="secondary"
                size="sm"
                onClick={() =>
                  setDraft({
                    ...draft,
                    distances: [
                      ...draft.distances,
                      { id: ++rowId.current, min: nextMin(draft.distances, 0), max: '', price: '' },
                    ],
                  })
                }
              >
                Agregar tramo por distancia
              </Button>
            </div>
          </fieldset>

          <div>
            <button
              type="submit"
              disabled={saving}
              className="inline-flex h-10 items-center justify-center rounded-control bg-primary px-4 text-sm font-semibold text-white hover:bg-primary-hover disabled:opacity-45"
            >
              {saving ? 'Guardando...' : 'Guardar tarifa'}
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
