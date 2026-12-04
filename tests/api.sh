#!/usr/bin/env bash
# Tests d'API de bout en bout (E10) : fonctionnalites F1-F6, requetes Q1-Q5, E5, E8.
# Prerequis : stack demarree, donnees generees.
# Usage : ./tests/api.sh [http://localhost:8080]
set -uo pipefail

API="${1:-http://localhost:8080}"
BUYER="test-$(date +%s)-$RANDOM"
PASS=0
FAIL=0

ok()   { PASS=$((PASS+1)); printf 'PASS  %s\n' "$1"; }
ko()   { FAIL=$((FAIL+1)); printf 'FAIL  %s\n' "$1"; }

expect_code() {
  local name="$1" url="$2" expected="$3" method="${4:-GET}" body="${5:-}"
  local args=(-s -o /tmp/agrimarche-test-body.json -w '%{http_code}' -X "$method" "$url")
  if [ -n "$body" ]; then
    args+=(-H 'Content-Type: application/json' -d "$body")
  fi
  args+=(-H "X-Buyer-Id: $BUYER")
  local code
  code=$(curl "${args[@]}" || echo "000")
  if [ "$code" = "$expected" ]; then
    ok "$name (HTTP $code)"
  else
    ko "$name (attendu $expected, obtenu $code)"
    head -c 300 /tmp/agrimarche-test-body.json 2>/dev/null; echo
  fi
}

json_contains() {
  local name="$1" needle="$2"
  if grep -q "$needle" /tmp/agrimarche-test-body.json 2>/dev/null; then
    ok "$name"
  else
    ko "$name (motif absent : $needle)"
  fi
}

echo "AgriMarche - tests d'API sur $API"
echo "------------------------------------------------------------"

expect_code "sante de l'API" "$API/actuator/health" 200
json_contains "health UP" '"status":"UP"'

expect_code "Q1 recherche par categorie" "$API/api/products?category=igname&sort=price_asc&size=3" 200
json_contains "Q1 renvoie des produits" '"items"'

expect_code "F2 recherche plein texte" "$API/api/products?q=igname&size=2" 200

expect_code "Q5 stock faible" "$API/api/products/low-stock?threshold=5" 200

expect_code "Q4 top semaine" "$API/api/products/top-week?limit=5" 200

expect_code "meta filtres" "$API/api/meta/filters" 200
json_contains "categories disponibles" '"categories"'

PRODUCT_ID=$(curl -s "$API/api/products?category=igname&size=1" \
  | sed -n 's/.*"id":"\([^"]*\)".*/\1/p' | head -1)
if [ -n "$PRODUCT_ID" ]; then
  ok "identifiant produit recupere ($PRODUCT_ID)"
else
  ko "identifiant produit recupere"
fi

expect_code "F5 prix du jour" "$API/api/products/$PRODUCT_ID/daily-price" 200
json_contains "prix du jour expose le cache" '"cached"'

expect_code "validation : quantite invalide" "$API/api/cart/items" 400 POST \
  "{\"productId\":\"$PRODUCT_ID\",\"quantity\":0}"

expect_code "F3 ajout au panier" "$API/api/cart/items" 200 POST \
  "{\"productId\":\"$PRODUCT_ID\",\"quantity\":2}"
json_contains "panier avec TTL" '"ttlSeconds"'

expect_code "panier vide" "$API/api/cart" 200 DELETE
expect_code "panier apres vidage" "$API/api/cart" 200
json_contains "panier vide" '"itemCount":0'

expect_code "F3 panier pour la commande" "$API/api/cart/items" 200 POST \
  "{\"productId\":\"$PRODUCT_ID\",\"quantity\":1}"

expect_code "F4 commande" "$API/api/orders" 201 POST \
  '{"buyerName":"Test IFT533","buyerCity":"Yaounde","phone":"699000000","provider":"MTN-MOMO"}'
json_contains "commande payee" '"status":"PAID"'

expect_code "Q2 commandes de l acheteur" "$API/api/orders?id=$BUYER" 200
json_contains "au moins une commande" '"items"'

expect_code "commande introuvable" "$API/api/orders/inconnue" 404
json_contains "code INTROUVABLE" '"INTROUVABLE"'

expect_code "avis sur un produit inconnu" "$API/api/products/p-inconnu/reviews" 404 POST \
  '{"rating":5,"comment":"test","buyerName":"Test"}'

STRANGER_CODE=$(curl -s -o /tmp/agrimarche-test-body.json -w '%{http_code}' -X POST \
  "$API/api/products/$PRODUCT_ID/reviews" -H 'Content-Type: application/json' \
  -H "X-Buyer-Id: etranger-$BUYER" -d '{"rating":4,"comment":"test","buyerName":"Etranger"}')
if [ "$STRANGER_CODE" = "403" ]; then
  ok "avis refuse sans achat verifie (HTTP 403)"
else
  ko "avis refuse sans achat verifie (attendu 403, obtenu $STRANGER_CODE)"
fi

expect_code "E6 vue d ensemble" "$API/api/analytics/overview" 200
expect_code "E6 revenus par producteur" "$API/api/analytics/revenue?limit=5" 200
expect_code "E6 panier moyen" "$API/api/analytics/baskets?months=3" 200
expect_code "E6 conversion" "$API/api/analytics/conversion?days=7" 200
expect_code "E6 produits jamais vendus" "$API/api/analytics/never-sold?sample=3" 200

expect_code "E5 survente naive" "$API/api/lab/concurrency?mode=naive&buyers=10" 200 POST
json_contains "survente constatee" '"oversold"'
expect_code "E5 correction atomique" "$API/api/lab/concurrency?mode=safe&buyers=10" 200 POST

expect_code "E8 bench stock" "$API/api/lab/bench?target=stock" 200
json_contains "index utilise" '"indexUsed"'
expect_code "E8 bench categorie" "$API/api/lab/bench?target=category" 200

echo "------------------------------------------------------------"
echo "Resultat : $PASS succes, $FAIL echec(s)"
[ "$FAIL" -eq 0 ] || exit 1
