# Modèle de données AgriMarché (E2)

Modélisation **par agrégats guidée par les requêtes** : les 12 requêtes métier sont listées
d'abord, puis chaque choix (imbrication, référence, dénormalisation, clé) en découle.

## 1. Requêtes métier

| # | Requête | Fréquence | Lecture / écriture |
| --- | --- | --- | --- |
| Q1 | Produits d'une catégorie triés par prix, filtrés par région et fourchette de prix | très élevée | lecture |
| Q2 | Commandes d'un acheteur (avec leurs lignes) | élevée | lecture |
| Q3 | Ventes mensuelles d'un producteur | moyenne | analytique |
| Q4 | 10 produits les plus vendus de la semaine | élevée | lecture classement |
| Q5 | Produits en stock faible | moyenne | lecture |
| Q6 | Chiffre d'affaires par producteur et par mois | faible | analytique |
| Q7 | Panier moyen et nombre de lignes par mois | faible | analytique |
| Q8 | Taux de conversion panier → commande | faible | analytique |
| Q9 | Produits jamais vendus | faible | analytique |
| Q10 | Avis d'un produit + note moyenne | élevée | lecture |
| Q11 | Produits d'un producteur | moyenne | lecture |
| Q12 | Commandes contenant un produit / d'un producteur | faible | lecture |

## 2. Agrégats

### `products` — agrégat autonome, dénormalisé

```
products {
  _id: "p-000042",                  // identifiant lisible, utilisé dans les URLs
  producerId, producerName, region, city,   // ← copie du producteur
  name, category, variety, unit, packaging, photos[],
  price, oldPrice?, stock, description,
  attributes: { calibre, dureeConservation, ... },  // polymorphe selon la catégorie
  ratingAvg, ratingCount, ratingSum, soldTotal,
  active, createdAt, updatedAt
}
```

**Pourquoi copier `producerName` et `region` ?** Q1 filtre par région et trie par prix en une
seule lecture d'index `{region, category, price}`. Avec une référence, il faudrait un
`$lookup` (ou deux allers-retours) sur 10 000 produits. Le nom du producteur change très
rarement : la dénormalisation est acceptable, et le générateur/`create` la maintient.

**`attributes` polymorphe** plutôt que 6 collections : F1 exige des attributs différents
(calibre, taux d'humidité, séchage, triage). Un document polymorphe évite les jointures et
garde une seule recherche plein texte.

**`soldTotal` et `ratingAvg` dénormalisés** : Q9 (jamais vendus) et le tri « populaires »
deviennent une simple lecture d'index, sans parcourir 200 000 commandes. Ils sont mis à jour
à l'écriture (transaction de commande, mise à jour pipeline des avis).

### `orders` — agrégat avec lignes et paiement imbriqués

```
orders {
  _id: "o-014523",
  buyerId, buyerName, buyerCity,
  items: [ { productId, name, producerId, producerName, category, unit,
             quantity, unitPrice, lineTotal } ],     // imbriqué
  total, shippingFee, status,
  payment: { provider, phone, status, reference, amount, paidAt },
  createdAt
}
```

- Les **lignes sont imbriquées** : Q2 lit une commande complète en une seule lecture, sans
  jointure, et l'agrégat reste petit (1 à 4 lignes, limite produit).
- `name` et `unitPrice` sont **figés** dans la ligne : une commande historique ne doit pas
  changer quand le catalogue change de prix (exigence métier forte).
- `items.producerId` indexé (multikey) pour les ventes par producteur (Q3) sans déplier la
  collection au moment de la lecture.

### `reviews` — collection séparée

Chaque avis est écrit indépendamment et son volume croît sans limite : l'imbriquer dans le
produit ferait grossir un document à chaque avis (problème classique des tableaux non bornés).
La moyenne est maintenue dans `products` par une mise à jour en pipeline
(`$set` + `$divide`), atomique côté serveur.

### `producers` — agrégat de référence

Fiche stable, lue pour l'affichage et les filtres de région. `productsCount` est dénormalisé
pour le tableau de bord producteur.

## 3. Ce qui reste dans Redis (et pourquoi)

| Donnée | Structure Redis | Durée de vie | Justification |
| --- | --- | --- | --- |
| Panier | hash `cart:<acheteur>` | TTL glissant 30 min | donnée volatile, jamais durable, expire seule (F3) |
| Prix du jour | `cache:daily-price:<produit>` | 2 h | lecture très chaude, invalidée à chaque écriture de prix (F5) |
| Classement hebdomadaire | zset `bestsellers:week:AAAA-Www` | 9 jours | Q4 en O(log N) sans agrégation sur 200 000 commandes |
| Compteurs de conversion | `stats:carts:<jour>`, `stats:orders:<jour>` | 120 jours | séries journalières légères, atomiques (`INCR`) |

Le panier n'est **pas** un document MongoDB : le stocker imposerait une écriture à chaque clic
et un nettoyage périodique. Le TTL Redis rend l'expiration gratuite.

## 4. Index (E8)

| Collection | Index | Requête servie |
| --- | --- | --- |
| `products` | `text(name, description, variety, category)` (français, poids 3/1.5/1/1) | F2 |
| `products` | `{category: 1, price: 1}` | Q1 |
| `products` | `{region: 1, category: 1, price: 1}` | Q1 filtré région |
| `products` | `{producerId: 1, createdAt: -1}` | Q11 |
| `products` | `{stock: 1}` | Q5 |
| `products` | `{soldTotal: -1}` | tri « populaires » |
| `orders` | `{buyerId: 1, createdAt: -1}` | Q2 |
| `orders` | `{items.producerId: 1, createdAt: -1}` | Q3 / Q12 |
| `orders` | `{createdAt: -1}` | analytique par période |
| `orders` | `{status: 1}` | filtres d'état |
| `reviews` | `{productId: 1, createdAt: -1}` | Q10 |
| `reviews` | unique `{productId: 1, buyerId: 1}` | un avis par acheteur et par produit |
| `producers` | `{region: 1, name: 1}` | annuaire |

Les index sont créés au démarrage (`IndexInitializer`), donc après un `seed` qui vide les
collections. `/api/lab/bench` supprime puis recrée un index pour mesurer la même requête.

## 5. Comparaison avec une solution relationnelle (E1, résumé)

| Besoin | Relationnel | MongoDB | Verdict |
| --- | --- | --- | --- |
| Catalogue à attributs variables | EAV ou colonnes JSON + jointures | document polymorphe | **MongoDB** |
| Commande + lignes atomiques | transaction ACID naturelle | transaction multi-documents (réplique) | égalité, relationnel plus simple |
| Recherche plein texte | `tsvector` (bon) | index `text` (suffisant) | relationnel légèrement devant |
| Panier expirant | table + purge planifiée | TTL Redis | **Redis** |
| Classement temps réel | `ORDER BY` + cache applicatif | zset | **Redis** |
| Analytique multi-dimensions | SQL très expressif | pipelines d'agrégation | **relationnel** |
| Évolution du schéma produit | migration | ajout de champ | **MongoDB** |

Conclusion : MongoDB + Redis conviennent au catalogue, aux paniers et au trafic de lecture ;
une base relationnelle resterait plus confortable pour la comptabilité et les rapports
complexes. Ce compromis est discuté au §4 du rapport.
