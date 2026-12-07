#!/usr/bin/env bash
# Быстрый запуск сервера логов из исходников проекта.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK="$ROOT/dist/app-debug.apk"

if [[ ! -f "$APK" ]]; then
  APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
fi

exec python3 "$ROOT/tools/log_server.py" --apk "$APK" "$@"
