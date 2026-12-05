# Architecture

```
                        ┌──────────────────────────────┐
   Navigateur  ───────▶ │  Front-end React (nginx)     │
                        │  catalogue, panier, suivi,    │
                        │  tableau de bord, laboratoire │
                        └──────────────┬───────────────┘
                                       │ /api (proxy same-origin)
                                       ▼
                        ┌──────────────────────────────┐
                        │  API Spring Boot (Java 21)   │
                        │  Product / Cart / Order /    │
                        │  Analytics / Lab controllers │
                        └───────┬───────────────┬──────┘
                                │               │
              transactions      │               │ cache, TTL, ZSET, compteurs
              multi-documents   ▼               ▼
                 ┌──────────────────────┐   ┌──────────────────────┐
                 │ MongoDB 8.0          │   │ Redis 7.4            │
                 │ rs0 : 3 nœuds        │   │ cart:<acheteur>      │
                 │ mongo1 (primaire)    │   │ cache:daily-price:*  │
                 │ mongo2, mongo3       │   │ bestsellers:week:*   │
                 │ auth par keyFile     │   │ stats:carts/orders   │
                 └──────────────────────┘   └──────────────────────┘
```

Flux d'une commande :

1. `POST /api/cart/items` → hash Redis `cart:<acheteur>` + TTL 30 min.
2. `POST /api/orders` → lecture du panier, contrôle des stocks.
3. Transaction MongoDB : `findAndModify({_id, stock >= qty}, {$inc: {stock: -qty}})` pour
   chaque ligne, puis insertion de la commande. Échec d'une ligne ⇒ `abortTransaction`.
4. Après validation : suppression du panier, `ZINCRBY` du classement, compteur Redis,
   invalidation éventuelle du cache de prix.

Points de panne :

- primaire MongoDB arrêté → élection (~quelques secondes), le driver rejoue les écritures
  non confirmées selon le `writeConcern` (`scripts/panne.sh`) ;
- Redis indisponible → le cache et le panier sont perdus (données volatiles), le catalogue
  reste servi par MongoDB ; le panier expiré oblige l'acheteur à le recomposer (comportement
  attendu, documenté).
