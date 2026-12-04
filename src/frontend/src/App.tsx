import { NavLink, Route, Routes } from 'react-router-dom';
import { buyerId } from './api';
import { useCart } from './cart';
import CatalogPage from './pages/CatalogPage';
import ProductPage from './pages/ProductPage';
import CartPage from './pages/CartPage';
import OrdersPage from './pages/OrdersPage';
import AnalyticsPage from './pages/AnalyticsPage';
import LabPage from './pages/LabPage';

export default function App() {
  const { cart } = useCart();
  const count = cart?.itemCount ?? 0;
  const buyer = buyerId();

  return (
    <div className="app">
      <header className="topbar">
        <div className="topbar-inner">
          <NavLink to="/" className="brand">
            <span className="brand-mark">AM</span>
            <span>
              <strong>AgriMarché</strong>
              <small>Vivriers de l'Adamaoua</small>
            </span>
          </NavLink>
          <nav className="nav">
            <NavLink to="/" end>
              Catalogue
            </NavLink>
            <NavLink to="/commandes">Commandes</NavLink>
            <NavLink to="/tableau-de-bord">Tableau de bord</NavLink>
            <NavLink to="/laboratoire">Laboratoire</NavLink>
            <NavLink to="/panier" className="cart-link">
              Panier
              {count > 0 && <span className="badge">{count}</span>}
            </NavLink>
          </nav>
        </div>
        <div className="buyer-bar">
          <span>
            Acheteur de démonstration : <code>{buyer}</code>
          </span>
          <span>MongoDB + Redis · IFT533</span>
        </div>
      </header>

      <main>
        <Routes>
          <Route path="/" element={<CatalogPage />} />
          <Route path="/produits/:id" element={<ProductPage />} />
          <Route path="/panier" element={<CartPage />} />
          <Route path="/commandes" element={<OrdersPage />} />
          <Route path="/tableau-de-bord" element={<AnalyticsPage />} />
          <Route path="/laboratoire" element={<LabPage />} />
          <Route path="*" element={<CatalogPage />} />
        </Routes>
      </main>

      <footer className="footer">
        <p>
          AgriMarché — projet IFT533 (bases non structurées), MongoDB 8 (jeu de répliques, transactions
          multi-documents) et Redis 7.4 (cache, paniers, classements). Données fictives.
        </p>
      </footer>
    </div>
  );
}
