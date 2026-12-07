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
APK="$DIR/app-debug.apk"

if [[ ! -f "$APK" ]]; then
  for candidate in \
    "$DIR/../app-debug.apk" \
    "$DIR/../../app/build/outputs/apk/debug/app-debug.apk"; do
    if [[ -f "$candidate" ]]; then
      APK="$candidate"
      break
    fi
  done
fi

exec python3 "$DIR/log_server.py" --apk "$APK" "$@"
SCRIPT
chmod +x "$OUT/run.sh"

# Если debug APK уже собран — сразу кладём его в бандл.
if [[ -f "$ROOT/dist/app-debug.apk" ]]; then
  cp "$ROOT/dist/app-debug.apk" "$OUT/app-debug.apk"
elif [[ -f "$ROOT/app/build/outputs/apk/debug/app-debug.apk" ]]; then
  cp "$ROOT/app/build/outputs/apk/debug/app-debug.apk" "$OUT/app-debug.apk"
fi

echo
echo "Сервер собран: $OUT"
echo "Запуск:        \"$OUT/run.sh\""
