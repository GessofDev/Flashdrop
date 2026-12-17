import { useCallback, useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useUnsavedChangesGuard } from '@/lib/useUnsavedChangesGuard';

import { adminApi, asApiError } from '@/api';
import type { ApiError, OrderPolicy } from '@/api';
import { ApiErrorNotice } from '@/components/errors/ApiErrorNotice';
import { Button, Skeleton } from '@/components/ui';

const FIELDS = [
  { key: 'paymentExpirationMinutes', label: 'Vencimiento de pago (min)' },
  { key: 'storeResponseMinutes', label: 'Respuesta de la tienda (min)' },
  { key: 'customerCancelWindowMinutes', label: 'Ventana cancelación cliente (min)' },
  { key: 'courierWaitMinutes', label: 'Espera de repartidor (min)' },
] as const;

type FieldKey = (typeof FIELDS)[number]['key'];
type Draft = Partial<Record<FieldKey, string>>;

/** Only the fields that the service answered are shown and sent back. */
function toDraft(policy: OrderPolicy): Draft {
  const draft: Draft = {};

  for (const { key } of FIELDS) {
    const value = policy[key];
    if (value !== undefined && value !== null) draft[key] = String(value);
  }

  return draft;
}

/**
 * Admin panel for reading and updating global order timing policies (`GET|PUT /api/admin/order-policy`, S11).
 *
 * The form only exists once the current values were read: saving over a failed load would replace
 * them with made-up ones.
 */
export function AdminPolicyPanel() {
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

  const load = useCallback(async (): Promise<void> => {
    setLoading(true);
    setError(null);

    try {
      takeServer(toDraft(await adminApi.getOrderPolicy()));
    } catch (cause: unknown) {
      setError(asApiError(cause));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const handleSave = async (event: FormEvent<HTMLFormElement>): Promise<void> => {
    event.preventDefault();
    if (draft === null) return;

    setSaving(true);
    setError(null);
    setNotice(null);

    const body: Partial<Record<FieldKey, number>> = {};
    for (const { key } of FIELDS) {
      const value = draft[key];
      if (value !== undefined) body[key] = Number(value);
    }

    try {
      takeServer(toDraft(await adminApi.replaceOrderPolicy(body as OrderPolicy)));
      setNotice('Plazos globales actualizados.');
    } catch (cause: unknown) {
      setError(asApiError(cause));
    } finally {
      setSaving(false);
    }
  };

  return (
    <section
      role="region"
      aria-label="Política de plazos"
      className="flex flex-col gap-4 rounded-container border border-border bg-surface p-6 shadow-card"
    >
      <h2 className="font-display text-lg font-bold text-foreground">Política de plazos</h2>

      {error !== null ? <ApiErrorNotice error={error} /> : null}
      {notice !== null ? <p role="status" className="text-sm font-medium text-success">{notice}</p> : null}

      {loading ? (
        <Skeleton label="Cargando política" blocks={1} height="h-24" />
      ) : draft === null ? (
        <div>
          <Button variant="secondary" size="sm" onClick={() => void load()}>
            Reintentar
          </Button>
        </div>
      ) : (
        <form noValidate onSubmit={(e) => void handleSave(e)} className="grid gap-4 sm:grid-cols-2">
          {FIELDS.filter(({ key }) => draft[key] !== undefined).map(({ key, label }) => (
            <label key={key} className="flex flex-col gap-1 text-sm">
              <span className="font-medium text-foreground">{label}</span>
              <input
                type="number"
                required
                aria-label={label}
                value={draft[key]}
                onChange={(e) => setDraft({ ...draft, [key]: e.target.value })}
                disabled={saving}
                className="rounded-control border border-border bg-canvas px-3 py-2 text-sm text-foreground"
              />
            </label>
          ))}

          <div className="sm:col-span-2">
            <button
              type="submit"
              disabled={saving}
              className="inline-flex h-10 items-center justify-center rounded-control bg-primary px-4 text-sm font-semibold text-white hover:bg-primary-hover disabled:opacity-45"
            >
              {saving ? 'Guardando...' : 'Guardar plazos'}
            </button>
          </div>
        </form>
      )}
    </section>
  );
}
