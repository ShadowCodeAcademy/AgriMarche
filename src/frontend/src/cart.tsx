import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { api, buyerId } from './api';
import type { CartView } from './types';

type CartContextValue = {
  cart: CartView | null;
  loading: boolean;
  add: (productId: string, quantity?: number) => Promise<void>;
  setQuantity: (productId: string, quantity: number) => Promise<void>;
  remove: (productId: string) => Promise<void>;
  clear: () => Promise<void>;
  refresh: () => Promise<void>;
};

const CartContext = createContext<CartContextValue | null>(null);

export function CartProvider({ children }: { children: ReactNode }) {
  const [cart, setCart] = useState<CartView | null>(null);
  const [loading, setLoading] = useState(true);

  const refresh = useCallback(async () => {
    try {
      const value = await api.cart();
      setCart(value);
    } catch {
      setCart(null);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const add = useCallback(async (productId: string, quantity = 1) => {
    setCart(await api.addToCart(productId, quantity));
  }, []);

  const setQuantity = useCallback(async (productId: string, quantity: number) => {
    setCart(await api.setQuantity(productId, quantity));
  }, []);

  const remove = useCallback(async (productId: string) => {
    setCart(await api.removeItem(productId));
  }, []);

  const clear = useCallback(async () => {
    setCart(await api.clearCart());
  }, []);

  return (
    <CartContext.Provider value={{ cart, loading, add, setQuantity, remove, clear, refresh }}>
      {children}
    </CartContext.Provider>
  );
}

export function useCart(): CartContextValue {
  const context = useContext(CartContext);
  if (!context) {
    throw new Error('useCart doit etre utilise dans CartProvider');
  }
  return context;
}

export { buyerId };
