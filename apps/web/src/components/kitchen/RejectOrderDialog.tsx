import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';

import type { ApiError, OrderListItem } from '@/api';
import { ApiErrorNotice } from '@/components/errors/ApiErrorNotice';
import { Button } from '@/components/ui';

/** Reasons a store may give when it rejects an order (codes of the backend). */
export const REJECT_REASONS = [
  { code: 'SIN_STOCK', label: 'Sin stock' },
  { code: 'LOCAL_CERRADO', label: 'Local cerrado' },
  { code: 'ALTA_DEMANDA', label: 'Alta demanda' },
  { code: 'FUERA_COBERTURA', label: 'Fuera de cobertura' },
  { code: 'OTRO', label: 'Otro' },
] as const;

export interface RejectOrderDialogProps {
  /** Order the store is about to reject. */
  order: OrderListItem;
  /** Whether the request is in flight. */
  pending: boolean;
  /** Send the rejection with its reason. */
  onConfirm: (reasonCode: string, reasonText: string | undefined) => void;
  /** Why the last attempt failed, shown inside the dialog so the text is kept. */
  error?: ApiError | null;
  /** Close the dialog without rejecting. */
  onClose: () => void;
}

/** Form where the store says why it cannot prepare an order. */
export function RejectOrderDialog({
  order,
  pending,
  error = null,
  onConfirm,
  onClose,
}: RejectOrderDialogProps) {
  const [reasonCode, setReasonCode] = useState<string>(REJECT_REASONS[0].code);
  const [detail, setDetail] = useState('');

  const needsDetail = reasonCode === 'OTRO';
  const canSubmit = !pending && (!needsDetail || detail.trim().length > 0);

  // Escape closes the dialog, unless a request is in flight.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent): void => {
      if (event.key === 'Escape' && !pending) {
        onClose();
      }
    };

    document.addEventListener('keydown', onKeyDown);

    return () => document.removeEventListener('keydown', onKeyDown);
  }, [pending, onClose]);

  const submit = (event: FormEvent<HTMLFormElement>): void => {
    event.preventDefault();

    if (!canSubmit) {
      return;
    }

    const text = detail.trim();

    onConfirm(reasonCode, text.length > 0 ? text : undefined);
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={`Rechazar pedido ${order.code}`}
      className="fixed inset-0 z-[60] flex items-center justify-center bg-black/40 p-4"
      onMouseDown={(event) => {
        // Only a click on the backdrop itself closes it, never one inside the form.
        if (event.target === event.currentTarget && !pending) {
          onClose();
        }
      }}
    >
      <form
        onSubmit={submit}
        className="flex w-full max-w-md flex-col gap-4 rounded-container border border-border bg-surface p-6 shadow-card"
      >
        <h2 className="font-display text-lg font-bold text-foreground">
          {`Rechazar pedido #${order.code}`}
        </h2>
        <p className="text-sm text-foreground-secondary">
          El cliente verá que el pedido fue rechazado. Esta acción no se puede deshacer.
        </p>

        <label className="flex flex-col gap-1.5 text-sm">
          <span className="font-medium text-foreground">Motivo</span>
          <select
            aria-label="Motivo del rechazo"
            value={reasonCode}
            onChange={(event) => setReasonCode(event.target.value)}
            disabled={pending}
            className="rounded-control border border-border bg-canvas px-3 py-2 text-sm text-foreground"
          >
            {REJECT_REASONS.map((reason) => (
              <option key={reason.code} value={reason.code}>
                {reason.label}
              </option>
            ))}
          </select>
        </label>

        <label className="flex flex-col gap-1.5 text-sm">
          <span className="font-medium text-foreground">
            {needsDetail ? 'Detalle del motivo (obligatorio)' : 'Detalle del motivo (opcional)'}
          </span>
          <textarea
            aria-label="Detalle del motivo"
            value={detail}
            onChange={(event) => setDetail(event.target.value)}
            disabled={pending}
            maxLength={200}
            rows={3}
            className="rounded-control border border-border bg-canvas px-3 py-2 text-sm text-foreground"
          />
        </label>

        {error !== null ? <ApiErrorNotice error={error} /> : null}

        <div className="flex flex-wrap justify-end gap-2">
          <Button type="button" variant="secondary" size="sm" disabled={pending} onClick={onClose}>
            Volver
          </Button>
          <Button type="submit" variant="destructive" size="sm" disabled={!canSubmit}>
            Confirmar rechazo
          </Button>
        </div>
      </form>
    </div>
  );
}
