import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';

import type { ProductResponse } from '@/api';
import { useSession } from '@/session';

import { CART_STORAGE_PREFIX, readStoredCart, writeStoredCart } from './cartStorage';

import { cartItemFromProduct, cartSubtotal } from './types';
import type { CartItem } from './types';

export interface CartContextValue {
  /** Dishes of the cart, in the order they were added. */
  items: CartItem[];
  /** Number of units in the cart. */
  itemCount: number;
  /** Sum of the lines of the cart, in CLP. */
  subtotal: number;
  /** Add a dish to the cart, or add one more unit when it is already there. */
  addItem: (product: ProductResponse) => void;
  /** Change the units of a dish; a quantity of zero removes it. */
  setQuantity: (productId: number, quantity: number) => void;
  /** Add one unit of a dish. */
  increaseItem: (productId: number) => void;
  /** Take one unit off a dish; the dish leaves the cart when it reaches zero. */
  decreaseItem: (productId: number) => void;
  /** Take a dish out of the cart. */
  removeItem: (productId: number) => void;
  /** Empty the cart. */
  clear: () => void;
  /** Replace the unit prices of the dishes the catalog answered with again. */
  updatePrices: (prices: ReadonlyMap<number, number>) => void;
}

const CartContext = createContext<CartContextValue | null>(null);

export interface CartProviderProps {
  children: ReactNode;
}

/**
 * Cart of the customer.
 *
 * The state lives in the browser: the cart is not an order, and the backend
 * has no endpoint for it. It is kept in `localStorage` per user, so a reload
 * or a second tab does not empty it (QA de casos de borde, N03), and it is
 * forgotten after a day. The prices are a preview: the checkout quotes the
 * cart again before creating the order.
 */
export function CartProvider({ children }: CartProviderProps) {
  const { session } = useSession();
  const userId = session?.userId ?? null;
  const [items, setItems] = useState<CartItem[]>(() => readStoredCart(userId));
  const loadedFor = useRef<string | null>(userId);
  const skipNextWrite = useRef(false);

  // Another user, or the same one after signing in: load its own cart. A
  // visitor who signs in keeps what it added when its account has no cart.
  useEffect(() => {
    if (loadedFor.current === userId) {
      return;
    }

    const wasGuest = loadedFor.current === null;
    loadedFor.current = userId;
    const stored = readStoredCart(userId);

    setItems((current) => {
      if (wasGuest && stored.length === 0 && current.length > 0) {
        return current;
      }

      // The items on screen belong to the previous user: never store them
      // under the new one.
      skipNextWrite.current = true;
      return stored;
    });
  }, [userId]);

  useEffect(() => {
    if (skipNextWrite.current) {
      skipNextWrite.current = false;
      return;
    }

    writeStoredCart(loadedFor.current, items);
  }, [userId, items]);

  // A second tab of the same user: follow its changes.
  useEffect(() => {
    if (typeof window === 'undefined') {
      return undefined;
    }

    const onStorage = (event: StorageEvent): void => {
      if (event.key === `${CART_STORAGE_PREFIX}${userId ?? 'guest'}`) {
        skipNextWrite.current = true;
        setItems(readStoredCart(userId));
      }
    };

    window.addEventListener('storage', onStorage);

    return () => window.removeEventListener('storage', onStorage);
  }, [userId]);

  const addItem = useCallback((product: ProductResponse) => {
    setItems((current) => {
      const existing = current.find((item) => item.productId === product.id);

      if (existing === undefined) {
        return [...current, cartItemFromProduct(product)];
      }

      return current.map((item) =>
        item.productId === product.id ? { ...item, quantity: item.quantity + 1 } : item,
      );
    });
  }, []);

  const setQuantity = useCallback((productId: number, quantity: number) => {
    setItems((current) =>
      quantity <= 0
        ? current.filter((item) => item.productId !== productId)
        : current.map((item) =>
            item.productId === productId ? { ...item, quantity } : item,
          ),
    );
  }, []);

  const increaseItem = useCallback((productId: number) => {
    setItems((current) =>
      current.map((item) =>
        item.productId === productId ? { ...item, quantity: item.quantity + 1 } : item,
      ),
    );
  }, []);

  const decreaseItem = useCallback((productId: number) => {
    setItems((current) =>
      current
        .map((item) =>
          item.productId === productId ? { ...item, quantity: item.quantity - 1 } : item,
        )
        .filter((item) => item.quantity > 0),
    );
  }, []);

  const removeItem = useCallback((productId: number) => {
    setItems((current) => current.filter((item) => item.productId !== productId));
  }, []);

  const clear = useCallback(() => {
    setItems([]);
  }, []);

  const updatePrices = useCallback((prices: ReadonlyMap<number, number>) => {
    setItems((current) =>
      current.map((item) => {
        const price = prices.get(item.productId);

        return price === undefined || price === item.price ? item : { ...item, price };
      }),
    );
  }, []);

  const value = useMemo<CartContextValue>(
    () => ({
      items,
      itemCount: items.reduce((count, item) => count + item.quantity, 0),
      subtotal: cartSubtotal(items),
      addItem,
      setQuantity,
      increaseItem,
      decreaseItem,
      removeItem,
      clear,
      updatePrices,
    }),
    [items, addItem, setQuantity, increaseItem, decreaseItem, removeItem, clear, updatePrices],
  );

  return <CartContext.Provider value={value}>{children}</CartContext.Provider>;
}

/** Read the cart. Throws when used outside of a `CartProvider`. */
export function useCart(): CartContextValue {
  const context = useContext(CartContext);

  if (context === null) {
    throw new Error('useCart must be used within a CartProvider');
  }

  return context;
}
