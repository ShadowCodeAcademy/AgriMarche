import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, categoryEmoji, categoryLabel, money } from '../api';
import { useCart } from '../cart';
import type { Product, SearchResult, TopProduct } from '../types';

const initialFilters = {
  q: '',
  category: '',
  region: '',
  sort: 'popular',
  minPrice: '',
  maxPrice: '',
};

export default function CatalogPage() {
  const [meta, setMeta] = useState<{ categories: string[]; regions: string[] }>({ categories: [], regions: [] });
  const [filters, setFilters] = useState(initialFilters);
  const [page, setPage] = useState(0);
  const [result, setResult] = useState<SearchResult<Product> | null>(null);
  const [top, setTop] = useState<TopProduct[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [toast, setToast] = useState('');
  const { add } = useCart();

  useEffect(() => {
    api.filters().then(setMeta).catch(() => setMeta({ categories: [], regions: [] }));
    api.topWeek(6).then(setTop).catch(() => setTop([]));
  }, []);

  useEffect(() => {
    let active = true;
    const timer = setTimeout(() => {
      setLoading(true);
      api
        .searchProducts({ ...filters, page, size: 12 })
        .then((data) => {
          if (!active) return;
          setResult(data);
          setError('');
        })
        .catch((e) => active && setError(e.message))
        .finally(() => active && setLoading(false));
    }, 220);
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [filters, page]);

  const update = (patch: Partial<typeof initialFilters>) => {
    setPage(0);
    setFilters((current) => ({ ...current, ...patch }));
  };

  const addToCart = async (product: Product) => {
    try {
      await add(product.id, 1);
      setToast(`${product.name} ajouté au panier`);
      setTimeout(() => setToast(''), 2500);
    } catch (e) {
      setToast((e as Error).message);
    }
  };

  const totalPages = result ? Math.max(1, Math.ceil(result.total / result.size)) : 1;

  return (
    <div className="page">
      <section className="hero">
        <div className="hero-copy">
          <span className="eyebrow">Adamaoua → Yaoundé · Douala</span>
          <h1>Les récoltes de l'Adamaoua, livrées au juste prix.</h1>
          <p>
            Igname, maïs, oignon et pomme de terre : commandez directement auprès de 2 000 producteurs,
            payez par Mobile Money et suivez vos sacs jusqu'à la ville.
          </p>
          <div className="hero-search">
            <input
              value={filters.q}
              onChange={(event) => update({ q: event.target.value })}
              placeholder="Rechercher « igname blanche », « oignon violet »…"
              aria-label="Recherche plein texte"
            />
            <span className="search-hint">Recherche plein texte MongoDB</span>
          </div>
          <div className="chips">
            <button
              className={filters.category === '' ? 'chip chip-on' : 'chip'}
              onClick={() => update({ category: '' })}
            >
              Tout
            </button>
            {meta.categories.map((category) => (
              <button
                key={category}
                className={filters.category === category ? 'chip chip-on' : 'chip'}
                onClick={() => update({ category })}
              >
                {categoryEmoji[category] ?? '🌾'} {categoryLabel[category] ?? category}
              </button>
            ))}
          </div>
        </div>
        <aside className="hero-card">
          <h3>Top ventes de la semaine</h3>
          <p className="muted">Classement servi par un ensemble trié Redis (Q4).</p>
          {top.length === 0 ? (
            <p className="muted">Pas encore de ventes cette semaine.</p>
          ) : (
            <ol className="top-list">
              {top.map((item, index) => (
                <li key={item.productId}>
                  <span className="rank">{index + 1}</span>
                  <span className="top-name">{item.name}</span>
                  <span className="top-qty">{item.quantity} kg</span>
                </li>
              ))}
            </ol>
          )}
        </aside>
      </section>

      <section className="toolbar">
        <label>
          Région
          <select value={filters.region} onChange={(event) => update({ region: event.target.value })}>
            <option value="">Toutes</option>
            {meta.regions.map((region) => (
              <option key={region} value={region}>
                {region}
              </option>
            ))}
          </select>
        </label>
        <label>
          Tri
          <select value={filters.sort} onChange={(event) => update({ sort: event.target.value })}>
            <option value="popular">Les plus vendus</option>
            <option value="price_asc">Prix croissant</option>
            <option value="price_desc">Prix décroissant</option>
            <option value="recent">Nouveautés</option>
            <option value="rating">Mieux notés</option>
          </select>
        </label>
        <label>
          Prix min
          <input
            type="number"
            min={0}
            value={filters.minPrice}
            onChange={(event) => update({ minPrice: event.target.value })}
            placeholder="0"
          />
        </label>
        <label>
          Prix max
          <input
            type="number"
            min={0}
            value={filters.maxPrice}
            onChange={(event) => update({ maxPrice: event.target.value })}
            placeholder="2000"
          />
        </label>
        <div className="toolbar-spacer" />
        <span className="muted">
          {result ? `${result.total} produits · ${result.tookMs} ms` : 'chargement…'}
        </span>
      </section>

      {error && <p className="alert">{error}</p>}

      {loading && !result ? (
        <p className="muted">Chargement du catalogue…</p>
      ) : result && result.items.length === 0 ? (
        <div className="empty">
          <h3>Aucun produit ne correspond à cette recherche</h3>
          <p>Essayez « igname », « maïs » ou retirez un filtre.</p>
        </div>
      ) : (
        <section className="grid">
          {result?.items.map((product) => (
            <article className="card" key={product.id}>
              <Link to={`/produits/${product.id}`} className={`thumb cat-${product.category}`}>
                <span>{categoryEmoji[product.category] ?? '🌾'}</span>
              </Link>
              <div className="card-body">
                <span className="tag">{categoryLabel[product.category] ?? product.category}</span>
                <h3>
                  <Link to={`/produits/${product.id}`}>{product.name}</Link>
                </h3>
                <p className="muted small">
                  {product.producerName} · {product.city} ({product.region})
                </p>
                <div className="card-meta">
                  <strong>{money(product.price)}</strong>
                  <span className="muted">/ {product.unit}</span>
                </div>
                <div className="card-meta">
                  <span className={product.stock > 15 ? 'stock ok' : product.stock > 0 ? 'stock warn' : 'stock out'}>
                    {product.stock > 0 ? `${product.stock} ${product.unit} en stock` : 'Rupture'}
                  </span>
                  <span className="rating">
                    ★ {product.ratingAvg ? product.ratingAvg.toFixed(1) : '—'}
                    <small> ({product.ratingCount})</small>
                  </span>
                </div>
                <button className="btn btn-primary" disabled={product.stock === 0} onClick={() => addToCart(product)}>
                  {product.stock === 0 ? 'Indisponible' : 'Ajouter au panier'}
                </button>
              </div>
            </article>
          ))}
        </section>
      )}

      {result && result.total > result.size && (
        <div className="pager">
          <button className="btn" disabled={page === 0} onClick={() => setPage((p) => Math.max(0, p - 1))}>
            ← Précédent
          </button>
          <span>
            Page {page + 1} / {totalPages}
          </span>
          <button
            className="btn"
            disabled={page + 1 >= totalPages}
            onClick={() => setPage((p) => p + 1)}
          >
            Suivant →
          </button>
        </div>
      )}

      {toast && <div className="toast">{toast}</div>}
    </div>
  );
}
