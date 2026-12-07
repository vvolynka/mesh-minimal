#!/usr/bin/env bash
# Сборка только клиента (APK). Сервер логов собирается отдельно:
#   tools/build_server.sh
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
    SRC="$ROOT/app/build/outputs/apk/release/app-release-unsigned.apk"
    DST="$DIST/app-release-unsigned.apk"
    ;;
  *)
    echo "Использование: $0 [debug|release]" >&2
    exit 2
    ;;
esac

cp "$SRC" "$DST"

# Если серверный бандл уже собран, кладём свежий debug APK и туда.
if [[ "$VARIANT" == "debug" && -d "$ROOT/dist/server" ]]; then
  cp "$DST" "$ROOT/dist/server/app-debug.apk"
fi

echo
echo "Клиент собран: $DST"
if [[ "$VARIANT" == "debug" ]]; then
  echo "Установка: adb install -r \"$DST\""
fi
