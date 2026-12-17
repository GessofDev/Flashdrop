import type { Coordinates } from './geolocation';

/** Prefix of the last delivery address of each user in `localStorage`. */
export const LAST_ADDRESS_PREFIX = 'flashdrop.lastAddress.v1.';

/** Address of the last order of the user, with the place it was found at. */
export interface LastAddress {
  address: string;
  coordinates: Coordinates;
}

function keyOf(userId: string | null): string | null {
  return userId === null ? null : `${LAST_ADDRESS_PREFIX}${userId}`;
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value);
}

/**
 * Last address the user ordered to from this browser (QA de casos de borde,
 * M02), or null.
 *
 * Only the last one is kept and only on this device: saving several in the
 * account needs the orders service. A visitor has none.
 */
export function readLastAddress(userId: string | null): LastAddress | null {
  const key = keyOf(userId);

  if (key === null || typeof window === 'undefined') {
    return null;
  }

  try {
    const raw = window.localStorage.getItem(key);

    if (raw === null) {
      return null;
    }

    const value = JSON.parse(raw) as Partial<LastAddress>;
    const coordinates = value.coordinates as Partial<Coordinates> | undefined;

    if (
      typeof value.address !== 'string' ||
      value.address.trim().length === 0 ||
      coordinates === undefined ||
      !isFiniteNumber(coordinates.latitude) ||
      !isFiniteNumber(coordinates.longitude)
    ) {
      return null;
    }

    return {
      address: value.address,
      coordinates: { latitude: coordinates.latitude, longitude: coordinates.longitude },
    };
  } catch {
    return null;
  }
}

/** Keep the address of the order the user just created. */
export function writeLastAddress(userId: string | null, value: LastAddress): void {
  const key = keyOf(userId);

  if (key === null || typeof window === 'undefined') {
    return;
  }

  try {
    window.localStorage.setItem(key, JSON.stringify(value));
  } catch {
    // A storage that refuses to write must not break the checkout.
  }
}

/** Forget the last address of the user. */
export function clearLastAddress(userId: string | null): void {
  const key = keyOf(userId);

  if (key === null || typeof window === 'undefined') {
    return;
  }

  try {
    window.localStorage.removeItem(key);
  } catch {
    // Nothing to forget.
  }
}
