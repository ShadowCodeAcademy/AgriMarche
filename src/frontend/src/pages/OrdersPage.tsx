import { useEffect, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { api, money } from '../api';
import type { Order } from '../types';

const statusLabel: Record<string, string> = {
  PAID: 'Payée',
  DELIVERED: 'Livrée',
  CANCELLED: 'Annulée',
  PENDING: 'En attente',
};

export default function OrdersPage() {
  const location = useLocation();
  const message = (location.state as { message?: string } | null)?.message;
  const [orders, setOrders] = useState<Order[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    api
      .orders()
      .then((data) => setOrders(data.items))
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false));
  }, []);

  return (
    <div className="page">
      <h1>Mes commandes</h1>
      {message && <p className="alert alert-success">{message}</p>}
      {error && <p className="alert">{error}</p>}

      {loading ? (
        <p className="muted">Chargement…</p>
      ) : orders.length === 0 ? (
        <div className="empty">
          <h3>Aucune commande pour cet identifiant acheteur</h3>
          <p>Ajoutez un produit au panier puis validez le paiement Mobile Money.</p>
          <Link className="btn btn-primary" to="/">
            Parcourir le catalogue
          </Link>
        </div>
      ) : (
        <section className="orders">
          {orders.map((order) => (
            <article className="panel order" key={order.id}>
              <header>
                <div>
                  <strong>Commande {order.id}</strong>
                  <p className="muted small">
                    {new Date(order.createdAt).toLocaleString('fr-FR')} · {order.buyerCity} ·{' '}
                    {order.payment?.provider} ({order.payment?.reference})
                  </p>
                </div>
                <span className={`status status-${order.status.toLowerCase()}`}>
                  {statusLabel[order.status] ?? order.status}
                </span>
              </header>
              <ul className="order-items">
                {order.items.map((item) => (
                  <li key={item.productId}>
                    <span>
                      {item.name} <small className="muted">({item.producerName})</small>
                    </span>
                    <span className="muted">
                      {item.quantity} {item.unit} × {money(item.unitPrice)}
                    </span>
                    <strong>{money(item.lineTotal)}</strong>
                  </li>
                ))}
              </ul>
              <footer>
                <span className="muted small">Livraison {order.shippingFee === 0 ? 'offerte' : money(order.shippingFee)}</span>
                <strong>Total {money(order.total)}</strong>
              </footer>
            </article>
          ))}
        </section>
      )}
    </div>
  );
}
