import type {
  BasketPoint,
  BenchReport,
  CartView,
  CategoryPoint,
  ConversionReport,
  DailyPrice,
  LabReport,
  Order,
  OrderRaceReport,
  Overview,
  Product,
  Review,
  SearchResult,
  TopProduct,
} from './types';

const BASE = import.meta.env.VITE_API_URL ?? '';

const BUYER_KEY = 'agrimarche.buyerId';

export function buyerId(): string {
  let id = localStorage.getItem(BUYER_KEY);
  if (!id) {
    id = 'b-' + Math.random().toString(36).slice(2, 10);
    localStorage.setItem(BUYER_KEY, id);
  }
  return id;
}

export class ApiError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(BASE + path, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      'X-Buyer-Id': buyerId(),
      ...(init?.headers ?? {}),
    },
  });
  if (!response.ok) {
    const body = await response.json().catch(() => ({ message: `Erreur ${response.status}` }));
    throw new ApiError(response.status, body.message ?? `Erreur ${response.status}`);
  }
  return (await response.json()) as T;
}

function query(params: Record<string, string | number | undefined>): string {
  const search = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== '') {
      search.set(key, String(value));
    }
  });
  const text = search.toString();
  return text ? `?${text}` : '';
}

export type SearchParams = {
  q?: string;
  category?: string;
  region?: string;
  minPrice?: string;
  maxPrice?: string;
  sort?: string;
  page?: number;
  size?: number;
};

export const api = {
  searchProducts: (params: SearchParams) =>
    request<SearchResult<Product>>('/api/products' + query(params as Record<string, string | number | undefined>)),

  getProduct: (id: string) => request<Product>(`/api/products/${id}`),

  dailyPrice: (id: string) => request<DailyPrice>(`/api/products/${id}/daily-price`),

  topWeek: (limit = 8) => request<TopProduct[]>(`/api/products/top-week?limit=${limit}`),

  lowStock: (threshold = 10) => request<Product[]>(`/api/products/low-stock?threshold=${threshold}`),

  filters: () => request<{ categories: string[]; regions: string[]; sorts: string[] }>('/api/meta/filters'),

  reviews: (productId: string, page = 0, size = 10) =>
    request<SearchResult<Review>>(`/api/products/${productId}/reviews?page=${page}&size=${size}`),

  addReview: (productId: string, rating: number, comment: string, name: string) =>
    request<Review>(`/api/products/${productId}/reviews`, {
      method: 'POST',
      body: JSON.stringify({ rating, comment, buyerName: name }),
    }),

  cart: () => request<CartView>('/api/cart'),

  addToCart: (productId: string, quantity: number) =>
    request<CartView>('/api/cart/items', {
      method: 'POST',
      body: JSON.stringify({ productId, quantity }),
    }),

  setQuantity: (productId: string, quantity: number) =>
    request<CartView>(`/api/cart/items/${productId}?quantity=${quantity}`, { method: 'PUT' }),

  removeItem: (productId: string) => request<CartView>(`/api/cart/items/${productId}`, { method: 'DELETE' }),

  clearCart: () => request<CartView>('/api/cart', { method: 'DELETE' }),

  placeOrder: (payload: { buyerName: string; buyerCity: string; phone: string; provider: string }) =>
    request<Order>('/api/orders', { method: 'POST', body: JSON.stringify(payload) }),

  orders: (page = 0, size = 20) => request<SearchResult<Order>>(`/api/orders?page=${page}&size=${size}`),

  overview: () => request<Overview>('/api/analytics/overview'),

  baskets: (months = 6) => request<BasketPoint[]>(`/api/analytics/baskets?months=${months}`),

  categories: () => request<CategoryPoint[]>('/api/analytics/categories'),

  conversion: (days = 7) => request<ConversionReport>(`/api/analytics/conversion?days=${days}`),

  neverSold: (sample = 6) =>
    request<{ count: number; sample: Product[] }>(`/api/analytics/never-sold?sample=${sample}`),

  labConcurrency: (mode: 'naive' | 'safe', buyers = 20) =>
    request<LabReport>(`/api/lab/concurrency?mode=${mode}&buyers=${buyers}`, { method: 'POST' }),

  labOrderRace: (buyers = 8) => request<OrderRaceReport>(`/api/lab/orders?buyers=${buyers}`, { method: 'POST' }),

  bench: (target: 'stock' | 'category') => request<BenchReport>(`/api/lab/bench?target=${target}`),
};

export const money = (value: number) => `${new Intl.NumberFormat('fr-FR').format(Math.round(value))} FCFA`;

export const categoryEmoji: Record<string, string> = {
  igname: '🍠',
  mais: '🌽',
  oignon: '🧅',
  'pomme-de-terre': '🥔',
  niebe: '🫘',
  arachide: '🥜',
};

export const categoryLabel: Record<string, string> = {
  igname: 'Igname',
  mais: 'Maïs',
  oignon: 'Oignon',
  'pomme-de-terre': 'Pomme de terre',
  niebe: 'Niébé',
  arachide: 'Arachide',
};
