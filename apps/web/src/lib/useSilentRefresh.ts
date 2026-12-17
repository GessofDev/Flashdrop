import { useEffect, useState } from 'react';

/** How often a screen asks again for data that other users change. */
export const REFRESH_INTERVAL_MS = 30_000;

/**
 * How often the screens of the customer ask again for its orders.
 *
 * The customer waits for its order with the screen open, so the state has
 * to arrive soon (QA de casos de borde, M04).
 */
export const CUSTOMER_REFRESH_INTERVAL_MS = 10_000;

/**
 * Read again every `intervalMs`, without skeleton, while `enabled`, and as
 * soon as the person comes back to the tab.
 *
 * An answer that arrives after the screen moved on (another order, another
 * store, an action in flight) is dropped. A failure changes nothing on screen:
 * it is only reported through the returned flag, and the next turn retries.
 *
 * `read` and `apply` must keep their identity between renders, or the turn
 * starts over on every one of them.
 */
export function useSilentRefresh<T>(
  read: () => Promise<T>,
  apply: (value: T) => void,
  enabled: boolean,
  intervalMs: number = REFRESH_INTERVAL_MS,
): boolean {
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!enabled) {
      return;
    }

    let active = true;
    let busy = false;

    const turn = (): void => {
      if (busy) {
        return;
      }

      busy = true;

      read()
        .then((value) => {
          if (active) {
            apply(value);
            setFailed(false);
          }
        })
        .catch(() => {
          if (active) {
            setFailed(true);
          }
        })
        .finally(() => {
          busy = false;
        });
    };

    const timer = setInterval(turn, intervalMs);

    // A tab in the background may be throttled by the browser: coming back
    // to it reads at once instead of waiting for the next turn.
    const onVisible = (): void => {
      if (document.visibilityState === 'visible') {
        turn();
      }
    };

    document.addEventListener('visibilitychange', onVisible);

    return () => {
      active = false;
      clearInterval(timer);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, [read, apply, enabled, intervalMs]);

  return enabled && failed;
}
