#!/usr/bin/env bash
# Сборка автономного серверного бандла в dist/server/.
# Клиент собирается отдельно: tools/build_client.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/dist/server"

rm -rf "$OUT"
mkdir -p "$OUT"
cp "$ROOT/tools/log_server.py" "$OUT/log_server.py"

cat > "$OUT/run.sh" <<'SCRIPT'
#!/usr/bin/env bash
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
exec python3 "$DIR/log_server.py" "$@"
SCRIPT
chmod +x "$OUT/run.sh"

echo
echo "Сервер собран: $OUT"
echo "Запуск:        \"$OUT/run.sh\""
