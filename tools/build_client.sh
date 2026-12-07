#!/usr/bin/env bash
# Сборка клиента (APK) в одном из двух вариантов:
#   debug   — отправляет логи на локальный сервер, не минифицирован;
#   release — логи только на устройстве, минифицирован.
# Сервер логов собирается отдельно: tools/build_server.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

VARIANT="${1:-debug}"
DIST="$ROOT/dist"
mkdir -p "$DIST"

case "$VARIANT" in
  debug)
    ARGS=()
    if [[ -n "${MESH_LOG_URL:-}" ]]; then
      ARGS+=("-PmeshLogUrl=$MESH_LOG_URL")
    fi
    ./gradlew "${ARGS[@]}" assembleDebug
    SRC="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
    DST="$DIST/app-debug.apk"
    ;;
  release)
    ./gradlew assembleRelease
    SRC="$ROOT/app/build/outputs/apk/release/app-release.apk"
    DST="$DIST/app-release.apk"
    ;;
  *)
    echo "Использование: $0 [debug|release]" >&2
    exit 2
    ;;
esac

cp "$SRC" "$DST"

echo
echo "Клиент собран: $DST"
echo "Установка: adb install -r \"$DST\""
