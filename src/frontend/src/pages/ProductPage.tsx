import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError, api, categoryEmoji, categoryLabel, money } from '../api';
import { useCart } from '../cart';
import type { DailyPrice, Product, Review } from '../types';

export default function ProductPage() {
  const { id = '' } = useParams();
  const { add } = useCart();
  const [product, setProduct] = useState<Product | null>(null);
  const [reviews, setReviews] = useState<Review[]>([]);
  const [quantity, setQuantity] = useState(1);
  const [daily, setDaily] = useState<DailyPrice | null>(null);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const [rating, setRating] = useState(5);
  const [comment, setComment] = useState('');
  const [name, setName] = useState('');

  useEffect(() => {
    let active = true;
    setProduct(null);
    api
      .getProduct(id)
      .then((value) => active && setProduct(value))
      .catch((e) => active && setError(e.message));
    api
      .reviews(id)
      .then((value) => active && setReviews(value.items))
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [id]);

  const addToCart = async () => {
    if (!product) return;
    try {
      await add(product.id, quantity);
      setMessage(`${quantity} ${product.unit} de ${product.name} ajouté(s) au panier`);
    } catch (e) {
      setMessage((e as Error).message);
    }
  };

  const checkPrice = async () => {
    try {
      setDaily(await api.dailyPrice(id));
    } catch (e) {
      setMessage((e as Error).message);
    }
  };

  const submitReview = async (event: React.FormEvent) => {
    event.preventDefault();
    try {
      const created = await api.addReview(id, rating, comment, name || 'Acheteur');
      setReviews((current) => [created, ...current]);
      setComment('');
      setError('');
      setMessage('Merci, votre avis est enregistré.');
    } catch (e) {
      setMessage(e instanceof ApiError ? e.message : 'Impossible d’enregistrer cet avis');
    }
  };

  if (!product) {
    return (
      <div className="page">
        <p className="muted">{error || 'Chargement du produit…'}</p>
        <Link to="/" className="btn">
          ← Retour au catalogue
        </Link>
      </div>
    );
  }

  return (
    <div className="page">
      <Link to="/" className="back-link">
        ← Catalogue
      </Link>

      <section className="product">
        <div className={`product-visual cat-${product.category}`}>
          <span>{categoryEmoji[product.category] ?? '🌾'}</span>
        </div>
        <div className="product-info">
          <span className="tag">{categoryLabel[product.category] ?? product.category}</span>
          <h1>{product.name}</h1>
          <p className="muted">
            {product.producerName} · {product.city} ({product.region})
          </p>
          <div className="price-line">
            <strong>{money(product.price)}</strong>
            <span className="muted">/ {product.unit}</span>
            {product.oldPrice ? <s className="muted">{money(product.oldPrice)}</s> : null}
          </div>
          <p className="muted small">
            Conditionnement : {product.packaging} · Vendu par {product.producerName}
          </p>
          <p>{product.description}</p>

          <dl className="attributes">
            {Object.entries(product.attributes ?? {}).map(([key, value]) => (
              <div key={key}>
                <dt>{key}</dt>
                <dd>{String(value)}</dd>
              </div>
            ))}
            <div>
              <dt>stock</dt>
              <dd>{product.stock} {product.unit}</dd>
            </div>
            <div>
              <dt>ventes</dt>
              <dd>{product.soldTotal} {product.unit}</dd>
            </div>
          </dl>

          <div className="buy-row">
            <input
              type="number"
              min={1}
              max={Math.max(product.stock, 1)}
              value={quantity}
              onChange={(event) => setQuantity(Math.max(1, Number(event.target.value)))}
              aria-label="Quantité"
            />
            <button className="btn btn-primary" disabled={product.stock === 0} onClick={addToCart}>
              {product.stock === 0 ? 'Indisponible' : 'Ajouter au panier'}
            </button>
            <button className="btn" onClick={checkPrice} title="Vérifier le cache Redis du prix du jour">
              Prix du jour
            </button>
          </div>
          {daily && (
            <p className="muted small">
              Prix du jour : {money(daily.price)} · {daily.cached ? 'servi depuis le cache Redis' : 'calculé puis mis en cache'} ·
              TTL {Math.round(daily.ttlSeconds / 60)} min
            </p>
          )}
          {message && <p className="alert alert-soft">{message}</p>}
        </div>
      </section>

      <section className="panel">
        <div className="panel-head">
          <h2>Avis des acheteurs</h2>
          <span className="muted">
            {product.ratingCount === 0 ? 'Pas encore noté' : `★ ${product.ratingAvg.toFixed(1)} sur ${product.ratingCount} avis`}
          </span>
        </div>
        <div className="reviews">
          {reviews.length === 0 ? (
            <p className="muted">Aucun avis pour ce produit.</p>
          ) : (
            reviews.map((review) => (
              <article key={review.id} className="review">
                <header>
                  <strong>{review.buyerName}</strong>
                  <span className="rating">{'★'.repeat(review.rating)}{'☆'.repeat(5 - review.rating)}</span>
                </header>
                <p>{review.comment}</p>
                <small className="muted">{new Date(review.createdAt).toLocaleDateString('fr-FR')}</small>
              </article>
            ))
          )}
        </div>

        <form className="review-form" onSubmit={submitReview}>
          <h3>Donner mon avis</h3>
          <p className="muted small">
            Seuls les acheteurs ayant commandé ce produit peuvent le noter (vérification côté serveur).
          </p>
          <div className="form-row">
            <label>
              Votre nom
              <input value={name} onChange={(event) => setName(event.target.value)} placeholder="Acheteur" />
            </label>
            <label>
              Note
              <select value={rating} onChange={(event) => setRating(Number(event.target.value))}>
                {[5, 4, 3, 2, 1].map((value) => (
                  <option key={value} value={value}>
                    {value} / 5
                  </option>
                ))}
              </select>
            </label>
          </div>
          <label>
            Commentaire
            <textarea value={comment} onChange={(event) => setComment(event.target.value)} rows={3} />
          </label>
          <button className="btn btn-primary" type="submit">
            Publier l’avis
          </button>
        </form>
      </section>
    </div>
  );
}
