#!/usr/bin/env bash
# AgriMarche - initialisation du socle (E3, E11, E12)
# 1. verifie .env, 2. demarre MongoDB (3 noeuds) + Redis,
# 3. initie le jeu de repliques rs0, 4. cree les utilisateurs, 5. demarre l'application.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [ ! -f .env ]; then
  cp .env.example .env
  echo "[init] .env cree a partir de .env.example (valeurs de demonstration)"
fi

set -a
# shellcheck disable=SC1091
. ./.env
set +a

if [ -z "${MONGO_ROOT_PASSWORD:-}" ] || [ -z "${APP_MONGO_PASSWORD:-}" ] || [ -z "${REDIS_PASSWORD:-}" ]; then
  echo "[init] ERREUR : MONGO_ROOT_PASSWORD, APP_MONGO_PASSWORD et REDIS_PASSWORD sont obligatoires dans .env" >&2
  exit 1
fi

COMPOSE="docker compose"
MONGO_DB="${MONGO_DB:-agrimarche}"

echo "[init] Demarrage des bases (MongoDB x3, Redis)…"
$COMPOSE up -d mongo1 mongo2 mongo3 redis

echo "[init] Attente de MongoDB…"
for _ in $(seq 1 60); do
  if $COMPOSE exec -T mongo1 mongosh --quiet --eval "db.adminCommand({ping:1}).ok" >/dev/null 2>&1; then
    break
  fi
  sleep 2
done

echo "[init] Initiation du jeu de repliques rs0…"
$COMPOSE exec -T mongo1 mongosh --quiet --eval '
  try {
    rs.status();
    print("replica set deja initialise");
  } catch (e) {
    rs.initiate({
      _id: "rs0",
      members: [
        {_id: 0, host: "mongo1:27017", priority: 2},
        {_id: 1, host: "mongo2:27017", priority: 1},
        {_id: 2, host: "mongo3:27017", priority: 1}
      ]
    });
    print("replica set rs0 initialise");
  }
'

echo "[init] Attente du primaire…"
for _ in $(seq 1 60); do
  PRIMARY=$($COMPOSE exec -T mongo1 mongosh --quiet --eval 'db.hello().isWritablePrimary' 2>/dev/null | tr -d '\r\n ')
  if [ "$PRIMARY" = "true" ]; then
    echo "[init] Primaire elu : mongo1"
    break
  fi
  sleep 2
done

echo "[init] Creation des utilisateurs (exception localhost)…"
$COMPOSE exec -T mongo1 mongosh --quiet --eval "
  const admin = db.getSiblingDB('admin');
  const existing = admin.getUsers().users.filter(u => u.user === '${MONGO_ROOT_USER}');
  if (existing.length === 0) {
    admin.createUser({
      user: '${MONGO_ROOT_USER}',
      pwd: '${MONGO_ROOT_PASSWORD}',
      roles: [{role: 'root', db: 'admin'}]
    });
    print('utilisateur root cree');
  } else {
    print('utilisateur root deja present');
  }
"

echo "[init] Creation du compte applicatif…"
$COMPOSE exec -T mongo1 mongosh --quiet \
  -u "$MONGO_ROOT_USER" -p "$MONGO_ROOT_PASSWORD" --authenticationDatabase admin --eval "
  const app = db.getSiblingDB('${MONGO_DB}');
  const users = db.getSiblingDB('admin').getUsers().users.filter(u => u.user === '${APP_MONGO_USER}');
  if (users.length === 0) {
    db.getSiblingDB('admin').createUser({
      user: '${APP_MONGO_USER}',
      pwd: '${APP_MONGO_PASSWORD}',
      roles: [
        {role: 'readWrite', db: '${MONGO_DB}'},
        {role: 'dbAdmin', db: '${MONGO_DB}'}
      ]
    });
    print('compte applicatif cree');
  } else {
    print('compte applicatif deja present');
  }
  app.getCollectionNames();
"

echo "[init] Etat du jeu de repliques :"
$COMPOSE exec -T mongo1 mongosh --quiet -u "$MONGO_ROOT_USER" -p "$MONGO_ROOT_PASSWORD" \
  --authenticationDatabase admin --eval 'printjson(rs.status().members.map(m => ({name: m.name, state: m.stateStr})))'

echo "[init] Demarrage de l'API et du front-end…"
$COMPOSE up -d backend frontend

echo "[init] Stack demarree."
echo "         Front-end : http://localhost:${FRONTEND_PORT:-3000}"
echo "         API       : http://localhost:8080/api/products"
echo "         Etape suivante : ./scripts/seed.sh"
