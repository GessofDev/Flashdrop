import { useState } from 'react';

import { asApiError, ordersApi } from '@/api';
import type { ApiError } from '@/api';
import { ApiErrorNotice } from '@/components/errors/ApiErrorNotice';
import { Button } from '@/components/ui';

export interface CancelOrderControlProps {
  /** Id of the order the customer may cancel. */
  orderId: string;
  /** Called after the backend accepted the cancellation. */
  onCancelled: () => void;
}

/**
 * Button of the customer to cancel his own order.
 *
 * The backend owns the rules (who may cancel and until when): when it refuses,
 * its message is shown as it comes. The button asks for a confirmation first.
 */
export function CancelOrderControl({ orderId, onCancelled }: CancelOrderControlProps) {
  const [confirming, setConfirming] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);

  const cancel = (): void => {
    setPending(true);
    setError(null);

    ordersApi
      .updateOrderStatus(orderId, 'Cancelado')
      .then(() => {
        setPending(false);
        setConfirming(false);
        onCancelled();
      })
      .catch((cause: unknown) => {
        setPending(false);
        setError(asApiError(cause));
      });
  };

  return (
    <div className="flex flex-col gap-3">
      {error !== null ? <ApiErrorNotice error={error} /> : null}

      {confirming ? (
        <div
          role="group"
          aria-label="Confirmar cancelación"
          className="flex flex-col gap-3 rounded-container border border-border bg-surface-muted p-4"
        >
          <p className="text-sm font-semibold text-foreground">
            ¿Seguro que quieres cancelar este pedido?
          </p>
          <div className="flex flex-wrap gap-3">
            <Button variant="destructive" size="sm" disabled={pending} onClick={cancel}>
              Sí, cancelar pedido
            </Button>
            <Button
              variant="secondary"
              size="sm"
              disabled={pending}
              onClick={() => setConfirming(false)}
            >
              No, mantener pedido
            </Button>
          </div>
        </div>
      ) : (
        <Button
          variant="secondary"
          size="sm"
          className="self-start"
          onClick={() => setConfirming(true)}
        >
          Cancelar pedido
        </Button>
      )}
    </div>
  );
}
