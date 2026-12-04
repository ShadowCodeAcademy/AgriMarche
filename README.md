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
