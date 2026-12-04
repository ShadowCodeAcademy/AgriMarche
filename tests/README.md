# Tests (E10)

## 1. Tests unitaires et MVC (JUnit 5, Mockito, MockMvc)

```bash
cd src/backend
mvn test
```

| Classe | Ce qui est vérifié |
| --- | --- |
| `OrderServiceTest` | panier vide refusé, commande créée, livraison offerte au-delà de 25 000 FCFA, refus quand le stock est insuffisant **sans** insertion de commande |
| `ProductControllerTest` | recherche + filtres, prix du jour (état du cache), 404 avec code `INTROUVABLE`, stock faible |
| `CartControllerTest` | lecture du panier, ajout, validation (quantité ≥ 1) |

Ces tests ne nécessitent ni MongoDB ni Redis : les dépendances sont mockées.
Couverture actuelle : 11 tests, tous verts.

## 2. Tests d'API de bout en bout

```bash
./scripts/init.sh      # bases + application
./scripts/seed.sh      # donnees
./tests/api.sh         # 27 verifications HTTP
```

`tests/api.sh` rejoue le parcours complet : catalogue, recherche plein texte,
prix du jour, panier (TTL), commande, historique, analytique, expériences E5 et E8.
Chaque vérification imprime `PASS` ou `FAIL`, et le script sort en erreur si une
assertion échoue (`exit 1`), ce qui permet de l'utiliser en intégration continue.

## 3. Requêtes manuelles

`tests/api.http` contient les mêmes appels au format REST Client / IntelliJ HTTP
Client, à exécuter à la main pendant la soutenance.

## 4. Limites

- Aucun conteneur de test (Testcontainers) n'est utilisé : le projet suppose
  Docker disponible. Les tests unitaires restent exécutables sans Docker.
- Les expériences de panne (`scripts/panne.sh`) et de charge ne sont pas des
  tests d'intégration continue : elles produisent des mesures à interpréter.
