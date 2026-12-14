import { useEffect, useState } from 'react';

/** How often a screen asks again for data that other users change. */
export const REFRESH_INTERVAL_MS = 30_000;

/**
 * Read again every 30 seconds, without skeleton, while `enabled`.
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
): boolean {
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!enabled) {
      return;
    }

    let active = true;
    let busy = false;

    const timer = setInterval(() => {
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
    }, REFRESH_INTERVAL_MS);

    return () => {
      active = false;
      clearInterval(timer);
    };
  }, [read, apply, enabled]);

  return enabled && failed;
}
