#!/usr/bin/env bash
# Mesures E8 : meme requete avant / apres creation d'index, via explain("executionStats").
# Usage : ./scripts/bench.sh [http://localhost:8080]
set -euo pipefail

API="${1:-http://localhost:8080}"

show() {
  local target="$1"
  echo
  echo "=== Cible : $target ==="
  curl -fsS "$API/api/lab/bench?target=$target" > /tmp/agrimarche-bench.json
  if command -v python3 >/dev/null 2>&1; then
    python3 - "$target" <<'PY'
import json, sys
data = json.load(open('/tmp/agrimarche-bench.json'))
for label in ('withoutIndex', 'withIndex'):
    row = data[label]
    print(f"{row['label']:<45} docs={row['documentsExamined']:<8} cles={row['keysExamined']:<8} "
          f"etape={row['winningStage']:<10} index={row.get('indexUsed') or '-':<22} temps={row['executionTimeMs']} ms")
print("Conclusion :", data['conclusion'])
PY
  else
    cat /tmp/agrimarche-bench.json
  fi
}

echo "Banc d'essai AgriMarche (E8)"
echo "Rappel : relancer sur le volume complet (200 000 commandes) pour des temps significatifs."
show stock
show category
