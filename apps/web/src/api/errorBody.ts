/**
 * Readers of the error bodies of the backend.
 *
 * The three services do not share one error envelope:
 *
 * - `orders-service` and `catalog-service` answer `{ status, error, message }`
 *   (`ErrorResponse`).
 * - `delivery-service` answers `{ timestamp, status, error, message }`.
 * - `auth-service` answers `{ code, service, trace_id, message }` on its public
 *   endpoints and `{ status, error, message }` on the internal ones.
 * - The gateway answers `{ statusCode, error, message, timestamp }`.
 *
 * `message` is the only field they all share, so it is the one the client
 * shows; `error` / `code` are read as the machine readable code.
 */

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/**
 * The literal message of the backend, or `null` when the body carries none.
 */
export function readErrorMessage(body: unknown): string | null {
  if (!isRecord(body)) {
    return null;
  }

  const message = body.message;

  return typeof message === 'string' && message.length > 0
    ? friendlyMessage(unwrapNestedMessage(message))
    : null;
}

/**
 * The message of an error body that travelled inside another message.
 *
 * `delivery-service` forwards the answer of `orders-service` as its own
 * message, so the courier saw `{"status":409,"error":"CONFLICT","message":
 * "Ya tienes pedidos en ruta..."}` (QA de casos de borde, N07). Only the
 * inner `message` is meant for people.
 */
export function unwrapNestedMessage(message: string, depth = 0): string {
  const start = message.indexOf('{');
  const end = message.lastIndexOf('}');

  if (depth > 2 || start < 0 || end <= start) {
    return message;
  }

  try {
    const inner: unknown = JSON.parse(message.slice(start, end + 1));

    if (isRecord(inner) && typeof inner.message === 'string' && inner.message.length > 0) {
      return unwrapNestedMessage(inner.message, depth + 1);
    }
  } catch {
    // Not a body: the message is shown as it is.
  }

  return message;
}

/** Names the user knows for the internal names of the fields of the backend. */
const FIELD_LABELS: Readonly<Record<string, string>> = {
  price: 'Precio',
  name: 'Nombre',
  description: 'Descripción',
  address: 'Dirección',
  email: 'Correo',
  phone: 'Teléfono',
  password: 'Contraseña',
  quantity: 'Cantidad',
  stock: 'Stock',
  category: 'Categoría',
  categoryId: 'Categoría',
  image: 'Imagen',
};

/**
 * Only the way the message is shown changes: a prefix like `price: ` is the
 * internal name of the field, so it is replaced by its label (or dropped).
 */
function friendlyMessage(message: string): string {
  return message
    .split(/;\s+/)
    .map((part) => {
      const match = /^([a-z][A-Za-z0-9_.]*):\s+(\S[\s\S]*)$/.exec(part);

      if (match === null) {
        return part;
      }

      const label = FIELD_LABELS[match[1] ?? ''];
      const rest = match[2] ?? part;

      return label !== undefined ? `${label}: ${rest}` : rest;
    })
    .join('; ');
}

/**
 * The machine readable code of the backend (`FORBIDDEN`, `CONFLICT`,
 * `INVALID_CREDENTIALS`, ...), or `null` when the body carries none.
 */
export function readErrorCode(body: unknown): string | null {
  if (!isRecord(body)) {
    return null;
  }

  for (const key of ['error', 'code'] as const) {
    const value = body[key];
    if (typeof value === 'string' && value.length > 0) {
      return value;
    }
  }

  return null;
}
