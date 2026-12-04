import { useEffect, useState } from 'react';
import { api, categoryEmoji, categoryLabel, money } from '../api';
import type { BasketPoint, CategoryPoint, ConversionReport, Overview, Product, TopProduct } from '../types';

export default function AnalyticsPage() {
  const [overview, setOverview] = useState<Overview | null>(null);
  const [baskets, setBaskets] = useState<BasketPoint[]>([]);
  const [categories, setCategories] = useState<CategoryPoint[]>([]);
  const [conversion, setConversion] = useState<ConversionReport | null>(null);
  const [top, setTop] = useState<TopProduct[]>([]);
  const [lowStock, setLowStock] = useState<Product[]>([]);
  const [neverSold, setNeverSold] = useState<{ count: number; sample: Product[] } | null>(null);
  const [error, setError] = useState('');

  useEffect(() => {
    Promise.all([
      api.overview(),
      api.baskets(6),
      api.categories(),
      api.conversion(7),
      api.topWeek(8),
      api.lowStock(15),
      api.neverSold(5),
    ])
      .then(([o, b, c, cv, t, l, n]) => {
        setOverview(o);
        setBaskets(b);
        setCategories(c);
        setConversion(cv);
        setTop(t);
        setLowStock(l);
        setNeverSold(n);
      })
      .catch((e) => setError(e.message));
  }, []);

  const maxRevenue = Math.max(...categories.map((c) => c.revenue), 1);

  return (
    <div className="page">
      <div className="panel-head">
        <h1>Tableau de bord</h1>
        <span className="muted">Pipelines d'agrégation MongoDB et compteurs Redis</span>
      </div>
      {error && <p className="alert">{error}</p>}

      <section className="kpis">
        <div className="kpi">
          <span>Chiffre d'affaires 30 j</span>
          <strong>{money(overview?.revenue30d ?? 0)}</strong>
          <small className={overview && overview.weeklyGrowth >= 0 ? 'up' : 'down'}>
            {overview ? `${overview.weeklyGrowth >= 0 ? '+' : ''}${overview.weeklyGrowth} % sur 7 j` : '—'}
          </small>
        </div>
        <div className="kpi">
          <span>Commandes 30 j</span>
          <strong>{overview?.orders30d ?? 0}</strong>
          <small>panier moyen {money(overview?.averageBasket30d ?? 0)}</small>
        </div>
        <div className="kpi">
          <span>Produits actifs</span>
          <strong>{overview?.products ?? 0}</strong>
          <small>{overview?.producers ?? 0} producteurs</small>
        </div>
        <div className="kpi">
          <span>Conversion panier</span>
          <strong>{conversion ? `${conversion.conversionRate} %` : '—'}</strong>
          <small>
            {conversion ? `${conversion.orders} commandes / ${conversion.cartsCreated} paniers (7 j)` : ''}
          </small>
        </div>
      </section>

      <div className="two-col">
        <section className="panel">
          <div className="panel-head">
            <h2>Revenus par catégorie</h2>
            <span className="muted">prix × quantités vendues</span>
          </div>
          <div className="bars">
            {categories.map((row) => (
              <div className="bar-row" key={row.category}>
                <span className="bar-label">
                  {categoryEmoji[row.category] ?? '🌾'} {categoryLabel[row.category] ?? row.category}
                </span>
                <div className="bar-track">
                  <div className="bar-fill" style={{ width: `${Math.max(4, (row.revenue / maxRevenue) * 100)}%` }} />
                </div>
                <span className="bar-value">{money(row.revenue)}</span>
              </div>
            ))}
          </div>
        </section>

        <section className="panel">
          <div className="panel-head">
            <h2>Top ventes de la semaine</h2>
            <span className="muted">ensemble trié Redis</span>
          </div>
          <table className="table">
            <thead>
              <tr>
                <th>#</th>
                <th>Produit</th>
                <th>Producteur</th>
                <th>Qté</th>
              </tr>
            </thead>
            <tbody>
              {top.map((row, index) => (
                <tr key={row.productId}>
                  <td>{index + 1}</td>
                  <td>{row.name}</td>
                  <td className="muted">{row.producerName}</td>
                  <td>{row.quantity}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      </div>

      <section className="panel">
        <div className="panel-head">
          <h2>Panier moyen par mois</h2>
          <span className="muted">agrégation $group sur les commandes</span>
        </div>
        <table className="table">
          <thead>
            <tr>
              <th>Mois</th>
              <th>Commandes</th>
              <th>Chiffre d'affaires</th>
              <th>Panier moyen</th>
              <th>Lignes / commande</th>
            </tr>
          </thead>
          <tbody>
            {baskets.map((row) => (
              <tr key={row.month}>
                <td>{row.month}</td>
                <td>{row.orders}</td>
                <td>{money(row.revenue)}</td>
                <td>{money(row.avgBasket)}</td>
                <td>{row.avgItems}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>

      <div className="two-col">
        <section className="panel">
          <div className="panel-head">
            <h2>Stock faible (Q5)</h2>
            <span className="muted">index stock_1</span>
          </div>
          {lowStock.length === 0 ? (
            <p className="muted">Aucun produit sous le seuil.</p>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Produit</th>
                  <th>Région</th>
                  <th>Stock</th>
                </tr>
              </thead>
              <tbody>
                {lowStock.slice(0, 8).map((product) => (
                  <tr key={product.id}>
                    <td>{product.name}</td>
                    <td className="muted">{product.region}</td>
                    <td className={product.stock === 0 ? 'down' : ''}>{product.stock}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>

        <section className="panel">
          <div className="panel-head">
            <h2>Produits jamais vendus</h2>
            <span className="muted">{neverSold?.count ?? 0} produits</span>
          </div>
          {neverSold && neverSold.sample.length > 0 ? (
            <ul className="simple-list">
              {neverSold.sample.map((product) => (
                <li key={product.id}>
                  <span>{product.name}</span>
                  <span className="muted">{money(product.price)}</span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="muted">Tous les produits ont été vendus au moins une fois.</p>
          )}
          <p className="muted small">
            Compteur dénormalisé <code>soldTotal</code> : la requête ne parcourt aucune commande.
          </p>
        </section>
      </div>

      <section className="panel">
        <div className="panel-head">
          <h2>Conversion panier → commande</h2>
          <span className="muted">7 derniers jours</span>
        </div>
        <table className="table">
          <thead>
            <tr>
              <th>Jour</th>
              <th>Paniers créés</th>
              <th>Commandes issues du panier</th>
              <th>Conversion</th>
              <th>Commandes totales</th>
            </tr>
          </thead>
          <tbody>
            {(conversion?.daily ?? []).map((row) => (
              <tr key={row.day}>
                <td>{row.day}</td>
                <td>{row.carts}</td>
                <td>{row.ordersFromCarts}</td>
                <td>{row.conversion} %</td>
                <td className="muted">{row.orders}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
    </div>
  );
}
