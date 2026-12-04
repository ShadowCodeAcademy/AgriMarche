#!/usr/bin/env bash
# Wrapper du generateur de donnees (E7).
# Le generateur vit dans le backend (meme graine, memes volumes) : ce script
# existe pour respecter la structure imposee data/ et documenter l'execution.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT_DIR"

echo "Generateur : src/backend/src/main/java/cm/ngaoundere/ift533/agrimarche/seed/DataGenerator.java"
echo "Volumes   : SEED_PRODUCERS=${SEED_PRODUCERS:-2000} SEED_PRODUCTS=${SEED_PRODUCTS:-10000} SEED_ORDERS=${SEED_ORDERS:-200000}"

exec "$ROOT_DIR/scripts/seed.sh"
