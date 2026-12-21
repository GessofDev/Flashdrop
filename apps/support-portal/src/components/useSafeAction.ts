import { useRef, useState } from "react";
import { request, RequestError } from "../v1/api";
import { toShownError, type ShownError } from "./ErrorNotice";

/**
 * Envía una acción de soporte una sola vez. Si no se sabe si se aplicó, conserva la misma operación
 * (mismo contenido y misma clave): reintentarla no la ejecuta dos veces.
 */
export function useSafeAction<T>(url: string, onDone: (data: T) => void, onRejected?: (failure: RequestError) => void) {
  const attempt = useRef<{ key: string; body: unknown } | null>(null);
  const [busy, setBusy] = useState(false);
  const [uncertain, setUncertain] = useState(false);
  const [error, setError] = useState<ShownError | null>(null);
  async function send(body: unknown) {
    setBusy(true);
    setError(null);
    attempt.current ??= { key: crypto.randomUUID(), body };
    let data: T;
    try {
      data = await request<T>(url, "POST", attempt.current.body, attempt.current.key);
    } catch (cause) {
      const failure = cause as RequestError;
      const unknown = !(failure.status >= 400 && failure.status < 500);
      setError(toShownError(cause));
      setUncertain(unknown);
      if (!unknown) {
        attempt.current = null;
        onRejected?.(failure);
      }
      setBusy(false);
      return;
    }
    onDone(data);
  }
  return { send, busy, uncertain, error, locked: busy || uncertain };
}
