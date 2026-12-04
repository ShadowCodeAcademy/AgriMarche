<<<<<<< HEAD
# AgriMarché — place de marché des produits vivriers

**IFT533 – Bases de données non structurées (NoSQL)** · Licence 3 Génie Logiciel · IUT de Ngaoundéré · 2026-2027
Sujet **P01** : MongoDB + Redis · accent **transaction multi-documents et cache**.

Des producteurs de l'Adamaoua (Ngaoundéré, Meiganga, Tibati, Banyo) vendent ignames, maïs,
oignons et pommes de terre à des acheteurs de Yaoundé et Douala. La plateforme publie les
offres, gère les paniers et les commandes, simule le paiement Mobile Money et affiche un
tableau de bord aux producteurs.

- **Back-end** : Java 21, Spring Boot 3.3, Spring Data MongoDB / Redis, Maven
- **Front-end** : React 18 + TypeScript + Vite (interface responsive en français)
- **Bases** : MongoDB 8.0 (jeu de répliques 3 nœuds, transactions) et Redis 7.4 (cache, paniers, classements)
- **Déploiement** : Docker Compose, aucun fichier de données versionné (tout est généré, graine fixe)

Schéma des composants et flux d'une commande : [`docs/modele/architecture.md`](docs/modele/architecture.md).

---

## 1. Démarrage en 4 commandes (E12)

Prérequis : **Git**, **Docker** (avec le plugin Compose). Rien d'autre.

```bash
git clone <url-du-depot> ift533-2026-p01-agrimarche && cd ift533-2026-p01-agrimarche
cp .env.example .env          # 1. secrets locaux (valeurs de démonstration)
./scripts/init.sh             # 2. bases + jeu de répliques + utilisateurs + application
./scripts/seed.sh             # 3. génération des données (2 000 / 10 000 / 200 000)
./scripts/demo.sh             # 4. rejoue toute la démonstration dans le terminal
```

Puis ouvrir **http://localhost:3000** (front-end) et **http://localhost:8080/api/products** (API).

Pour une démonstration rapide (≈ 10 s de génération) :

```bash
SEED_ORDERS=5000 SEED_PRODUCTS=800 SEED_PRODUCERS=100 ./scripts/seed.sh
```

> `init.sh` est idempotent : il peut être relancé sans perdre les volumes.
> `seed.sh` **vide** les collections avant de régénérer (données fictives uniquement).

### Sans Docker (développement)

```bash
# MongoDB en jeu de répliques (transactions obligatoires) + Redis
mongod --replSet rs0 --dbpath /tmp/agrimarche --port 27017 &
redis-server --port 6379 &

# API
cd src/backend && mvn spring-boot:run
# ou : mvn -DskipTests package && java -jar target/agrimarche.jar

# Front-end
cd src/frontend && npm install && npm run dev   # http://localhost:5173
```

---

## 2. Structure du dépôt (conforme au sujet)

```
.
├── README.md
├── docker-compose.yml          # MongoDB x3, Redis, API, front-end, service de seed
├── .env.example                # variables attendues, sans valeur secrète
├── data/
│   ├── generator/seed.sh       # wrapper du générateur
│   ├── samples/*.json          # exemples de documents (schéma)
│   └── README.md
├── src/
│   ├── backend/                # Java 21 / Spring Boot (API REST + générateur)
│   └── frontend/               # React + TypeScript + Vite
├── scripts/
│   ├── init.sh                 # socle : réplique, utilisateurs, démarrage
│   ├── seed.sh                 # génération reproductible
│   ├── demo.sh                 # démonstration complète (E10)
│   ├── bench.sh                # mesures avant / après index (E8)
│   └── panne.sh                # arrêt du primaire, élection, écritures perdues (E4)
├── tests/
│   ├── api.sh                  # tests HTTP de bout en bout
│   ├── api.http                # mêmes appels en REST Client
│   └── README.md
└── docs/
    ├── modele/                 # modèle de données, requêtes, index
    ├── rapport/                # rapport.md + rapport.pdf
    └── presentation/           # presentation.pptx + presentation.pdf
```

---

## 3. Fonctionnalités (F1–F6)

| # | Fonctionnalité | Implémentation |
| --- | --- | --- |
| **F1** | Catalogue à attributs variables | Collection `products` polymorphe : `attributes` libre selon la catégorie (calibre, taux d'humidité, séchage…) |
| **F2** | Recherche plein texte + filtres | Index `text` français sur `name`, `description`, `variety`, `category` + filtres catégorie / région / fourchette de prix / tri / pagination |
| **F3** | Panier Redis expirant | Hash `cart:<acheteur>`, TTL glissant **30 min** rafraîchi à chaque modification ; panier jamais stocké en MongoDB |
| **F4** | Commande multi-produits, stock atomique | Transaction MongoDB multi-documents (writeConcern `majority`) : `findAndModify` conditionnel `stock >= quantité` + insertion de la commande, ou rien |
| **F5** | Prix du jour en cache | `cache:daily-price:<produit>` (TTL 2 h), **invalidé** à chaque modification de prix (`PATCH /api/products/{id}/price`) |
| **F6** | Avis et notes | Collection `reviews`, unicité (produit, acheteur), achat vérifié, moyenne recalculée par mise à jour en pipeline atomique |

---

## 4. Les requêtes métier (E2)

| # | Requête | Endpoint | Mécanisme |
| --- | --- | --- | --- |
| **Q1** | Produits d'une catégorie triés par prix | `GET /api/products?category=igname&sort=price_asc` | index `category_1_price_1` |
| **Q2** | Commandes d'un acheteur | `GET /api/orders?id=<acheteur>` | index `buyerId_1_createdAt_-1` |
| **Q3** | Ventes mensuelles d'un producteur | `GET /api/producers/{id}/sales` | pipeline `$unwind` + `$group` |
| **Q4** | 10 produits les plus vendus de la semaine | `GET /api/products/top-week` | ensemble trié Redis `bestsellers:week:AAAA-Www` |
| **Q5** | Produits en stock faible | `GET /api/products/low-stock?threshold=15` | index `stock_1` |
| Q6 | Chiffre d'affaires par producteur et par mois | `GET /api/analytics/revenue` | pipeline `$unwind` / `$group` / `$dateToString` |
| Q7 | Panier moyen et lignes par commande | `GET /api/analytics/baskets` | `$avg` sur `$size` des lignes |
| Q8 | Taux de conversion panier → commande | `GET /api/analytics/conversion` | compteurs Redis journaliers + commandes |
| Q9 | Produits jamais vendus | `GET /api/analytics/never-sold` | compteur dénormalisé `soldTotal` |
| Q10 | Avis d'un produit / note moyenne | `GET /api/products/{id}/reviews` | index `productId_1_createdAt_-1` |
| Q11 | Produits d'un producteur | `GET /api/producers/{id}/products` | index `producerId_1_createdAt_-1` |
| Q12 | Commandes contenant un produit | index `items.producerId_1_createdAt_-1` (multikey) | — |

Le détail du raisonnement (Q → agrégat → index) est dans [`docs/modele/modele.md`](docs/modele/modele.md).

---

## 5. Modèle de données (résumé)

```
producers  (2 000)                       products  (10 000)
┌──────────────────────────┐             ┌────────────────────────────────────┐
│ _id: "prod-00017"        │             │ _id: "p-000042"                    │
│ name, region, city       │◀──copie─────│ producerId, producerName, region   │  ← dénormalisation
│ phone, cooperative       │             │ name, category, variety, unit      │     (Q1 sans $lookup)
│ rating, productsCount    │             │ price, stock, attributes{}, photos │
└──────────────────────────┘             │ ratingAvg, ratingCount, soldTotal  │
                                         └────────────────────────────────────┘
orders  (200 000)                        reviews  (30 000)
┌──────────────────────────────────┐     ┌──────────────────────────────────┐
│ _id: "o-014523"                  │     │ _id, productId, buyerId          │
│ buyerId, buyerName, buyerCity    │     │ orderId, rating, comment         │
│ items[]  ← imbriqué              │     └──────────────────────────────────┘
│   productId, name, unitPrice...  │
│ total, shippingFee, status       │     Redis
│ payment { provider, reference }  │     ┌──────────────────────────────────┐
│ createdAt                        │     │ cart:<acheteur>      hash + TTL  │
└──────────────────────────────────┘     │ cache:daily-price:*  string 2 h  │
                                         │ bestsellers:week:*   zset        │
                                         │ stats:carts:<jour>   compteur    │
                                         └──────────────────────────────────┘
```

**Décisions guidées par les requêtes** : le nom et la région du producteur sont copiés dans
le produit (Q1 se lit dans un seul document) ; les lignes d'une commande sont imbriquées
(Q2 lit une commande complète en une lecture) ; le panier reste hors de MongoDB (F3) ;
`soldTotal` et `ratingAvg` sont des compteurs dénormalisés maintenus à l'écriture.

---

## 6. API REST

| Méthode | Chemin | Description |
| --- | --- | --- |
| GET | `/api/products` | recherche : `q`, `category`, `region`, `minPrice`, `maxPrice`, `producerId`, `sort`, `page`, `size` |
| GET | `/api/products/{id}` | fiche produit |
| GET | `/api/products/{id}/daily-price` | prix du jour (cache Redis) |
| GET | `/api/products/low-stock` | Q5 |
| GET | `/api/products/top-week` | Q4 |
| GET | `/api/products/{id}/reviews` | avis |
| POST | `/api/products/{id}/reviews` | déposer un avis (achat vérifié) |
| POST | `/api/products` | créer un produit |
| PATCH | `/api/products/{id}/price` | modifier le prix (invalide le cache) |
| GET / POST / PUT / DELETE | `/api/cart`, `/api/cart/items` | panier Redis (header `X-Buyer-Id`) |
| POST | `/api/orders` | passer commande (transaction) |
| GET | `/api/orders`, `/api/orders/{id}` | Q2 |
| GET | `/api/producers`, `/api/producers/{id}/sales` | Q3 |
| GET | `/api/analytics/overview` · `/revenue` · `/baskets` · `/conversion` · `/never-sold` · `/categories` | E6 |
| POST | `/api/lab/concurrency?mode=naive\|safe` | E5 : survente puis correction |
| POST | `/api/lab/orders?buyers=N` | E5 : vraies commandes concurrentes |
| GET | `/api/lab/bench?target=stock\|category` | E8 : avant / après index |
| GET | `/actuator/health` | supervision |

Les erreurs renvoient `{timestamp, status, code, message, path}` avec un code métier
(`PANIER_VIDE`, `STOCK_INSUFFISANT`, `INTROUVABLE`, `ACHAT_REQUIS`, `DOUBLON`…).

---

## 7. Distribution, panne et cohérence (E3, E4)

`docker-compose.yml` démarre **trois nœuds MongoDB** (`mongo1`, `mongo2`, `mongo3`) en jeu de
répliques `rs0`, avec authentification par *keyFile* générée au premier démarrage
(jamais versionnée), plus Redis 7.4 protégé par mot de passe.

```bash
./scripts/panne.sh 45      # coupe le primaire pendant un flux d'écritures
```

Le script écrit en continu avec `w:1`, arrête le primaire, mesure le **délai d'élection**,
redémarre le nœud, puis compare **écritures confirmées / documents stockés**. Il rejoue la
même séquence avec `w:"majority"` : les écritures confirmées ne sont alors plus perdues.
Résultats bruts dans `data/generated/panne-resultats.jsonl`, interprétation CAP/PACELC dans
le rapport (§8).

**Lecture de cohérence** : avec `w:1`, un primaire qui tombe avant réplication perd des
écritures déjà confirmées → disponibilité privilégiée (AP). Avec `w:"majority"`, la
confirmation attend la majorité (2/3) → cohérence privilégiée (CP), latence plus élevée.
PACELC : même sans panne, le choix `readPreference`/`writeConcern` arbitre latence vs cohérence.

---

## 8. Concurrence (E5)

Deux acheteurs commandent le dernier sac :

```bash
curl -X POST "http://localhost:8080/api/lab/concurrency?mode=naive&buyers=20"
curl -X POST "http://localhost:8080/api/lab/concurrency?mode=safe&buyers=20"
```

- **naive** : `find` puis `update` non atomique → plusieurs ventes pour un seul sac, stock négatif/incohérent.
- **safe** : `findOneAndUpdate({stock: {$gt: 0}}, {$inc: {stock: -1}})` → un seul gagnant, les autres reçoivent `409 STOCK_INSUFFISANT`.
- **bout en bout** : `POST /api/lab/orders?buyers=8` fait passer de vraies commandes (panier Redis + transaction MongoDB).

Mesures relevées sur la machine de développement (20 acheteurs) : **12 ventes** en mode naïf
pour 1 sac, **1 vente** en mode corrigé. Les chiffres exacts dépendent de l'ordonnancement et
sont affichés par l'interface (`/laboratoire`).

---

## 9. Traitements analytiques et performances (E6, E8)

Quatre traitements analytiques minimum, ici cinq :

1. chiffre d'affaires **par producteur et par mois** (`$unwind` + `$group` + `$dateToString`) ;
2. **panier moyen** et nombre moyen de lignes par mois (`$avg`, `$round`) ;
3. **taux de conversion panier → commande** (compteurs Redis journaliers + commandes MongoDB) ;
4. **produits jamais vendus** (compteur dénormalisé `soldTotal`, sans parcours des commandes) ;
5. **revenus par catégorie** (`$multiply`, `$group`).

Mesures `explain("executionStats")` sur le volume complet (10 000 produits) :

| Requête | Sans index | Avec index | Documents examinés |
| --- | --- | --- | --- |
| Q5 stock faible (`stock < 15`) | `COLLSCAN` + `SORT` | `IXSCAN` `stock_1` | 10 000 → 50 (÷ 200) |
| Q1 catégorie + tri prix | `COLLSCAN` + `SORT` | `IXSCAN` `category_1_price_1` | 10 000 → 50 |

Reproductible avec `./scripts/bench.sh` ou `GET /api/lab/bench?target=stock`.

---

## 10. Données (E7)

Générateur Java à graine fixe (`SEED_RANDOM_SEED=42`), insertion par lots de 1 000 :
**2 000 producteurs, 10 000 produits, 200 000 commandes, 30 000 avis, 5 000 acheteurs**.
Sur la machine de développement : **23 s** pour le volume complet. Aucun fichier de données
n'est versionné (`.gitignore`), seuls les exemples `data/samples/*.json` le sont.

---

## 11. Sécurité (E11)

- MongoDB : authentification activée par `--keyFile`, compte `root` et compte applicatif
  restreint (`readWrite` + `dbAdmin` sur `agrimarche` uniquement).
- Redis : `requirepass` (mot de passe issu de `.env`).
- Secrets dans `.env` **non versionné** ; `.env.example` versionné sans valeur secrète.
- Aucune donnée personnelle réelle ; tous les noms, téléphones et montants sont fictifs.
- Validation des entrées (`jakarta.validation`) et gestion centralisée des erreurs.

---

## 12. Tests (E10)

```bash
cd src/backend && mvn test     # 11 tests JUnit/MockMvc, sans Docker
./tests/api.sh                 # 38 vérifications HTTP sur la stack démarrée
./scripts/demo.sh              # démonstration complète rejouable
```

Détail : [`tests/README.md`](tests/README.md).

---

## 13. Correspondance avec les exigences du sujet

| Code | Exigence | Où |
| --- | --- | --- |
| E1 | Justification des bases vs relationnel | `docs/rapport/rapport.pdf` §4 |
| E2 | ≥ 8 requêtes → modèle (agrégats, index) | §4 ci-dessus, `docs/modele/modele.md` |
| E3 | Base distribuée 3 nœuds (Compose) | `docker-compose.yml`, `scripts/init.sh` |
| E4 | Expérience de panne + CAP/PACELC | `scripts/panne.sh`, rapport §8 |
| E5 | Mises à jour concurrentes corrigées | `/api/lab/*`, `scripts/demo.sh`, tests |
| E6 | ≥ 4 traitements analytiques | `AnalyticsService`, `/api/analytics/*` |
| E7 | Générateur reproductible | `seed/DataGenerator.java`, `scripts/seed.sh` |
| E8 | Mesures avant / après index | `/api/lab/bench`, `scripts/bench.sh` |
| E9 | API REST documentée | §6, front-end React |
| E10 | Tests + `scripts/demo.sh` | `tests/`, `scripts/demo.sh` |
| E11 | Authentification des bases, secrets | §11, `.env.example` |
| E12 | 5 commandes maximum | §1 |

---

## 14. Auteurs, licence, IA

Projet de TP en binôme — IFT533, IUT de Ngaoundéré, année académique 2026-2027.
Renseigner ici les deux membres du binôme et leurs comptes GitHub avant le rendu :

| Membre | GitHub | Contribution |
| --- | --- | --- |
| *à compléter* | *@...* | *modèle, API, rapport* |
| *à compléter* | *@...* | *front-end, expériences, présentation* |

**Licence MIT** (voir `LICENSE`). Dépôt public destiné aussi à servir de portfolio.

**Déclaration d'usage des outils d'IA** : la structure du code, les scripts et la première
version de la documentation ont été produits avec l'assistance d'un agent de codage (IA),
puis relus, exécutés et validés par le binôme. 

=======
# AgriMarche

## Contexte
Des producteurs de l’Adamaoua vendent ignames, maïs, oignons et pommes de terre à des acheteurs de Yaoundé et de Douala. La plateforme publie les offres, gère les commandes et simule le paiement par Mobile Money.

## Fonctionnalités
- F1 Catalogue de produits aux attributs variables (variété, unité, conditionnement, photos).
- F2 Recherche plein texte et filtres (catégorie, région, fourchette de prix).
- F3 Panier stocké dans Redis, expirant après 30 minutes d’inactivité.
- F4 Commande multi-produits avec décrément atomique des stocks.
- F5 Prix du jour mis en cache dans Redis, invalidé à chaque modification.
- F6 Avis et notes des acheteurs.

## Requêtes minimales
- Q1 produits d’une catégorie triés par prix ; 
- Q2 commandes d’un acheteur ; 
- Q3 ventes mensuelles d’un producteur ; 
- Q4 10 produits les plus vendus de la semaine (ensemble trié) ; 
- Q5 produits en stock faible.

## Distribution et cohérence. 
- Jeu de répliques à 3 nœuds ; 
- Arrêt du primaire pendant un flux de commandes : mesurer la durée de l’élection et les écritures perdues avec w: 1 puis w: "majority".

## Concurrence
Deux acheteurs commandent le dernier sac : démontrer la survente avec une lecture puis une écriture, puis la corriger par transaction ou mise à jour conditionnelle.

## Analytique
- Chiffre d’affaires par producteur et par mois, 
- Panier moyen, 
- Taux de conversion panier vers
- Commande, 
- Produits jamais vendus.

## Volume 
- 2 000 producteurs, 
- 10 000 produits, 
- 200 000 commandes
>>>>>>> origin/main
