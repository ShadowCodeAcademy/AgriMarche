#!/usr/bin/env bash
# Experience de panne (E4, chapitre 5) :
#   1. un client ecrit en continu dans MongoDB avec w:1 ;
#   2. le primaire est arrete brutalement ;
#   3. on mesure le temps d'election du nouveau primaire et les ecritures perdues ;
#   4. on repete avec w:"majority" : plus aucune ecriture confirmee n'est perdue.
#
# Usage : ./scripts/panne.sh [duree_ecriture_secondes]   (defaut 45)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

DURATION="${1:-45}"
OUT_DIR="${ROOT_DIR}/data/generated"
mkdir -p "$OUT_DIR"

if [ ! -f .env ]; then
  echo "[panne] .env absent : lancez ./scripts/init.sh" >&2
  exit 1
fi
set -a
# shellcheck disable=SC1091
. ./.env
set +a

COMPOSE="docker compose"
MONGO_DB="${MONGO_DB:-agrimarche}"
URI="mongodb://${MONGO_ROOT_USER}:${MONGO_ROOT_PASSWORD}@mongo1:27017,mongo2:27017,mongo3:27017/${MONGO_DB}?replicaSet=rs0&authSource=admin"

primary_host() {
  $COMPOSE exec -T mongo1 mongosh "$URI" --quiet --eval 'db.hello().primary' 2>/dev/null | tr -d '\r\n'
}

writer() {
  local concern="$1"
  local out="$2"
  $COMPOSE exec -T mongo1 mongosh "$URI" --quiet --eval "
    const coll = db.getSiblingDB('${MONGO_DB}').panne_test;
    const deadline = Date.now() + ${DURATION} * 1000;
    let ok = 0, ko = 0;
    const started = Date.now();
    while (Date.now() < deadline) {
      try {
        coll.insertOne({at: new Date()}, {writeConcern: {w: ${concern}}});
        ok++;
      } catch (e) {
        ko++;
      }
    }
    print(JSON.stringify({ok: ok, ko: ko, ms: Date.now() - started}));
  " > "$out" 2>/dev/null || true
}

run_phase() {
  local concern="$1"
  local label="$2"

  echo
  echo "============================================================"
  echo " Phase $label : ecritures avec w: $concern"
  echo "============================================================"

  $COMPOSE exec -T mongo1 mongosh "$URI" --quiet --eval \
    "db.getSiblingDB('${MONGO_DB}').panne_test.deleteMany({})" >/dev/null

  local log="${OUT_DIR}/panne-${label}.log"
  writer "$concern" "$log" &
  local writer_pid=$!
  sleep 8

  local primary
  primary="$(primary_host)"
  local target
  target="$(echo "$primary" | cut -d: -f1)"
  echo "[panne] Primaire avant la panne : $primary"

  local stop_at
  stop_at=$(date +%s%3N)
  $COMPOSE stop "$target" >/dev/null
  echo "[panne] $target arrete a $(date -u +%H:%M:%S)"

  local new_primary=""
  for _ in $(seq 1 120); do
    new_primary="$(primary_host 2>/dev/null || true)"
    if [ -n "$new_primary" ] && [ "$new_primary" != "$primary" ]; then
      break
    fi
    sleep 0.5
  done
  local elected_at
  elected_at=$(date +%s%3N)
  if [ -n "$new_primary" ]; then
    echo "[panne] Nouveau primaire : $new_primary (election en $((elected_at - stop_at)) ms)"
  else
    echo "[panne] Aucun nouveau primaire detecte dans le delai imparti"
  fi

  wait "$writer_pid" || true
  local result
  result="$(cat "$log" 2>/dev/null || echo '{}')"
  echo "[panne] Bilan du client : $result"

  echo "[panne] Redemarrage de $target…"
  $COMPOSE start "$target" >/dev/null
  for _ in $(seq 1 60); do
    if $COMPOSE exec -T mongo1 mongosh "$URI" --quiet --eval 'db.hello().secondary' >/dev/null 2>&1; then
      break
    fi
    sleep 2
  done
  sleep 6

  local confirmed found
  confirmed=$(echo "$result" | sed -n 's/.*"ok":\([0-9]*\).*/\1/p')
  confirmed=${confirmed:-0}
  found=$($COMPOSE exec -T mongo1 mongosh "$URI" --quiet --eval \
    "print(db.getSiblingDB('${MONGO_DB}').panne_test.countDocuments({}))" | tr -d '\r\n ')
  echo "[panne] Ecritures confirmees par le client : $confirmed"
  echo "[panne] Documents presents apres reprise      : $found"
  echo "[panne] Ecritures perdues (w: $concern)       : $((confirmed - found))"

  printf '{"phase":"%s","writeConcern":"%s","confirmed":%s,"stored":%s,"lost":%s}\n' \
    "$label" "$concern" "$confirmed" "$found" "$((confirmed - found))" >> "${OUT_DIR}/panne-resultats.jsonl"
}

echo "Experience de panne AgriMarche (E4)"
echo "Duree d'ecriture par phase : ${DURATION}s"
run_phase "1" "w1"
run_phase "\"majority\"" "majority"

echo
echo "Resultats bruts : ${OUT_DIR}/panne-resultats.jsonl"
echo "Interpretation attendue (CAP/PACELC) :"
echo "  - w:1  -> disponibilite immediate, mais les ecritures confirmees par un primaire"
echo "           qui tombe avant replication peuvent etre perdues (AP)."
echo "  - majority -> coherence renforcee (CP) au prix d'une latence plus elevee."
