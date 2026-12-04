#!/usr/bin/env bash
# AgriMarche - demonstration complete (E10, E12).
# Rejoue les fonctionnalites F1-F6, les requetes Q1-Q5, les experiences E5 et E8.
# Usage : ./scripts/demo.sh [http://localhost:8080]
set -euo pipefail

API="${1:-http://localhost:8080}"
BUYER="demo-$(date +%s)"
SEP="------------------------------------------------------------"

pretty() {
  if command -v python3 >/dev/null 2>&1; then
    python3 -m json.tool
  elif command -v jq >/dev/null 2>&1; then
    jq .
  else
    cat
  fi
}

step() {
  echo
  echo "$SEP"
  echo "  $1"
  echo "$SEP"
}

step "0. Sante de l'API"
curl -fsS "$API/actuator/health" | pretty

step "1. F1/F2 + Q1 : produits d'une categorie tries par prix"
curl -fsS "$API/api/products?category=igname&sort=price_asc&size=3" | pretty

step "2. F2 : recherche plein texte (index textuel francais)"
curl -fsS "$API/api/products?q=igname%20blanche&size=2" | pretty

step "3. Q4 : 10 produits les plus vendus de la semaine (ZSET Redis)"
curl -fsS "$API/api/products/top-week?limit=5" | pretty

step "4. Q5 : produits en stock faible"
curl -fsS "$API/api/products/low-stock?threshold=5" | pretty

PRODUCT_ID=$(curl -fsS "$API/api/products?category=igname&size=1" \
  | sed -n 's/.*"id":"\([^"]*\)".*/\1/p' | head -1)
echo "Produit retenu pour la demo : $PRODUCT_ID"

step "5. F5 : prix du jour (1er appel calcule, 2e servi par le cache Redis)"
curl -fsS "$API/api/products/$PRODUCT_ID/daily-price" | pretty
curl -fsS "$API/api/products/$PRODUCT_ID/daily-price" | pretty

step "6. F3 : panier Redis (TTL 30 min glissant)"
curl -fsS -X POST "$API/api/cart/items" \
  -H 'Content-Type: application/json' -H "X-Buyer-Id: $BUYER" \
  -d "{\"productId\":\"$PRODUCT_ID\",\"quantity\":3}" | pretty

step "7. F4 : commande + paiement Mobile Money simule (transaction MongoDB)"
curl -fsS -X POST "$API/api/orders" \
  -H 'Content-Type: application/json' -H "X-Buyer-Id: $BUYER" \
  -d '{"buyerName":"Demo IFT533","buyerCity":"Yaounde","phone":"699000111","provider":"MTN-MOMO"}' | pretty

step "8. Q2 : commandes de l'acheteur"
curl -fsS "$API/api/orders?id=$BUYER" | pretty

step "9. E6 : chiffre d'affaires par producteur et par mois"
curl -fsS "$API/api/analytics/revenue?limit=5" | pretty

step "10. E6 : panier moyen, conversion, produits jamais vendus"
curl -fsS "$API/api/analytics/baskets?months=3" | pretty
curl -fsS "$API/api/analytics/conversion?days=7" | pretty
curl -fsS "$API/api/analytics/never-sold?sample=3" | pretty

step "11. E5 : survente avec lecture puis ecriture (20 acheteurs, 1 sac)"
curl -fsS -X POST "$API/api/lab/concurrency?mode=naive&buyers=20" | pretty

step "12. E5 : correction par mise a jour conditionnelle atomique"
curl -fsS -X POST "$API/api/lab/concurrency?mode=safe&buyers=20" | pretty

step "13. E5 : vraies commandes (panier Redis + transaction) sur le dernier sac"
curl -fsS -X POST "$API/api/lab/orders?buyers=8" | pretty

step "14. E8 : Q5 avant / apres index stock_1"
curl -fsS "$API/api/lab/bench?target=stock" | pretty

step "15. E8 : Q1 avant / apres index category_1_price_1"
curl -fsS "$API/api/lab/bench?target=category" | pretty

echo
echo "$SEP"
echo "  Demonstration terminee. Front-end : http://localhost:${FRONTEND_PORT:-3000}"
echo "$SEP"
