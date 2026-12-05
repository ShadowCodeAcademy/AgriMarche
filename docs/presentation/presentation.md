# AgriMarché — soutenance (14 diapositives)

Durée : 15 min d'exposé, 5 min de démonstration, 10 min de questions.
Une idée par diapositive ; les deux membres se répartissent la parole.

| # | Titre | Idée principale |
| --- | --- | --- |
| 1 | AgriMarché | Place de marché des vivriers de l'Adamaoua — MongoDB + Redis |
| 2 | Le problème | Intermédiaires opaques, stock incertain, prix au producteur invisible |
| 3 | Ce que nous livrons | Six fonctionnalités, douze requêtes, une API REST et une interface React |
| 4 | Modélisation guidée par les requêtes | Du besoin Q1–Q5 aux agrégats : dénormaliser, imbriquer, externaliser |
| 5 | Pourquoi MongoDB + Redis | Comparaison honnête avec le relationnel, et ce qu'il ferait mieux |
| 6 | Architecture | Trois nœuds MongoDB, Redis, API Java 21, React, Docker Compose |
| 7 | Panier et cache | Redis pour l'éphémère : TTL 30 min, prix du jour invalidé à l'écriture |
| 8 | Commander sans survente | Transaction multi-documents + mise à jour conditionnelle |
| 9 | Expérience de concurrence | 12 ventes pour un sac, puis 1 seule après correction |
| 10 | Panne et cohérence | Arrêt du primaire, élection, w:1 vs majority, CAP/PACELC |
| 11 | Analytique | Cinq pipelines, conversion panier, produits jamais vendus |
| 12 | Performances | 10 000 → 50 documents examinés, index textuel et composés |
| 13 | Reproductibilité | 4 commandes, graine fixe, 11 tests, 38 vérifications HTTP |
| 14 | Limites et perspectives | Paiement simulé, auth applicative, panne à mesurer, change streams |

## Diapositive 1 — AgriMarché

- Place de marché des produits vivriers de l'Adamaoua
- Ignames, maïs, oignons, pommes de terre, niébé, arachide
- MongoDB 8 (3 nœuds, transactions) + Redis 7.4
- Java 21 / Spring Boot · React 18 / TypeScript · Docker Compose
- IFT533 — IUT de Ngaoundéré — 2026-2027

## Diapositive 2 — Le problème

- Le producteur de Tibati vend à un collecteur, qui revend à Yaoundé : marge opaque
- L'acheteur ne connaît ni l'origine, ni le stock réel, ni le prix au producteur
- Les récoltes invendues faute de débouché
- Contrainte : téléphone d'entrée de gamme, réseau intermittent, paiement Mobile Money

## Diapositive 3 — Ce que nous livrons

- F1 catalogue à attributs variables · F2 recherche plein texte et filtres
- F3 panier Redis 30 min · F4 commande transactionnelle · F5 prix du jour en cache · F6 avis vérifiés
- 12 requêtes métier, 20 routes REST, interface React en français
- 2 000 producteurs, 10 000 produits, 200 000 commandes générées

## Diapositive 4 — Modélisation guidée par les requêtes

- Q1 → dénormaliser `producerName` et `region` dans le produit (pas de `$lookup`)
- Q2 → imbriquer les lignes et le paiement dans la commande (lecture en un document)
- Q4 → classement hors base : ensemble trié Redis
- Q9 → compteur `soldTotal` maintenu à l'écriture
- Avis → collection séparée (tableau non borné sinon)

## Diapositive 5 — Pourquoi MongoDB + Redis

- MongoDB : schéma polymorphe, lectures par document, évolution sans migration
- Redis : TTL, ensembles triés, compteurs atomiques
- Le relationnel ferait mieux : comptabilité, intégrité référentielle, rapports ad hoc
- MongoDB ferait moins bien : transactions multi-tables, analytique complexe
- Choix assumé et documenté (E1), pas un choix par défaut

## Diapositive 6 — Architecture

- 3 nœuds MongoDB `rs0`, keyFile, primaire prioritaire `mongo1`
- Redis 7.4 avec AOF, mot de passe, `allkeys-lru`
- API Spring Boot stateless, front-end nginx, proxy `/api` same-origin
- Secrets dans `.env` non versionné, `.env.example` versionné
- `docker compose up` reproductible sur une machine neuve

## Diapositive 7 — Panier et cache

- Panier = hash `cart:<acheteur>` + TTL glissant 30 min
- Redis ne stocke que des quantités : produits rechargés depuis MongoDB
- Prix du jour en cache 2 h, invalidé à chaque `PATCH` de prix
- `/daily-price` renvoie `cached: true` au second appel : démontrable en direct
- ZSET `bestsellers:week:*` pour Q4, `ZINCRBY` à la commande

## Diapositive 8 — Commander sans survente

- Lecture des lignes du panier, contrôle du stock
- `findAndModify({stock >= qty}, {$inc: {stock: -qty}})` par ligne
- Transaction MongoDB `writeConcern: majority` autour de tout
- Si une ligne échoue : `abortTransaction`, aucune commande partielle
- Statut `PAID`, référence Mobile Money simulée, panier supprimé

## Diapositive 9 — Expérience de concurrence

- 20 clients, un seul sac : lecture puis écriture non atomique
- Résultat mesuré : **12 ventes pour 1 sac**, `oversold: true`
- Correction : `findOneAndUpdate` conditionnel
- Résultat mesuré : **1 vente, 19 refus 409**
- Bout en bout avec paniers Redis et vraies commandes : 1 seule confirmée

## Diapositive 10 — Panne et cohérence

- Protocole `scripts/panne.sh` : écritures continues, arrêt du primaire, mesure
- `w:1` : disponibilité, écritures confirmées potentiellement perdues (AP)
- `w:majority` : cohérence, latence supérieure (CP)
- PACELC : même sans panne, `readPreference` arbitre latence / cohérence
- Résultats bruts dans `data/generated/panne-resultats.jsonl`

## Diapositive 11 — Analytique

- CA par producteur et par mois (`$unwind`, `$group`, `$dateToString`)
- Panier moyen et lignes par commande (`$avg`, `$size`)
- Conversion panier → commande (compteurs Redis journaliers)
- Produits jamais vendus (compteur dénormalisé, sans parcours de commandes)
- Revenus par catégorie

## Diapositive 12 — Performances

- Q5 `{stock < 15}` : `COLLSCAN` + `SORT` → `IXSCAN` `stock_1`
- Documents examinés : **10 000 → 50**
- Q1 catégorie + tri prix : index `category_1_price_1`, même gain
- Index `text` français pour F2, index multikey `items.producerId` pour Q3
- Reproductible : `/api/lab/bench`, `scripts/bench.sh`

## Diapositive 13 — Reproductibilité

- 4 commandes : `cp .env.example .env`, `init.sh`, `seed.sh`, `demo.sh`
- Générateur à graine fixe : 200 000 commandes en 16 s
- 11 tests JUnit/MockMvc sans Docker, 38 vérifications HTTP
- `demo.sh` rejoue toutes les requêtes et les expériences
- Dépannage documenté dans le rapport (§10.4)

## Diapositive 14 — Limites et perspectives

- Paiement Mobile Money simulé, authentification applicative absente
- Expérience de panne à rejouer sur la machine de soutenance
- Redis unique, analytique recalculée à la demande
- Perspectives : change streams, vues matérialisées `$merge`, rate limiting, JWT
- Conclusion : MongoDB + Redis adaptés au commerce vivrier, compromis assumés
