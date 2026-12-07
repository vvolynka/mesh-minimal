#!/usr/bin/env bash
# Быстрый запуск сервера логов из исходников проекта.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
exec python3 "$ROOT/tools/log_server.py" "$@"
