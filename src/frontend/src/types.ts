export type Product = {
  id: string;
  producerId: string;
  producerName: string;
  region: string;
  city: string;
  name: string;
  category: string;
  variety: string;
  unit: string;
  packaging: string;
  photos: string[];
  price: number;
  oldPrice?: number;
  stock: number;
  description: string;
  attributes: Record<string, string>;
  ratingAvg: number;
  ratingCount: number;
  soldTotal: number;
  active: boolean;
  createdAt: string;
};

export type CartLine = {
  productId: string;
  name: string;
  category: string;
  unit: string;
  packaging: string;
  photo?: string;
  producerId: string;
  producerName: string;
  region: string;
  unitPrice: number;
  quantity: number;
  stock: number;
  lineTotal: number;
};

export type CartView = {
  buyerId: string;
  items: CartLine[];
  subtotal: number;
  itemCount: number;
  ttlSeconds: number;
};

export type OrderItem = {
  productId: string;
  name: string;
  producerId: string;
  producerName: string;
  category: string;
  unit: string;
  quantity: number;
  unitPrice: number;
  lineTotal: number;
};

export type Order = {
  id: string;
  buyerId: string;
  buyerName: string;
  buyerCity: string;
  items: OrderItem[];
  total: number;
  shippingFee: number;
  status: string;
  payment: {
    provider: string;
    phone: string;
    status: string;
    reference: string;
    amount: number;
    paidAt: string;
  };
  createdAt: string;
};

export type Review = {
  id: string;
  productId: string;
  productName: string;
  buyerId: string;
  buyerName: string;
  rating: number;
  comment: string;
  createdAt: string;
};

export type SearchResult<T> = {
  items: T[];
  total: number;
  page: number;
  size: number;
  tookMs: number;
};

export type DailyPrice = {
  productId: string;
  price: number;
  cached: boolean;
  computedAt: string;
  ttlSeconds: number;
};

export type TopProduct = {
  productId: string;
  name: string;
  category: string;
  unit: string;
  price: number;
  stock: number;
  producerName: string;
  quantity: number;
};

export type Overview = {
  producers: number;
  products: number;
  orders: number;
  revenue30d: number;
  orders30d: number;
  averageBasket30d: number;
  weeklyGrowth: number;
};

export type BasketPoint = {
  month: string;
  orders: number;
  revenue: number;
  avgBasket: number;
  avgItems: number;
};

export type CategoryPoint = {
  category: string;
  products: number;
  stock: number;
  revenue: number;
};

export type ConversionReport = {
  cartsCreated: number;
  orders: number;
  conversionRate: number;
  daily: {
    day: string;
    carts: number;
    ordersFromCarts: number;
    conversion: number;
    orders: number;
    revenue: number;
  }[];
};

export type LabReport = {
  mode: string;
  buyers: number;
  initialStock: number;
  successfulOrders: number;
  failedOrders: number;
  remainingStock: number;
  soldQuantity: number;
  oversold: boolean;
  durationMs: number;
  explanation: string;
};

export type ExplainReport = {
  label: string;
  documentsExamined: number;
  keysExamined: number;
  returned: number;
  executionTimeMs: number;
  winningStage: string;
  indexUsed?: string;
};

export type BenchReport = {
  target: string;
  withoutIndex: ExplainReport;
  withIndex: ExplainReport;
  docsRatio: number;
  timeRatio: number;
  conclusion: string;
};

export type OrderRaceReport = {
  productId: string;
  buyers: number;
  initialStock: number;
  confirmedOrders: number;
  rejectedOrders: number;
  remainingStock: number;
  durationMs: number;
  orderIds: string[];
  conclusion: string;
};
