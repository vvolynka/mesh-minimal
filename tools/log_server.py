#!/usr/bin/env python3
"""
Локальный сервер отладочных логов MeshClient.

Что умеет:
  * принимает логи от debug-сборки приложения (POST /log);
  * показывает их в терминале и в браузере (http://<ip>:8765/);
  * отдаёт debug APK по ссылке /app-debug.apk;
  * отвечает на UDP-широковещательный запрос, чтобы приложение само
    находило ноутбук в локальной сети.

Запуск из корня проекта:
    python3 tools/log_server.py
"""

from __future__ import annotations

import argparse
import json
import socket
import sys
import threading
import time
from collections import deque
from datetime import datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

ROOT = Path(__file__).resolve().parent.parent
MAX_LOGS = 5000
DISCOVERY_TOKEN = b"MESHLOG_DISCOVER_V1"

logs: deque[dict] = deque(maxlen=MAX_LOGS)
logs_lock = threading.Lock()
next_log_id = 0
apk_path = ROOT / "app/build/outputs/apk/debug/app-debug.apk"

LEVEL_COLORS = {
    "V": "\033[90m",
    "D": "\033[36m",
    "I": "\033[32m",
    "W": "\033[33m",
    "E": "\033[31m",
    "F": "\033[91m",
}
RESET = "\033[0m"


def detect_lan_ips() -> list[str]:
    ips: list[str] = []
    try:
        probe = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        probe.connect(("8.8.8.8", 80))
        ips.append(probe.getsockname()[0])
        probe.close()
    except OSError:
        pass
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ip = info[4][0]
            if ip not in ips and not ip.startswith("127."):
                ips.append(ip)
    except OSError:
        pass
    return ips


def append_log(entry: dict) -> dict:
    global next_log_id
    with logs_lock:
        next_log_id += 1
        entry["id"] = next_log_id
        entry.setdefault("receivedAt", int(time.time() * 1000))
        logs.append(entry)
    print_console(entry)
    return entry


def print_console(entry: dict) -> None:
    ts = entry.get("ts")
    try:
        stamp = datetime.fromtimestamp(int(ts) / 1000).strftime("%H:%M:%S")
    except (TypeError, ValueError, OSError):
        stamp = datetime.now().strftime("%H:%M:%S")
    level = str(entry.get("level") or "I")[:1].upper()
    tag = str(entry.get("tag") or "APP")
    message = str(entry.get("message") or "")
    device = str(entry.get("device") or "")
    prefix = ""
    suffix = ""
    if sys.stdout.isatty():
        prefix = LEVEL_COLORS.get(level, "")
        suffix = RESET
    line = f"{stamp} {level} [{tag}] {message}"
    if device:
        line += f"  ({device})"
    print(f"{prefix}{line}{suffix}", flush=True)
    stack = entry.get("stack")
    if stack:
        for stack_line in str(stack).splitlines():
            print(f"        {stack_line}", flush=True)


def normalize_entry(raw: object, remote: str) -> dict:
    if isinstance(raw, dict):
        entry = dict(raw)
    else:
        entry = {"level": "I", "tag": "STREAM", "message": str(raw)}
    entry.setdefault("ts", int(time.time() * 1000))
    entry.setdefault("level", "I")
    entry.setdefault("tag", "APP")
    entry["message"] = str(entry.get("message") or "")
    entry.setdefault("remote", remote)
    if entry.get("stack") is not None:
        entry["stack"] = str(entry.get("stack") or "")
    return entry


def build_page(port: int, ips: list[str], apk: Path) -> str:
    primary = ips[0] if ips else "127.0.0.1"
    page = HTML_PAGE
    page = page.replace("__HOST__", primary)
    page = page.replace("__PORT__", str(port))
    page = page.replace("__APK_NAME__", apk.name)
    return page


HTML_PAGE = """<!doctype html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>MeshClient · debug logs</title>
<style>
  :root {
    color-scheme: dark;
    --bg: #0d1117;
    --panel: #161b22;
    --line: #30363d;
    --text: #e6edf3;
    --muted: #8b949e;
    --accent: #58a6ff;
    --ok: #3fb950;
    --warn: #d29922;
    --err: #f85149;
  }
  * { box-sizing: border-box; }
  body {
    margin: 0; background: var(--bg); color: var(--text);
    font: 14px/1.45 ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  }
  header {
    position: sticky; top: 0; z-index: 5;
    background: rgba(13, 17, 23, .94); backdrop-filter: blur(8px);
    border-bottom: 1px solid var(--line);
    padding: 12px 18px;
  }
  h1 { font: 600 18px/1.2 system-ui, sans-serif; margin: 0 0 4px; }
  .sub { color: var(--muted); font: 12px/1.4 system-ui, sans-serif; }
  .sub a { color: var(--accent); text-decoration: none; }
  .toolbar {
    display: flex; flex-wrap: wrap; gap: 8px; align-items: center;
    margin-top: 12px;
  }
  input[type=search], button, .button {
    background: var(--panel); color: var(--text);
    border: 1px solid var(--line); border-radius: 8px;
    padding: 7px 10px; font: 13px system-ui, sans-serif;
  }
  input[type=search] { flex: 1; min-width: 180px; }
  button, .button { cursor: pointer; text-decoration: none; }
  button:hover, .button:hover { border-color: var(--accent); }
  .button.apk { color: var(--ok); font-weight: 600; }
  #status { color: var(--muted); font: 12px system-ui, sans-serif; margin-left: auto; }
  #status.online { color: var(--ok); }
  #status.offline { color: var(--err); }
  #logs { padding: 10px 18px 60px; }
  .log {
    display: grid; grid-template-columns: 74px 18px 120px minmax(0, 1fr);
    gap: 8px; padding: 4px 0; border-bottom: 1px solid #21262d;
    white-space: pre-wrap; overflow-wrap: anywhere;
  }
  .log .time { color: var(--muted); }
  .log .lvl { font-weight: 700; text-align: center; }
  .log .tag { color: var(--accent); }
  .log.D .lvl { color: #58a6ff; }
  .log.I .lvl { color: var(--ok); }
  .log.W .lvl { color: var(--warn); }
  .log.E .lvl, .log.F .lvl { color: var(--err); }
  .log .stack {
    grid-column: 4; margin: 2px 0 4px; color: #ffa198;
    font-size: 12px; white-space: pre-wrap;
  }
  .empty { color: var(--muted); padding: 50px 0; text-align: center; }
  .hint {
    margin-top: 8px; color: var(--muted); font: 12px/1.5 system-ui, sans-serif;
  }
  .hint code { color: var(--text); background: #21262d; padding: 2px 5px; border-radius: 5px; }
</style>
</head>
<body>
<header>
  <h1>MeshClient · отладочные логи</h1>
  <div class="sub">
    Сервер: <a href="http://__HOST__:__PORT__/">http://__HOST__:__PORT__/</a>
    · APK: <a href="/app-debug.apk">/app-debug.apk</a>
  </div>
  <div class="toolbar">
    <a class="button apk" href="/app-debug.apk">⬇ Скачать __APK_NAME__</a>
    <input id="filter" type="search" placeholder="Фильтр по тексту, тегу или уровню…">
    <button id="pause">⏸ Пауза</button>
    <button id="clear">Очистить</button>
    <span id="status">подключение…</span>
  </div>
  <div class="hint">
    Телефон и ноутбук должны быть в одной Wi-Fi сети. Debug-сборка находит сервер
    автоматически. Если не находит — соберите APK с
    <code>MESH_LOG_URL=http://__HOST__:__PORT__/log ./gradlew assembleDebug</code>
    или выполните <code>adb reverse tcp:__PORT__ tcp:__PORT__</code>.
  </div>
</header>
<div id="logs"><div class="empty" id="empty">Пока логов нет. Запустите debug-сборку приложения.</div></div>
<script>
let lastId = 0;
let paused = false;
let follow = true;
let filter = "";
const logsEl = document.getElementById("logs");
const emptyEl = document.getElementById("empty");
const statusEl = document.getElementById("status");
const filterEl = document.getElementById("filter");
const pauseEl = document.getElementById("pause");
const MAX_NODES = 5000;

function levelClass(level) {
  const l = (level || "I").toUpperCase();
  return ["V", "D", "I", "W", "E", "F"].includes(l) ? l : "I";
}

function addEntry(entry) {
  if (emptyEl) emptyEl.remove();
  const row = document.createElement("div");
  row.className = "log " + levelClass(entry.level);
  const time = document.createElement("span");
  time.className = "time";
  const ts = Number(entry.ts) || Date.now();
  time.textContent = new Date(ts).toLocaleTimeString("ru-RU");
  const lvl = document.createElement("span");
  lvl.className = "lvl";
  lvl.textContent = (entry.level || "I").toUpperCase().slice(0, 1);
  const tag = document.createElement("span");
  tag.className = "tag";
  tag.textContent = entry.tag || "APP";
  const msg = document.createElement("span");
  msg.className = "msg";
  msg.textContent = entry.message || "";
  row.append(time, lvl, tag, msg);
  if (entry.stack) {
    const stack = document.createElement("div");
    stack.className = "stack";
    stack.textContent = entry.stack;
    row.append(stack);
  }
  row.dataset.search = ((entry.level || "") + " " + (entry.tag || "") + " " + (entry.message || "") + " " + (entry.stack || "")).toLowerCase();
  applyFilter(row);
  logsEl.append(row);
  while (logsEl.childElementCount > MAX_NODES) {
    const first = logsEl.firstElementChild;
    if (!first || first === emptyEl) break;
    first.remove();
  }
  if (follow) window.scrollTo({ top: document.body.scrollHeight });
}

function applyFilter(row) {
  row.style.display = !filter || row.dataset.search.includes(filter) ? "" : "none";
}

function setStatus(text, cls) {
  statusEl.textContent = text;
  statusEl.className = cls || "";
}

async function poll() {
  if (!paused) {
    try {
      const r = await fetch("/api/logs?after=" + lastId, { cache: "no-store" });
      if (!r.ok) throw new Error("http " + r.status);
      const data = await r.json();
      for (const entry of data.entries) addEntry(entry);
      lastId = data.next || lastId;
      setStatus("онлайн · " + data.total + " записей", "online");
    } catch (e) {
      setStatus("сервер недоступен", "offline");
    }
  }
  setTimeout(poll, 700);
}

filterEl.addEventListener("input", () => {
  filter = filterEl.value.trim().toLowerCase();
  for (const row of logsEl.querySelectorAll(".log")) applyFilter(row);
});

pauseEl.addEventListener("click", () => {
  paused = !paused;
  pauseEl.textContent = paused ? "▶ Продолжить" : "⏸ Пауза";
  if (!paused) poll();
});

document.getElementById("clear").addEventListener("click", async () => {
  await fetch("/api/clear", { method: "POST" });
  lastId = 0;
  logsEl.innerHTML = '<div class="empty" id="empty">Логи очищены.</div>';
});

window.addEventListener("scroll", () => {
  follow = window.innerHeight + window.scrollY >= document.body.scrollHeight - 80;
});

poll();
</script>
</body>
</html>
"""


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "MeshLogServer/1.0"

    def log_message(self, fmt: str, *args) -> None:
        pass

    def _common_headers(self) -> None:
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "Content-Type")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Cache-Control", "no-store")

    def _send_bytes(self, code: int, body: bytes, content_type: str) -> None:
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self._common_headers()
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def _send_json(self, code: int, payload: object) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self._send_bytes(code, body, "application/json; charset=utf-8")

    def _send_text(self, code: int, text: str, content_type: str = "text/plain; charset=utf-8") -> None:
        self._send_bytes(code, text.encode("utf-8"), content_type)

    def do_OPTIONS(self) -> None:
        self.send_response(204)
        self._common_headers()
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_GET(self) -> None:
        parsed = urlparse(self.path)
        path = parsed.path
        if path == "/":
            ips = detect_lan_ips()
            html = build_page(self.server.server_port, ips, apk_path)
            self._send_text(200, html, "text/html; charset=utf-8")
        elif path == "/api/logs":
            after = 0
            try:
                after = int(parse_qs(parsed.query).get("after", ["0"])[0])
            except ValueError:
                pass
            with logs_lock:
                entries = [entry for entry in logs if entry.get("id", 0) > after]
                total = len(logs)
                next_id = logs[-1]["id"] if logs else after
            self._send_json(200, {"entries": entries, "next": next_id, "total": total})
        elif path == "/api/info":
            info = {
                "apk": str(apk_path),
                "apkName": apk_path.name,
                "apkExists": apk_path.exists(),
                "apkSize": apk_path.stat().st_size if apk_path.exists() else 0,
                "apkModified": int(apk_path.stat().st_mtime * 1000) if apk_path.exists() else 0,
                "ips": detect_lan_ips(),
                "port": self.server.server_port,
            }
            self._send_json(200, info)
        elif path in ("/app-debug.apk", "/apk"):
            if path == "/apk":
                self.send_response(302)
                self._common_headers()
                self.send_header("Location", "/app-debug.apk")
                self.send_header("Content-Length", "0")
                self.end_headers()
                return
            self._serve_apk()
        elif path == "/health":
            self._send_text(200, "ok")
        elif path == "/favicon.ico":
            self.send_response(204)
            self._common_headers()
            self.send_header("Content-Length", "0")
            self.end_headers()
        else:
            self._send_text(404, "not found")

    def do_POST(self) -> None:
        parsed = urlparse(self.path)
        if parsed.path == "/api/clear":
            with logs_lock:
                logs.clear()
            self._send_json(200, {"ok": True})
            return
        if parsed.path not in ("/log", "/logs"):
            self._send_text(404, "not found")
            return

        length = int(self.headers.get("Content-Length") or "0")
        if length > 2 * 1024 * 1024:
            self._send_text(413, "too large")
            return
        raw = self.rfile.read(length) if length else b""
        content_type = (self.headers.get("Content-Type") or "").lower()
        remote = self.client_address[0]
        entries: list[dict] = []
        try:
            if "json" in content_type or raw.lstrip().startswith((b"{", b"[")):
                payload = json.loads(raw.decode("utf-8"))
                if isinstance(payload, dict) and isinstance(payload.get("entries"), list):
                    items = payload["entries"]
                elif isinstance(payload, list):
                    items = payload
                else:
                    items = [payload]
                entries = [normalize_entry(item, remote) for item in items]
            else:
                text = raw.decode("utf-8", errors="replace")
                for line in text.splitlines():
                    if line.strip():
                        entries.append(normalize_entry(line, remote))
        except (ValueError, UnicodeDecodeError):
            self._send_text(400, "invalid log payload")
            return

        for entry in entries:
            append_log(entry)
        self._send_text(204, "")

    def _serve_apk(self) -> None:
        if not apk_path.exists():
            self._send_text(
                404,
                "APK не найден. Соберите его:\n  ./gradlew assembleDebug\n"
                f"Ожидался файл: {apk_path}",
            )
            return
        size = apk_path.stat().st_size
        self.send_response(200)
        self.send_header("Content-Type", "application/vnd.android.package-archive")
        self.send_header("Content-Disposition", f'attachment; filename="{apk_path.name}"')
        self.send_header("Content-Length", str(size))
        self._common_headers()
        self.end_headers()
        try:
            with apk_path.open("rb") as source:
                while True:
                    chunk = source.read(64 * 1024)
                    if not chunk:
                        break
                    self.wfile.write(chunk)
        except (BrokenPipeError, ConnectionResetError):
            pass


def udp_responder(port: int, http_port: int) -> None:
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    try:
        sock.bind(("0.0.0.0", port))
    except OSError as error:
        print(f"[mesh-log] UDP {port} недоступен: {error}", file=sys.stderr)
        return
    print(f"[mesh-log] UDP-обнаружение слушает :{port}", flush=True)
    while True:
        try:
            data, addr = sock.recvfrom(1024)
            if DISCOVERY_TOKEN in data:
                sock.sendto(f"MESHLOG {http_port}".encode("ascii"), addr)
        except OSError:
            continue


def main() -> int:
    parser = argparse.ArgumentParser(description="MeshClient debug log server")
    parser.add_argument("--host", default="0.0.0.0", help="HTTP bind address")
    parser.add_argument("--port", type=int, default=8765, help="HTTP port")
    parser.add_argument("--udp-port", type=int, default=8766, help="UDP discovery port")
    parser.add_argument(
        "--apk",
        default=str(ROOT / "app/build/outputs/apk/debug/app-debug.apk"),
        help="path to debug APK",
    )
    parser.add_argument("--no-udp", action="store_true", help="disable UDP discovery")
    args = parser.parse_args()

    global apk_path
    apk_path = Path(args.apk).expanduser().resolve()

    server = ThreadingHTTPServer((args.host, args.port), Handler)
    server.daemon_threads = True

    if not args.no_udp:
        threading.Thread(
            target=udp_responder,
            args=(args.udp_port, args.port),
            daemon=True,
        ).start()

    ips = detect_lan_ips()
    print("[mesh-log] Сервер запущен", flush=True)
    print(f"[mesh-log] APK: {apk_path}", flush=True)
    if apk_path.exists():
        size_mb = apk_path.stat().st_size / (1024 * 1024)
        print(f"[mesh-log] APK найден ({size_mb:.1f} МБ)", flush=True)
    else:
        print("[mesh-log] APK пока не собран — ссылка вернёт 404", flush=True)
    print("[mesh-log] Откройте в браузере:", flush=True)
    for ip in ips or ["127.0.0.1"]:
        print(f"           http://{ip}:{args.port}/", flush=True)
    print(f"           http://127.0.0.1:{args.port}/", flush=True)

    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n[mesh-log] Остановлен", flush=True)
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
