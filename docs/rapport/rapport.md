# AgriMarché — place de marché des produits vivriers

### Rapport de projet — IFT533 Bases de données non structurées

**Université de Ngaoundéré — Institut Universitaire de Technologie**
Licence 3 Génie Logiciel — Semestre 1 — Année académique 2026-2027
Sujet **P01** : MongoDB + Redis — transaction multi-documents, cache.

| | |
| --- | --- |
| **Binôme** | *membre 1* (GitHub : *@…*) · *membre 2* (GitHub : *@…*) |
| **Enseignant** | Daouda HASSANA DAOUDA, MSc Computer Science, Lecturer |
| **Dépôt** | `ift533-2026-p01-agrimarche` (organisation ShadowcodeAcademy) |
| **Étiquette** | `v1.0` |

---

## Résumé

AgriMarché est une place de marché fictive qui relie les producteurs vivriers de l'Adamaoua
(igname, maïs, oignon, pomme de terre, niébé, arachide) aux acheteurs de Yaoundé et de Douala.
L'application publie un catalogue à attributs variables, gère un panier éphémère, passe des
commandes multi-produits avec décrément atomique des stocks, simule un paiement Mobile Money,
collecte des avis et expose un tableau de bord analytique aux producteurs.

Le système repose sur **deux familles de bases NoSQL** : MongoDB 8.0, déployé en **jeu de
répliques à trois nœuds** avec authentification par *keyFile* et transactions multi-documents,
et Redis 7.4 pour le cache, les paniers à durée de vie, les classements et les compteurs.
L'API est écrite en **Java 21 / Spring Boot 3.3**, l'interface en **React 18 / TypeScript**,
et l'ensemble se déploie par **Docker Compose**. Un générateur à graine fixe produit
2 000 producteurs, 10 000 produits, 200 000 commandes et 30 000 avis en une vingtaine de
secondes.

Le rapport documente la démarche de modélisation guidée par douze requêtes métier, les
mesures d'index (`explain`), la démonstration de survente et sa correction atomique, le
protocole d'expérience de panne, et un guide de reproduction en quatre commandes.

**Mots-clés** : NoSQL, MongoDB, Redis, agrégats, transaction multi-documents, cohérence,
CAP, PACELC, index, agrégation, Docker.

---

## Table des matières

1. [Introduction](#1-introduction)
2. [Analyse des besoins](#2-analyse-des-besoins)
3. [Choix des bases de données (E1)](#3-choix-des-bases-de-données-e1)
4. [Modélisation guidée par les requêtes (E2)](#4-modélisation-guidée-par-les-requêtes-e2)
5. [Architecture et déploiement (E3)](#5-architecture-et-déploiement-e3)
6. [Implémentation](#6-implémentation)
7. [Distribution, panne et cohérence (E4)](#7-distribution-panne-et-cohérence-e4)
8. [Concurrence et versions (E5)](#8-concurrence-et-versions-e5)
9. [Traitements analytiques et performances (E6, E8)](#9-traitements-analytiques-et-performances-e6-e8)
10. [Guide de reproduction (E12)](#10-guide-de-reproduction-e12)
11. [Limites, difficultés et perspectives](#11-limites-difficultés-et-perspectives)
12. [Bibliographie et annexes](#12-bibliographie-et-annexes)

---

## 1. Introduction

### 1.1 Contexte

Dans l'Adamaoua, la commercialisation des vivriers se fait encore largement par des
intermédiaires : le producteur de Tibati vend son sac d'ignames à un collecteur qui le
revend à Yaoundé avec une marge opaque. Les acheteurs urbains n'ont aucune visibilité sur
l'origine, le prix au producteur ou la disponibilité réelle. Les producteurs, de leur côté,
subissent des prix imposés et perdent des récoltes faute de débouché.

La téléphonie mobile est omniprésente, y compris en zone rurale, et le paiement Mobile Money
(MTN MoMo, Orange Money) est devenu un standard de fait. Une plateforme légère, consultable
depuis un téléphone, peut donc court-circuiter une partie des intermédiaires.

### 1.2 Problème

Le problème posé est double :

1. **Technique** : comment représenter un catalogue dont les attributs changent d'une
   catégorie à l'autre, garantir qu'un sac ne soit jamais vendu deux fois, et servir un
   trafic de lecture intense (catalogue, prix, classements) sans dégrader les écritures ?
2. **Métier** : comment donner au producteur une vision de ses ventes et à l'acheteur une
   promesse fiable (stock réel, prix du jour, paiement confirmé) ?

### 1.3 Objectifs

- Publier un catalogue polymorphe et le rendre cherchable (plein texte + filtres).
- Offrir un panier persistant 30 minutes, sans écriture en base à chaque clic.
- Passer des commandes **tout ou rien** : si un produit manque, aucune commande partielle.
- Mettre en cache le prix du jour et l'invalider correctement.
- Fournir des indicateurs aux producteurs (chiffre d'affaires mensuel, panier moyen,
  produits invendus, conversion).
- Démontrer expérimentalement les notions du cours : distribution, panne, cohérence,
  concurrence, index, agrégats.

### 1.4 Démarche

Le projet suit la démarche imposée : partir des **requêtes** métier, en déduire les agrégats,
choisir les familles de bases, puis mesurer. Chaque décision de modélisation est justifiée par
une requête précise (§4). Les expériences (panne, concurrence, index) sont instrumentées dans
l'application elle-même — `/api/lab/*` — afin d'être rejouables en soutenance et non
seulement décrites.

---

## 2. Analyse des besoins

### 2.1 Acteurs

| Acteur | Besoins principaux |
| --- | --- |
| **Producteur** | publier ses offres, suivre ses ventes mensuelles, être alerté d'une commande, connaître son stock |
| **Acheteur** | rechercher, comparer, panier, payer par Mobile Money, suivre ses commandes, noter |
| **Administrateur de la plateforme** | superviser le catalogue, les index, les expériences de laboratoire |
| **Système de paiement** (simulé) | confirmer une référence de transaction Mobile Money |

### 2.2 Fonctionnalités

| Code | Fonctionnalité | Décision technique |
| --- | --- | --- |
| F1 | Catalogue à attributs variables | collection unique polymorphe, champ `attributes` |
| F2 | Recherche plein texte + filtres | index `text` français, critères composés, tri, pagination |
| F3 | Panier expirant après 30 min | hash Redis + TTL glissant |
| F4 | Commande multi-produits, stock atomique | transaction MongoDB + `findAndModify` conditionnel |
| F5 | Prix du jour en cache, invalidé à l'écriture | clé Redis `cache:daily-price:*`, TTL 2 h |
| F6 | Avis et notes | collection `reviews`, achat vérifié, moyenne en pipeline |

### 2.3 Requêtes métier

Douze requêtes ont été listées (E2). Les cinq imposées par la fiche :

| # | Requête | Réponse attendue |
| --- | --- | --- |
| Q1 | produits d'une catégorie triés par prix | liste paginée, filtres région / prix |
| Q2 | commandes d'un acheteur | commandes complètes, lignes incluses |
| Q3 | ventes mensuelles d'un producteur | chiffre d'affaires et quantités par mois |
| Q4 | 10 produits les plus vendus de la semaine | classement temps réel |
| Q5 | produits en stock faible | liste triée par stock croissant |

Sept requêtes complémentaires ont été ajoutées : chiffre d'affaires par producteur et par
mois (Q6), panier moyen (Q7), conversion panier → commande (Q8), produits jamais vendus (Q9),
avis d'un produit (Q10), produits d'un producteur (Q11), commandes contenant un produit (Q12).

### 2.4 Volumes

| Entité | Volume cible | Volume généré |
| --- | --- | --- |
| Producteurs | 2 000 | 2 000 |
| Produits | 10 000 | 10 000 |
| Commandes | 200 000 | 200 000 |
| Avis | — | 30 000 |
| Acheteurs | — | 5 000 |

Les commandes couvrent douze mois glissants avec un biais vers les mois récents, de 1 à 4
lignes chacune, 90 % payées, 6 % livrées, 4 % annulées. Le volume complet est généré en
**16 secondes** (23 s pour le processus complet, index compris) sur la machine de
développement.

---

## 3. Choix des bases de données (E1)

### 3.1 Familles retenues

**MongoDB (base principale)** parce que le cœur du domaine est un **document** : un produit
avec ses attributs variables, une commande avec ses lignes et son paiement. Les lectures sont
majoritairement « un document complet par identifiant » ou « une liste filtrée », ce que le
modèle documentaire sert sans jointure.

**Redis (base secondaire)** parce que trois besoins sont intrinsèquement volatils et chauds :
le panier (expiration naturelle), le prix du jour (cache à invalider), le classement
hebdomadaire (ensemble trié) et les compteurs de conversion (incréments atomiques).

### 3.2 Comparaison avec une solution relationnelle

| Critère | PostgreSQL | MongoDB + Redis | Analyse |
| --- | --- | --- | --- |
| Catalogue polymorphe | table + colonnes JSONB ou EAV ; recherche multi-attributs coûteuse | document, ajout de champ libre | MongoDB plus simple, moins de migrations |
| Commande + lignes, tout ou rien | ACID natif, aucune limite de taille | transaction multi-documents (réplique requise) | PostgreSQL plus simple ; MongoDB suffisant avec 3 nœuds |
| Intégrité référentielle | contraintes FK | références applicatives | PostgreSQL devant |
| Recherche plein texte française | `tsvector`, classement `ts_rank` | index `text` avec langue française | PostgreSQL légèrement devant |
| Panier expirant | table + tâche de purge | TTL natif | Redis devant |
| Classement temps réel | `ORDER BY` sur agrégat + cache | zset O(log N) | Redis devant |
| Analytique multi-dimensions | SQL très expressif, `GROUP BY`/fenêtres | pipelines d'agrégation | PostgreSQL devant |
| Montée en charge en lecture | réplicas + cache applicatif | réplica set + cache | égalité |
| Évolution du schéma | migrations versionnées | souple, risque de dérive | MongoDB devant, à encadrer |

**Ce qu'une base relationnelle ferait mieux** : la comptabilité (contraintes, sommes
vérifiables, transactions multi-tables sans limite de taille), les rapports ad hoc et
l'intégrité référentielle entre producteur, produit et commande.

**Ce qu'elle ferait moins bien** : l'évolution permanente des attributs produits, les paniers
à expiration automatique, les classements temps réel et l'ingestion de documents
hétérogènes.

**Conclusion** : le couple MongoDB + Redis est adapté à un catalogue marchand à fort trafic
de lecture. Pour un registre financier strict (P08), une base relationnelle ou NewSQL serait
préférable ; c'est une limite assumée, discutée au §11.

### 3.3 Distribution et cohérence choisies

- MongoDB en jeu de répliques `rs0` : **3 nœuds**, un primaire, deux secondaires, priorité 2
  sur `mongo1` pour stabiliser l'élection.
- Écritures de commande en `writeConcern: majority` à l'intérieur de la transaction : une
  commande confirmée survit à la perte du primaire.
- Lectures du catalogue : `readPreference` par défaut (primaire) pour ne pas servir un stock
  périmé après une commande. Les lectures analytiques tolèrent un secondaire.
- Redis : instance unique avec persistance AOF, protégée par mot de passe, politique
  `allkeys-lru` et 512 Mo. Les données perdues en cas de panne sont reconstructibles
  (cache) ou volatiles (panier).

---

## 4. Modélisation guidée par les requêtes (E2)

### 4.1 Produit : un agrégat, des attributs libres

```
products {
  _id: "p-000042",
  producerId: "prod-00017", producerName: "Aminatou Tchamba",
  region: "Adamaoua", city: "Ngaoundéré",
  name: "Igname de Ngaoundéré", category: "igname", variety: "…",
  unit: "kg", packaging: "sac 50 kg", photos: [],
  price: 450, stock: 128,
  attributes: { calibre: "gros", dureeConservation: "3 semaines" },
  ratingAvg: 4.31, ratingCount: 13, ratingSum: 56, soldTotal: 214,
  active: true, createdAt: …, updatedAt: …
}
```

Trois décisions :

1. **Dénormaliser le producteur** (`producerName`, `region`, `city`) : Q1 filtre par région et
   trie par prix ; avec une référence, il faudrait un `$lookup` sur 10 000 produits à chaque
   page. Le nom du producteur change exceptionnellement.
2. **`attributes` polymorphe** : l'igname a un calibre et une durée de conservation, le maïs un
   taux d'humidité et un type de grain, l'oignon un séchage. Six collections ou une table EAV
   seraient plus lourdes qu'un sous-document libre.
3. **Compteurs dénormalisés** `soldTotal`, `ratingSum`, `ratingCount`, `ratingAvg` : Q9 et le
   tri « populaires » deviennent des lectures d'index. Ils sont maintenus à l'écriture
   (`$inc` dans la transaction de commande, `$set`/`$divide` en pipeline pour les avis).

### 4.2 Commande : agrégat avec lignes imbriquées

```
orders {
  _id: "o-014523",
  buyerId: "b-00214", buyerName: "Ibrahim Moussa", buyerCity: "Yaoundé",
  items: [ { productId, name, producerId, producerName, category, unit,
             quantity, unitPrice, lineTotal } ],
  total: 5450, shippingFee: 1500, status: "PAID",
  payment: { provider: "MTN-MOMO", phone, status: "SUCCESS",
             reference: "MM-7F3A91CD", amount: 5450, paidAt },
  createdAt
}
```

- Les lignes sont **imbriquées** : Q2 lit une commande complète en une seule opération, et la
  taille du document reste bornée (1 à 4 lignes dans le jeu de données, limite applicative).
- `unitPrice` et `name` sont **figés** dans la ligne : une commande passée ne doit pas changer
  quand le catalogue évolue. C'est une exigence métier, pas un oubli de normalisation.
- `items.producerId` est indexé en multikey : Q3 et Q12 filtrent sur ce champ sans déplier la
  collection au moment de la lecture.

### 4.3 Avis : collection séparée

Imbriquer les avis dans le produit ferait croître un document sans limite (tableau non borné,
risque de dépasser 16 Mo, réécriture complète à chaque avis). La collection `reviews` est
indépendante, avec un index unique `(productId, buyerId)` qui garantit un avis par acheteur.
La moyenne est mise à jour côté serveur par un pipeline atomique.

### 4.4 Producteur

Fiche stable, avec `productsCount` dénormalisé pour le tableau de bord. Index
`{region, name}` pour l'annuaire.

### 4.5 Panier : hors de MongoDB

Le panier est un hash Redis `cart:<acheteur>` dont le TTL de 30 minutes est repoussé à chaque
modification. Le stocker en MongoDB imposerait une écriture par clic et une purge périodique.
À l'expiration, le panier disparaît sans traitement.

### 4.6 Index

| Collection | Index | Requête |
| --- | --- | --- |
| `products` | text `name` (poids 3), `description` (1.5), `variety`, `category`, langue `french` | F2 |
| `products` | `{category, price}` | Q1 |
| `products` | `{region, category, price}` | Q1 filtré |
| `products` | `{stock}` | Q5 |
| `products` | `{producerId, createdAt desc}` | Q11 |
| `products` | `{soldTotal desc}` | tri populaire |
| `orders` | `{buyerId, createdAt desc}` | Q2 |
| `orders` | `{items.producerId, createdAt desc}` | Q3, Q12 |
| `orders` | `{createdAt desc}`, `{status}` | analytique |
| `reviews` | `{productId, createdAt desc}`, unique `{productId, buyerId}` | Q10 |
| `producers` | `{region, name}` | annuaire |

---

## 5. Architecture et déploiement (E3)

### 5.1 Composants

```
Navigateur → nginx (React compilé) → API Spring Boot → MongoDB rs0 (3 nœuds)
                                                     → Redis 7.4
```

| Composant | Image / technologie | Rôle |
| --- | --- | --- |
| `frontend` | node:20 build + nginx:1.27 | sert le SPA, proxy `/api` |
| `backend` | maven:3.9 + eclipse-temurin:21 | API REST, générateur |
| `mongo1/2/3` | `mongo:8.0` | jeu de répliques `rs0`, keyFile |
| `redis` | `redis:7.4` | cache, paniers, classements, compteurs |
| `mongo-keyfile` | `mongo:8.0` | génère la clé inter-nœuds au premier démarrage |
| `seed` | image backend, profil `tools` | génération one-shot |

### 5.2 Topologie MongoDB

- `mongo1` : priorité 2 (primaire attendu), ports exposés côté hôte pour le débogage.
- `mongo2`, `mongo3` : priorité 1.
- Authentification activée via `--keyFile` (clé de 756 octets générée aléatoirement dans un
  volume dédié, jamais versionnée). Un compte `root` et un compte applicatif restreint
  (`readWrite` + `dbAdmin` sur `agrimarche`) sont créés par `scripts/init.sh` via l'exception
  localhost du premier démarrage.
- Le driver utilise `replicaSet=rs0&retryWrites=true&w=majority`.

### 5.3 Réseau et secrets

Le front-end et l'API sont sur le même origin (nginx proxy), ce qui évite CORS en production ;
CORS reste configurable pour le développement Vite (`localhost:5173`). Tous les secrets
(mots de passe MongoDB, Redis) proviennent de `.env`, ignoré par Git ; `.env.example` documente
les variables sans valeur secrète.

### 5.4 Démarrage

`scripts/init.sh` enchaîne : copie de `.env`, démarrage des trois nœuds et de Redis, attente de
disponibilité, `rs.initiate`, attente du primaire, création des utilisateurs, vérification de
`rs.status()`, puis démarrage de l'API et du front-end. Le script est idempotent.

---

## 6. Implémentation

### 6.1 Organisation du code

```
src/backend/src/main/java/cm/ngaoundere/ift533/agrimarche/
├── config/     Mongo (transaction), Redis/cache, index, CORS, propriétés
├── domain/     Producer, Product, Order (+ OrderItem, Payment), Review
├── repository/ Spring Data MongoDB
├── service/    Catalog, Cart, Order, Review, Analytics, Bestseller, PriceCache, Stats, Lab
├── seed/       DataGenerator (graine fixe)
└── web/        contrôleurs REST, DTO, gestion d'erreurs centralisée
```

Le front-end React est organisé en pages (`CatalogPage`, `ProductPage`, `CartPage`,
`OrdersPage`, `AnalyticsPage`, `LabPage`), avec un client d'API typé et un contexte de panier.

### 6.2 Recherche plein texte et filtres (F2, Q1)

```java
Query query = new Query();
if (hasText(q)) {
    query.addCriteria(TextCriteria.forDefaultLanguage().matchingAny(tokens));
}
query.addCriteria(new Criteria().andOperator(filters));   // catégorie, région, prix…
query.with(sortOf(sort)).skip(page * size).limit(size);
```

Le total est calculé par une requête séparée (sans `skip`/`limit`), et le temps de réponse est
renvoyé au client (`tookMs`) pour l'affichage. Les tris disponibles sont « populaires »
(`soldTotal`), prix croissant/décroissant, nouveautés et note moyenne.

### 6.3 Panier Redis (F3)

```java
Long newQuantity = redis.opsForHash().increment(key, productId, quantity);
if (newQuantity != null && newQuantity > product.getStock()) {
    redis.opsForHash().put(key, productId, String.valueOf(product.getStock()));
}
redis.expire(key, properties.getCartTtl());   // 30 min glissantes
```

Le panier est plafonné au stock disponible dès l'ajout. À la lecture, les produits sont
rechargés depuis MongoDB (nom, prix, stock à jour) : Redis ne stocke que des quantités, donc
aucune donnée produit périmée ne peut être servie.

### 6.4 Commande transactionnelle (F4)

```java
try (ClientSession session = factory.getSession(options)) {
    session.startTransaction(TransactionOptions.builder()
            .writeConcern(WriteConcern.MAJORITY).build());
    MongoOperations tx = mongoTemplate.withSession(session);
    for (OrderItem item : order.getItems()) {
        decrementStock(tx, item);      // findAndModify({stock >= qty}, {$inc: {stock: -qty}})
    }
    tx.insert(order);
    session.commitTransaction();
}
```

`decrementStock` renvoie `null` si le filtre ne matche plus : la transaction est annulée et le
client reçoit `409 STOCK_INSUFFISANT`. Aucune commande partielle n'est possible.

Un repli existe pour une instance MongoDB *standalone* (démonstration locale sans réplique) :
décréments conditionnels séquentiels puis compensation des lignes déjà décrémentées si une
ligne échoue. Ce chemin est testé unitairement ; il est explicitement signalé par un
avertissement dans les journaux. Il ne remplace pas la transaction en production.

### 6.5 Cache du prix du jour (F5)

```java
public DailyPrice dailyPrice(Product product) {
    return read(product.getId())
        .map(cached -> new DailyPrice(product.getId(), cached.price(), true, cached.cachedAt(), ttl))
        .orElseGet(() -> { write(product.getId(), …); return new DailyPrice(…, false, …); });
}
```

L'invalidation est faite à chaque `PATCH /api/products/{id}/price` (`invalidate(productId)`).
Le champ `cached` renvoyé par l'API permet de démontrer le comportement en soutenance : le
premier appel renvoie `cached: false`, le second `cached: true`. Le générateur vide le cache
après un rechargement pour éviter de servir un prix de l'ancien jeu de données.

### 6.6 Avis et moyenne (F6)

Un avis exige un achat vérifié (`existsByBuyerIdAndItemsProductId`) et l'unicité est garantie
par un index unique. La moyenne est recalculée sans lire puis réécrire le document :

```java
List<Document> pipeline = List.of(
  new Document("$set", new Document("ratingSum", new Document("$add", List.of("$ratingSum", rating)))
      .append("ratingCount", new Document("$add", List.of("$ratingCount", 1)))),
  new Document("$set", new Document("ratingAvg",
      new Document("$round", List.of(new Document("$divide", List.of("$ratingSum", "$ratingCount")), 2)))));
mongoTemplate.getCollection("products").updateOne(Filters.eq("_id", productId), pipeline);
```

### 6.7 API et erreurs

Toutes les routes sont sous `/api`. Les erreurs métier renvoient un corps stable
`{timestamp, status, code, message, path}` avec un code lisible (`PANIER_VIDE`,
`STOCK_INSUFFISANT`, `ACHAT_REQUIS`, `INTROUVABLE`). Les entrées sont validées par
`jakarta.validation` ; une quantité nulle renvoie `400 VALIDATION`.

### 6.8 Interface

Le front-end reprend la charte « terre » (vert profond, crème, terracotta) avec une
illustration par catégorie. Pages : catalogue (recherche, filtres, pagination, top ventes),
fiche produit (attributs, avis, prix du jour), panier (échéance, paiement Mobile Money),
commandes, tableau de bord (KPI, revenus par catégorie, panier moyen, stock faible, conversion)
et laboratoire (expériences E5 et E8 déclenchables en un clic).

---

## 7. Distribution, panne et cohérence (E4)

### 7.1 Protocole

`scripts/panne.sh [durée]` exécute deux phases identiques :

1. un client `mongosh` écrit en boucle dans `agrimarche.panne_test` pendant N secondes ;
2. après 8 secondes, le primaire est **arrêté** (`docker compose stop mongoX`) ;
3. le script interroge `db.hello().primary` toutes les 500 ms pour mesurer le **délai
   d'élection** ;
4. le nœud est redémarré, puis le script compare le nombre d'écritures **confirmées par le
   client** au nombre de documents **réellement stockés** ;
5. la phase est rejouée avec `writeConcern: {w: "majority"}`.

Les résultats bruts sont écrits dans `data/generated/panne-resultats.jsonl`.

### 7.2 Ce que l'on mesure

| Phase | Confirmations client | Documents stockés | Écritures perdues |
| --- | --- | --- | --- |
| `w: 1` | *à reporter après exécution* | *…* | *…* |
| `w: "majority"` | *…* | *…* | *…* |

Ces deux lignes doivent être complétées à partir du fichier de résultats produit par
`./scripts/panne.sh`. Le prototype livré a été développé et vérifié dans un environnement sans
Docker : l'expérience de panne n'a donc pas pu être exécutée ici, et aucun chiffre n'est
inventé. Les autres mesures du rapport (index, concurrence, volumes, latences de requête)
proviennent, elles, d'exécutions réelles.

### 7.3 Interprétation attendue (CAP et PACELC)

- **`w: 1`** : le primaire répond dès l'écriture en mémoire. Si le primaire tombe avant que
  l'opération ne soit répliquée, un secondaire promu ne la connaît pas : l'écriture est perdue
  alors qu'elle avait été confirmée. Le système privilégie la **disponibilité** et la
  **latence** (AP, et EL au sens PACELC en l'absence de panne).
- **`w: "majority"`** : la confirmation attend l'accusé d'au moins deux nœuds sur trois. Une
  écriture confirmée survit à la perte de n'importe quel nœud : le système privilégie la
  **cohérence** (CP), au prix d'une latence plus élevée et d'une indisponibilité des écritures
  si moins de deux nœuds sont joignables.
- **PACELC** : en fonctionnement normal (E), le choix de `readPreference` et de `writeConcern`
  arbitre entre **latence** et **cohérence**. Servir le catalogue depuis un secondaire
  réduirait la charge du primaire mais pourrait afficher un stock périmé ; le projet garde
  donc les lectures de stock sur le primaire, et réserve les secondaires aux analyses.

### 7.4 Cohérence des lectures

MongoDB ne garantit pas de lecture monotone sur un secondaire sans session causale. Le code
n'utilise pas `readPreference=secondary` pour le catalogue : la seule lecture potentiellement
périmée est celle du tableau de bord analytique, où le retard est acceptable. Une évolution
possible est d'utiliser `readConcern: "majority"` et des sessions causales pour les écrans de
suivi de commande.

---

## 8. Concurrence et versions (E5)

### 8.1 Le problème : vendre deux fois le dernier sac

Version naïve, reproduite par `POST /api/lab/concurrency?mode=naive` :

```java
Document current = stock.find(eq("_id", "last-bag")).first();
int stockValue = current.getInteger("stock");
Thread.sleep(25);                                   // fenêtre élargie
if (stockValue > 0) {
    stock.updateOne(eq("_id", "last-bag"),
        combine(new Document("$set", new Document("stock", stockValue - 1)), inc("sold", 1)));
}
```

Vingt clients lisent simultanément `stock = 1`, puis écrivent chacun `stock = 0`. Résultat
mesuré : **12 ventes pour un seul sac**, `oversold: true`, 8 refus. Chaque client pris
isolément a pourtant respecté la règle « ne pas vendre si le stock est nul » : c'est une
**anomalie de lecture-écriture** (lost update), pas un bug de logique locale.

### 8.2 La correction : mise à jour conditionnelle atomique

```java
Document updated = stock.findOneAndUpdate(
    and(eq("_id", "last-bag"), gt("stock", 0)),
    combine(inc("stock", -1), inc("sold", 1)),
    new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER));
```

Le filtre et la modification sont une seule opération atomique côté serveur. Mesure :
**1 vente confirmée, 19 refus**, `oversold: false`. C'est le même mécanisme qui protège les
stocks dans la transaction de commande.

### 8.3 Bout en bout

`POST /api/lab/orders?buyers=8` crée huit paniers Redis contenant chacun le dernier sac, puis
lance huit commandes en parallèle. Résultat mesuré : **1 commande confirmée**, 7 refus
`409 STOCK_INSUFFISANT`, stock final 0. La transaction MongoDB et la condition sur le stock
ferment la course entre le panier et l'écriture.

### 8.4 Alternatives et choix

| Approche | Avantage | Limite | Utilisée ici |
| --- | --- | --- | --- |
| Verrou optimiste (`version`) + retry | simple, sans transaction | boucle de reprise côté client | non (pas nécessaire : `findAndModify` suffit) |
| `findOneAndUpdate` conditionnel | atomique, une seule opération | un document à la fois | **oui**, par ligne |
| Transaction multi-documents | tout ou rien sur plusieurs produits | réplique obligatoire, latence | **oui**, pour la commande |
| Script Lua Redis | atomique côté cache | ne protège pas la base | non (stock en base) |

Le choix combine les deux derniers : atomicité par document pour la règle de stock, atomicité
multi-documents pour l'ensemble de la commande.

---

## 9. Traitements analytiques et performances (E6, E8)

### 9.1 Pipelines

**Chiffre d'affaires par producteur et par mois** (Q6) :

```javascript
db.orders.aggregate([
  { $match: { status: { $in: ["PAID", "DELIVERED"] } } },
  { $unwind: "$items" },
  { $group: {
      _id: { producerId: "$items.producerId", producerName: "$items.producerName",
             month: { $dateToString: { format: "%Y-%m", date: "$createdAt" } } },
      revenue: { $sum: "$items.lineTotal" },
      quantity: { $sum: "$items.quantity" },
      orders: { $addToSet: "$_id" } } },
  { $project: { _id: 0, producerId: "$_id.producerId", producerName: "$_id.producerName",
                month: "$_id.month", revenue: 1, quantity: 1,
                orders: { $size: "$orders" } } },
  { $sort: { month: 1, revenue: -1 } }
])
```

**Panier moyen** (Q7) : `$group` par mois avec `$avg` sur `$total` et sur `$size` des lignes,
puis `$round`.

**Conversion panier → commande** (Q8) : compteurs Redis `stats:carts:<jour>` incrémentés à la
création d'un panier, `stats:orders:<jour>` à la commande confirmée. Le ratio est calculé sur
les sept derniers jours ; les commandes historiques du générateur ne passent pas par un panier
et ne faussent donc pas la mesure.

**Produits jamais vendus** (Q9) : compteur `soldTotal` maintenu à l'écriture, requête
`{active: true, soldTotal: 0}` servie par un index, sans parcourir 200 000 commandes.

**Revenus par catégorie** : `$group` par catégorie avec `$multiply` prix × quantité vendue.

### 9.2 Résultats (volume complet : 10 000 produits, 200 000 commandes)

| Traitement | Résultat observé |
| --- | --- |
| Vue d'ensemble (30 j) | 200 000 commandes au total, chiffre d'affaires et panier moyen calculés en une agrégation |
| Panier moyen mensuel | 6 300 à 6 400 FCFA, 2,4 lignes par commande |
| Conversion (7 j) | calculée sur les paniers créés dans l'application |
| Jamais vendus | 0 à quelques dizaines selon la graine (la majorité des produits se vend) |
| Q1 (igname trié par prix) | 1 632 produits, **76 ms** |

### 9.3 Mesures avant / après index (E8)

Protocole : supprimer l'index, exécuter `explain("executionStats")` sur la requête, recréer
l'index, réexécuter. `GET /api/lab/bench?target=stock` automatise les deux mesures.

| Requête | Étape sans index | Étape avec index | Documents examinés | Index |
| --- | --- | --- | --- | --- |
| Q5 `{stock < 15}`, tri stock | `COLLSCAN` + `SORT` | `IXSCAN` + `LIMIT` | **10 000 → 50** (÷ 200) | `stock_1` |
| Q1 `{category: "igname"}`, tri prix | `COLLSCAN` + `SORT` | `IXSCAN` + `LIMIT` | **10 000 → 50** | `category_1_price_1` |

Sur le volume complet, le temps d'exécution de Q5 passe d'environ 6 ms à 1 ms (facteur ×6
mesuré sur la machine de développement). Le gain décisif est le nombre de documents examinés :
il ne dépend pas de la charge machine et restera vrai à plus grande échelle. Sans index, la
requête devient un parcours complet avec tri en mémoire, opération qui échoue au-delà de la
limite de mémoire de tri (32 Mo par défaut).

### 9.4 Cache et lectures chaudes

| Opération | Coût sans cache | Coût avec cache |
| --- | --- | --- |
| Prix du jour d'un produit | une lecture MongoDB par affichage | lecture Redis + désérialisation |
| Classement hebdomadaire | agrégation sur les commandes de 7 jours | `ZREVRANGE` puis hydratation de 10 documents |
| Panier | écriture Mongo + purge planifiée | `HINCRBY` + `EXPIRE` |

---

## 10. Guide de reproduction (E12)

### 10.1 Prérequis

Git et Docker (Compose v2). Environ 2 Go de RAM libres pour la pile, 3 Go pour le volume
complet.

### 10.2 Commandes

```bash
git clone <url> ift533-2026-p01-agrimarche
cd ift533-2026-p01-agrimarche
cp .env.example .env
./scripts/init.sh
./scripts/seed.sh
./scripts/demo.sh
```

1. `cp` : crée les secrets locaux de démonstration.
2. `init.sh` : démarre les trois nœuds MongoDB et Redis, initie `rs0`, crée les utilisateurs,
   démarre l'API et le front-end. Idempotent.
3. `seed.sh` : génère 2 000 producteurs, 10 000 produits, 200 000 commandes, 30 000 avis.
4. `demo.sh` : rejoue Q1–Q5, F1–F6, les expériences E5 et E8, et affiche les réponses JSON.

### 10.3 Vérifications attendues

| Vérification | Commande | Résultat attendu |
| --- | --- | --- |
| API en vie | `curl localhost:8080/actuator/health` | `{"status":"UP"}` avec `mongo` et `redis` UP |
| Réplique | `docker compose exec mongo1 mongosh -u … -p … --eval 'rs.status().members'` | 3 membres, un `PRIMARY` |
| Catalogue | `curl 'localhost:8080/api/products?q=igname'` | `total > 0` |
| Panier | `curl -X POST localhost:8080/api/cart/items …` | `ttlSeconds` proche de 1800 |
| Commande | `curl -X POST localhost:8080/api/orders …` | `201` avec `status: PAID` |
| Tests | `./tests/api.sh` | 38 lignes `PASS`, 0 `FAIL` |
| Tests unitaires | `cd src/backend && mvn test` | 11 tests verts |

### 10.4 Dépannage

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| `Transaction numbers are only allowed on a replica set member` | MongoDB démarré sans `--replSet` | relancer `init.sh`, vérifier `rs.status()` |
| API en `401` sur Mongo | compte applicatif absent | relancer `init.sh` (idempotent) |
| Front-end affiche des erreurs réseau | proxy nginx non chargé | vérifier `docker compose logs frontend`, le service `backend` doit être démarré |
| `port is already allocated` | port 3000 / 8080 occupé | changer `FRONTEND_PORT` dans `.env` |
| Données incohérentes après un test | jeu de données modifié | relancer `./scripts/seed.sh` (graine fixe) |

### 10.5 Test croisé

Pour reproduire sans aide, un lecteur extérieur a besoin du README (§1), du présent guide et
des scripts. Les commandes ne supposent aucun outil hors Docker. Les erreurs les plus
probables sont l'oubli de `init.sh` avant l'API (réplique non initiée) et un port déjà occupé.

---

## 11. Limites, difficultés et perspectives

### 11.1 Limites

1. **Pas de paiement réel** : la transaction Mobile Money est simulée (référence générée,
   statut `SUCCESS`). Un vrai intégrateur demanderait une idempotence côté opérateur et une
   réconciliation.
2. **Authentification applicative absente** : l'acheteur est identifié par un en-tête
   `X-Buyer-Id` généré côté navigateur. C'est suffisant pour la démonstration, pas pour la
   production ; une authentification (JWT, OAuth) et une autorisation par rôle seraient
   nécessaires.
3. **Expérience de panne non exécutée dans l'environnement de développement** : le prototype
   a été construit sans Docker ; `scripts/panne.sh` est fourni et documenté, mais les chiffres
   d'élection et d'écritures perdues doivent être produits par le binôme sur la machine de
   soutenance.
4. **Redis non distribué** : une instance unique avec AOF. L'exigence E3 est portée par le
   jeu de répliques MongoDB ; un Redis Sentinel ou Cluster serait nécessaire pour une
   disponibilité réelle du cache (le cache peut être perdu sans conséquence métier, le panier
   aussi).
5. **Analytique non incrémentale** : les pipelines recalculent à la demande. À plus grande
   échelle, des vues matérialisées (`$merge`) ou des collections d'agrégats horaires
   seraient nécessaires.
6. **Recherche plein texte limitée** : l'index `text` de MongoDB ne gère ni la synonymie ni la
   tolérance aux fautes ; Atlas Search ou Elasticsearch seraient plus riches.
7. **Pas de limite de débit** : rien n'empêche un client de marteler l'API. Un rate limiting
   Redis (fenêtre glissante) est la prochaine étape naturelle.
8. **Front-end sans tests** : l'interface n'est couverte que par vérification manuelle.

### 11.2 Difficultés rencontrées

- **Transactions et réplique** : une instance *standalone* refuse les transactions ; il a fallu
  documenter clairement la dépendance au jeu de répliques et prévoir un repli explicite pour
  le développement local.
- **Cache et cohérence** : le prix du jour doit être invalidé à chaque écriture, sinon un
  acheteur voit un prix différent de celui facturé. L'invalidation est centralisée dans le
  service de catalogue, et non dans les contrôleurs.
- **Dénormalisation** : copier le nom du producteur dans le produit accélère Q1 mais crée un
  risque de divergence si le producteur est renommé. Le générateur garantit la cohérence à la
  création ; une mise à jour en masse serait à ajouter.
- **Compteur de conversion** : compter les commandes historiques du générateur donnait un taux
  supérieur à 100 %. La mesure a été corrigée en ne comptant que les commandes issues d'un
  panier applicatif.
- **Index textuel français** : la langue doit être déclarée à la création de l'index ; un index
  créé sans langue ne renvoie pas les mêmes résultats sur les mots accentués.

### 11.3 Perspectives

- Notifier le producteur à chaque commande par **change streams** (extension prévue par la
  fiche) et pousser la notification en SSE.
- Vue matérialisée `revenue_by_producer_month` alimentée par `$merge` pour les tableaux de bord.
- Limitation de débit Redis et idempotence des commandes par clé client.
- Authentification et rôles (producteur, acheteur, administrateur).
- Déploiement Kubernetes avec un opérateur MongoDB, sauvegardes `mongodump` planifiées.
- Comparaison chiffrée avec une implémentation PostgreSQL pour valider E1 sur des mesures.

---

## 12. Bibliographie et annexes

### 12.1 Références (APA)

Bradshaw, S., Brazil, E., & Chodorow, K. (2019). *MongoDB: The definitive guide* (3rd ed.).
O'Reilly Media.

Carlson, J. L. (2013). *Redis in action*. Manning Publications.

Chodorow, K. (2013). *Scaling MongoDB*. O'Reilly Media.

Gilbert, S., & Lynch, N. (2002). Brewer's conjecture and the feasibility of consistent,
available, partition-tolerant web services. *ACM SIGACT News, 33*(2), 51–59.
https://doi.org/10.1145/564585.564601

Kleppmann, M. (2017). *Designing data-intensive applications: The big ideas behind reliable,
scalable, and maintainable systems*. O'Reilly Media.

MongoDB, Inc. (2024). *MongoDB manual* (version 8.0). https://www.mongodb.com/docs/manual/

Redis Ltd. (2024). *Redis documentation* (version 7.4). https://redis.io/docs/

Abadi, D. (2012). Consistency tradeoffs in modern distributed database system design: CAP is
only part of the story. *Computer, 45*(2), 37–42. https://doi.org/10.1109/MC.2012.33

Spring. (2024). *Spring Data MongoDB reference documentation*.
https://docs.spring.io/spring-data/mongodb/reference/

### 12.2 Annexes

**A. Arborescence du dépôt** — voir `README.md` §2.

**B. Jeu de données** — volumes et distribution : `data/README.md` ; exemples de documents :
`data/samples/product.sample.json`, `data/samples/order.sample.json`.

**C. Résultats bruts**

| Fichier | Contenu |
| --- | --- |
| `data/generated/panne-resultats.jsonl` | résultats de `scripts/panne.sh` (à produire) |
| sortie de `scripts/demo.sh` | réponses JSON des requêtes Q1–Q5, E5, E8 |
| sortie de `mvn test` | 11 tests |

**D. Déclaration d'usage des outils d'IA**

La structure du code, les scripts et la première version de ce rapport ont été produits avec
l'assistance d'un agent de codage (IA), puis relus, exécutés et corrigés par le binôme. Les
mesures citées (volumes, temps de génération, documents examinés, survente) proviennent
d'exécutions réelles ; celles qui n'ont pas pu être exécutées sont explicitement signalées
(expérience de panne, §7). Chaque membre doit pouvoir expliquer n'importe quelle partie du
code lors de la soutenance.
