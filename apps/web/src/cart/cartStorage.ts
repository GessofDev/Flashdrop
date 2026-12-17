import type { CartItem } from './types';

/** Prefix of the cart of each user in `localStorage`. */
export const CART_STORAGE_PREFIX = 'flashdrop.cart.v1.';

/** A stored cart older than this is forgotten: prices and stock move. */
export const CART_MAX_AGE_MS = 24 * 60 * 60 * 1000;

interface StoredCart {
  savedAt: number;
  items: CartItem[];
}

function keyOf(userId: string | null): string {
  return `${CART_STORAGE_PREFIX}${userId ?? 'guest'}`;
}

function isCartItem(value: unknown): value is CartItem {
  if (typeof value !== 'object' || value === null) {
    return false;
  }

  const item = value as Record<string, unknown>;

  return (
    typeof item.productId === 'number' &&
    typeof item.name === 'string' &&
    Number.isFinite(item.price) &&
    typeof item.quantity === 'number' &&
    Number.isFinite(item.quantity) &&
    item.quantity > 0 &&
    typeof item.restaurantId === 'number'
  );
}

/**
 * Cart the user left in this browser, or an empty one.
 *
 * The cart is not a credential, so it may live in `localStorage`: that is
 * what keeps it across a reload and a second tab. A broken or old entry is
 * dropped instead of shown.
 */
export function readStoredCart(userId: string | null, now: number = Date.now()): CartItem[] {
  if (typeof window === 'undefined') {
    return [];
  }

  try {
    const raw = window.localStorage.getItem(keyOf(userId));

    if (raw === null) {
      return [];
    }

    const stored = JSON.parse(raw) as Partial<StoredCart>;

    if (
      typeof stored.savedAt !== 'number' ||
      now - stored.savedAt > CART_MAX_AGE_MS ||
      !Array.isArray(stored.items)
    ) {
      window.localStorage.removeItem(keyOf(userId));
      return [];
    }

    return stored.items.filter(isCartItem).map((item) => ({ ...item, image: item.image ?? null }));
  } catch {
    return [];
  }
}

/** Keep the cart of the user; an empty cart removes the entry. */
export function writeStoredCart(
  userId: string | null,
  items: readonly CartItem[],
  now: number = Date.now(),
): void {
  if (typeof window === 'undefined') {
    return;
  }

  try {
    if (items.length === 0) {
      window.localStorage.removeItem(keyOf(userId));
      return;
    }

    const stored: StoredCart = { savedAt: now, items: [...items] };
    window.localStorage.setItem(keyOf(userId), JSON.stringify(stored));
  } catch {
    // A storage that refuses to write must not break the cart.
  }
}
