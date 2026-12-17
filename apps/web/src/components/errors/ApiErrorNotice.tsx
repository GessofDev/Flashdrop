import { useEffect, useState } from 'react';

import type { ApiError } from '@/api/ApiError';
import { resolveApiErrorOutcome } from '@/api/errorPolicy';
import { Button } from '@/components/ui';

export interface ApiErrorNoticeProps {
  /** The failed call; its message is the message of the backend. */
  error: ApiError;
  /** Action of the retry, offered when the error is a conflict. */
  onRetry?: () => void;
  /**
   * Show the message of a 401 instead of hiding it.
   *
   * The login form needs it: there a 401 is the answer of the form — wrong
   * credentials — and not an expired session, so the message of the backend
   * has to reach the user instead of a redirect.
   */
  showUnauthorized?: boolean;
}

/**
 * Notice of a failed call.
 *
 * It shows the message of the backend as it comes — never a message of its
 * own — and follows the rules of the spec S7: a conflict offers the retry, a
 * forbidden error only informs, and a 401 renders nothing because the app is
 * being redirected to the login route.
 */
export function ApiErrorNotice({ error, onRetry, showUnauthorized = false }: ApiErrorNoticeProps) {
  const outcome = resolveApiErrorOutcome(error);
  const [reconnectedFor, setReconnectedFor] = useState<ApiError | null>(null);

  // "No hay conexión" stops being true when the connection comes back (QA de
  // casos de borde, N11). A new failure shows again.
  useEffect(() => {
    if (error.kind !== 'network') {
      return undefined;
    }

    const onOnline = (): void => setReconnectedFor(error);
    window.addEventListener('online', onOnline);

    return () => window.removeEventListener('online', onOnline);
  }, [error]);

  if (outcome.kind === 'redirect-to-login' && !showUnauthorized) {
    return null;
  }

  if (reconnectedFor === error) {
    return null;
  }

  return (
    <div
      role="alert"
      className="rounded-container border border-destructive bg-destructive-surface p-4 text-sm text-foreground"
    >
      <p className="font-semibold text-destructive">{error.message}</p>
      {outcome.kind === 'conflict' && onRetry !== undefined ? (
        <Button variant="secondary" size="sm" className="mt-3" onClick={onRetry}>
          Reintentar
        </Button>
      ) : null}
    </div>
  );
}
