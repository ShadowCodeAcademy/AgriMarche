#!/usr/bin/env bash
# Genere le jeu de donnees (E7) : graine fixe, volume parametrable dans .env.
# Usage : ./scripts/seed.sh            (volumes de .env, 200 000 commandes par defaut)
#         SEED_ORDERS=20000 ./scripts/seed.sh   (jeu reduit pour une demo rapide)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [ ! -f .env ]; then
  echo "[seed] .env absent : lancez d'abord ./scripts/init.sh" >&2
  exit 1
fi

set -a
# shellcheck disable=SC1091
. ./.env
set +a

if [ -n "${SEED_ORDERS:-}" ]; then
  export SEED_ORDERS
fi

echo "[seed] Generation des donnees (graine ${SEED_RANDOM_SEED:-42}, ${SEED_ORDERS:-200000} commandes)…"
docker compose --profile tools run --rm seed
echo "[seed] Termine."
