# `data/` — générateur de données (E7)

Aucun gros fichier n'est versionné : le jeu de données est **entièrement généré**
par le code, avec une **graine fixe** (`SEED_RANDOM_SEED=42`). Deux exécutions
produisent exactement le même contenu.

## Où est le générateur ?

| Élément | Chemin |
| --- | --- |
| Générateur Java (graine fixe, insertion par lots) | `src/backend/src/main/java/cm/ngaoundere/ift533/agrimarche/seed/DataGenerator.java` |
| Wrapper d'exécution | `data/generator/seed.sh` |
| Volumes par défaut | `2 000` producteurs, `10 000` produits, `200 000` commandes, `30 000` avis, `5 000` acheteurs |
| Exemple de document | `data/samples/product.sample.json`, `data/samples/order.sample.json` |

Le générateur est exécuté par Spring Boot avec `APP_SEED_ENABLED=true` :
il vide les collections, génère les documents par lots de 1 000, met à jour les
compteurs dénormalisés (`soldTotal`, `ratingAvg`), remplit l'ensemble trié Redis
des ventes de la semaine, puis recrée les index.

## Commande

```bash
# Via Docker (recommandé)
./scripts/seed.sh

# Jeu réduit pour une démonstration rapide (≈ 5 s)
SEED_ORDERS=5000 SEED_PRODUCTS=800 SEED_PRODUCERS=100 ./scripts/seed.sh

# Sans Docker (MongoDB et Redis locaux)
cd src/backend && mvn -DskipTests package
java -jar target/agrimarche.jar --app.seed.enabled=true --app.seed.exit-after=true
```

## Distribution des données

| Collection | Volume | Remarques |
| --- | --- | --- |
| `producers` | 2 000 | 6 régions, coopératives, notes |
| `products` | 10 000 | attributs variables selon la catégorie |
| `orders` | 200 000 | 1 à 4 lignes, 12 mois glissants, 90 % payées |
| `reviews` | 30 000 | unicité (produit, acheteur) |
| `lab_stock` | 1 | document technique pour l'expérience E5 |

Les données sont **fictives** : aucun nom réel, aucun numéro réel, aucune donnée
personnelle. Les prix sont en francs CFA, les dates réparties sur l'année
précédente avec un biais vers les mois récents.
