import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, categoryEmoji, money } from '../api';
import { useCart } from '../cart';

const SHIPPING = 1500;
const FREE_SHIPPING = 25000;

export default function CartPage() {
  const { cart, setQuantity, remove, clear, refresh } = useCart();
  const navigate = useNavigate();
  const [form, setForm] = useState({
    buyerName: '',
    buyerCity: 'Yaoundé',
    phone: '',
    provider: 'MTN-MOMO',
  });
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const subtotal = cart?.subtotal ?? 0;
  const shipping = cart && cart.items.length > 0 ? (subtotal >= FREE_SHIPPING ? 0 : SHIPPING) : 0;

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    setSubmitting(true);
    setError('');
    try {
      const order = await api.placeOrder(form);
      await refresh();
      navigate('/commandes', {
        state: { message: `Commande ${order.id} confirmée · paiement ${order.payment.reference}` },
      });
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setSubmitting(false);
    }
  };

  if (!cart || cart.items.length === 0) {
    return (
      <div className="page">
        <h1>Panier</h1>
        <div className="empty">
          <h3>Votre panier est vide</h3>
          <p>Les paniers expirent après 30 minutes d'inactivité (TTL Redis).</p>
          <Link className="btn btn-primary" to="/">
            Découvrir le catalogue
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="page">
      <div className="panel-head">
        <h1>Panier</h1>
        <span className="muted">
          Expire dans {Math.max(0, Math.round(cart.ttlSeconds / 60))} min · {cart.itemCount} article(s)
        </span>
      </div>

      <div className="cart-layout">
        <section className="panel">
          {cart.items.map((line) => (
            <div className="cart-line" key={line.productId}>
              <span className={`cart-thumb cat-${line.category}`}>{categoryEmoji[line.category] ?? '🌾'}</span>
              <div className="cart-line-main">
                <Link to={`/produits/${line.productId}`}>{line.name}</Link>
                <span className="muted small">
                  {line.producerName} · {line.packaging} · {money(line.unitPrice)} / {line.unit}
                </span>
              </div>
              <div className="qty">
                <button onClick={() => setQuantity(line.productId, Math.max(0, line.quantity - 1))}>−</button>
                <span>{line.quantity}</span>
                <button
                  disabled={line.quantity >= line.stock}
                  onClick={() => setQuantity(line.productId, line.quantity + 1)}
                >
                  +
                </button>
              </div>
              <strong className="line-total">{money(line.lineTotal)}</strong>
              <button className="link-danger" onClick={() => remove(line.productId)}>
                Retirer
              </button>
            </div>
          ))}
          <button className="btn btn-ghost" onClick={() => clear()}>
            Vider le panier
          </button>
        </section>

        <aside className="panel checkout">
          <h2>Paiement Mobile Money</h2>
          <form onSubmit={submit}>
            <label>
              Nom complet
              <input
                required
                value={form.buyerName}
                onChange={(event) => setForm({ ...form, buyerName: event.target.value })}
                placeholder="Ex. Aïssatou Bello"
              />
            </label>
            <label>
              Ville de livraison
              <select
                value={form.buyerCity}
                onChange={(event) => setForm({ ...form, buyerCity: event.target.value })}
              >
                {['Yaoundé', 'Douala', 'Ngaoundéré', 'Garoua', 'Bamenda'].map((city) => (
                  <option key={city}>{city}</option>
                ))}
              </select>
            </label>
            <label>
              Numéro Mobile Money
              <input
                required
                value={form.phone}
                onChange={(event) => setForm({ ...form, phone: event.target.value })}
                placeholder="6 99 11 22 33"
              />
            </label>
            <label>
              Opérateur
              <select value={form.provider} onChange={(event) => setForm({ ...form, provider: event.target.value })}>
                <option value="MTN-MOMO">MTN MoMo</option>
                <option value="ORANGE-MONEY">Orange Money</option>
              </select>
            </label>

            <dl className="totals">
              <div>
                <dt>Sous-total</dt>
                <dd>{money(subtotal)}</dd>
              </div>
              <div>
                <dt>Livraison</dt>
                <dd>{shipping === 0 ? 'Offerte' : money(shipping)}</dd>
              </div>
              <div className="grand">
                <dt>Total à payer</dt>
                <dd>{money(subtotal + shipping)}</dd>
              </div>
            </dl>

            {error && <p className="alert">{error}</p>}

            <button className="btn btn-primary btn-block" disabled={submitting} type="submit">
              {submitting ? 'Paiement en cours…' : 'Payer et commander'}
            </button>
            <p className="muted small">
              Le stock est décrémenté dans une transaction MongoDB : si un produit manque, aucune commande
              n'est créée.
            </p>
          </form>
        </aside>
      </div>
    </div>
  );
}
