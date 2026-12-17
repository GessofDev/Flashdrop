/**
 * Amount of money, formatted the way the app shows it.
 *
 * The Chilean peso has no decimals in the interface, so the amount is
 * rounded and grouped with a dot, the Chilean way: `$12.970`.
 */
export function formatClp(amount: number): string {
  const rounded = Math.round(amount);
  const sign = rounded < 0 ? '-' : '';
  const digits = Math.abs(rounded).toString();
  const grouped = digits.replace(/\B(?=(\d{3})+(?!\d))/g, '.');

  return `${sign}$${grouped}`;
}

/** Distance in kilometres with one decimal and a comma, the Chilean way: `1,4 km`. */
export function formatDistanceKm(km: number): string {
  return `${(Math.round(km * 10) / 10).toFixed(1).replace('.', ',')} km`;
}

/**
 * Average of the scores, in the Chilean format.
 *
 * The backend sends a number with decimals, and the interface shows one
 * decimal with a comma: `4,9`.
 */
export function formatRatingAverage(average: number): string {
  return average.toFixed(1).replace('.', ',');
}

/**
 * Placeholder of a value the backend did not send.
 *
 * The screens show it instead of an empty cell, so the reader knows the data
 * is missing and not that the app forgot it.
 */
export const MISSING_VALUE = '—';

/**
 * Visible name of a restaurant in the marketplace and store selector.
 *
 * Shows `"Marca — Sucursal"` when `merchantName` is present and differs from
 * `restaurant.name`, otherwise `restaurant.name`.
 */
export function formatRestaurantName(restaurant: {
  name: string;
  merchantName?: string | null;
}): string {
  const branchName = restaurant.name.trim();
  const brandName = restaurant.merchantName?.trim() ?? '';

  if (brandName.length > 0 && brandName !== branchName) {
    return `${brandName} — ${branchName}`;
  }

  return branchName;
}

/**
 * Instant of the backend, in the Chilean time zone.
 *
 * `orders-service` answers with an ISO-8601 offset date time. The interface
 * shows the hour of Chile, so the format is fixed to `America/Santiago` and
 * the text does not depend on the machine that renders it.
 *
 * A value that is not a date is shown as it arrives: the client never hides
 * what the backend sent.
 */
export function formatOrderDate(value: string): string {
  const trimmed = value.trim();

  if (trimmed.length === 0) {
    return MISSING_VALUE;
  }

  const instant = new Date(trimmed);

  if (Number.isNaN(instant.getTime())) {
    return trimmed;
  }

  return new Intl.DateTimeFormat('es-CL', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
    timeZone: 'America/Santiago',
  }).format(instant);
}

/**
 * Hour of the backend, in the Chilean time zone.
 *
 * The card of the kitchen shows the hour the order arrived next to the time
 * it has been waiting. The format is fixed to `America/Santiago`, so the text
 * does not depend on the machine that renders it.
 *
 * A value that is not a date is shown as it arrives: the client never hides
 * what the backend sent.
 */
export function formatOrderTime(value: string): string {
  const trimmed = value.trim();

  if (trimmed.length === 0) {
    return MISSING_VALUE;
  }

  const instant = new Date(trimmed);

  if (Number.isNaN(instant.getTime())) {
    return trimmed;
  }

  return new Intl.DateTimeFormat('es-CL', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
    timeZone: 'America/Santiago',
  }).format(instant);
}
