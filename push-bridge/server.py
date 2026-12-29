#!/usr/bin/env python3
"""Allioyth Private Push Bridge - self-hosted relay for silent / data-only pushes.

PRIVATE DEPLOYMENT ONLY. This server is meant to run on the owner's own VPS
(ideally bound to localhost behind a reverse proxy, or reachable only over a
private tunnel such as Tailscale/WireGuard). It accepts mirrored silent-push
payloads over authenticated HTTPS/webhook calls and hands them to the
owner's Allioyth phone, which forwards them to their private Telegram chat.

Android cannot read another app's FCM payload, so the source app/server must
mirror its data-only payload here (see README.md in this folder). Nothing in
this server talks to Google, Telegram, or any third party.

API (all except /health require: Authorization: Bearer <PUSH_BRIDGE_TOKEN>):
  GET  /health                    -> {"ok": true, ...}
  POST /push                      -> {"ok": true, "id": <id>}   (store one push)
  GET  /poll?since=<id>&limit=n   -> {"ok": true, "pushes": [...], "next": <id>}

Push JSON accepted by POST /push:
  {"title": "...", "body": "...", "app": "MyApi", "priority": "normal|high",
   "url": "https://...", "source": "optional-label", "data": {"k": "v"}}

Environment:
  PUSH_BRIDGE_TOKEN  required, long random secret (openssl rand -hex 32)
  HOST               default 127.0.0.1
  PORT               default 8787
  DB_PATH            default ./push_bridge.db (SQLite, created automatically)

Standard library only. No dependencies to install.
"""

import hashlib
import hmac
import json
import os
import sqlite3
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

TOKEN = os.environ.get("PUSH_BRIDGE_TOKEN", "").strip()
HOST = os.environ.get("HOST", "127.0.0.1").strip() or "127.0.0.1"
PORT = int(os.environ.get("PORT", "8787"))
DB_PATH = os.environ.get("DB_PATH", "./push_bridge.db")

MAX_PUSHES_KEPT = 1000
MAX_AGE_SECONDS = 30 * 24 * 3600
MAX_BODY_BYTES = 64 * 1024

_db_lock = threading.Lock()
_conn = None


def db():
    global _conn
    if _conn is None:
        _conn = sqlite3.connect(DB_PATH, check_same_thread=False)
        _conn.row_factory = sqlite3.Row
        _conn.execute(
            """
            CREATE TABLE IF NOT EXISTS pushes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL DEFAULT '',
                body TEXT NOT NULL DEFAULT '',
                app TEXT NOT NULL DEFAULT '',
                priority TEXT NOT NULL DEFAULT 'normal',
                url TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT '',
                data_json TEXT NOT NULL DEFAULT '{}',
                created_at INTEGER NOT NULL
            )
            """
        )
        _conn.commit()
    return _conn


def prune_locked():
    now = int(time.time())
    db().execute("DELETE FROM pushes WHERE created_at < ?", (now - MAX_AGE_SECONDS,))
    db().execute(
        "DELETE FROM pushes WHERE id NOT IN "
        "(SELECT id FROM pushes ORDER BY id DESC LIMIT ?)",
        (MAX_PUSHES_KEPT,),
    )
    db().commit()


def fingerprint(title, body, app):
    return hashlib.sha256(f"{title}|{body}|{app}".encode("utf-8")).hexdigest()[:16]


class Handler(BaseHTTPRequestHandler):
    server_version = "PushBridge/1.0"

    # --- helpers ---------------------------------------------------------
    def log_message(self, fmt, *args):  # concise access log, no payloads
        sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

    def send_json(self, code, obj):
        raw = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(raw)

    def authorized(self):
        supplied = ""
        auth = self.headers.get("Authorization", "")
        if auth.startswith("Bearer "):
            supplied = auth[7:].strip()
        if not supplied:
            supplied = self.headers.get("X-Bridge-Token", "").strip()
        return bool(TOKEN) and hmac.compare_digest(supplied, TOKEN)

    # --- routes ----------------------------------------------------------
    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path == "/health":
            self.send_json(200, {"ok": True, "service": "allioyth-push-bridge"})
            return
        if parsed.path in ("/poll", "/pushes"):
            if not self.authorized():
                self.send_json(401, {"ok": False, "error": "unauthorized"})
                return
            qs = parse_qs(parsed.query)
            try:
                since = int(qs.get("since", ["0"])[0])
            except ValueError:
                since = 0
            try:
                limit = int(qs.get("limit", ["20"])[0])
            except ValueError:
                limit = 20
            limit = max(1, min(limit, 100))
            with _db_lock:
                rows = db().execute(
                    "SELECT * FROM pushes WHERE id > ? ORDER BY id ASC LIMIT ?",
                    (since, limit),
                ).fetchall()
            pushes = []
            for r in rows:
                try:
                    data = json.loads(r["data_json"] or "{}")
                    if not isinstance(data, dict):
                        data = {}
                except (TypeError, ValueError):
                    data = {}
                pushes.append(
                    {
                        "id": r["id"],
                        "title": r["title"],
                        "body": r["body"],
                        "app": r["app"],
                        "priority": r["priority"],
                        "url": r["url"],
                        "source": r["source"],
                        "data": data,
                        "created_at": r["created_at"],
                        "fingerprint": fingerprint(r["title"], r["body"], r["app"]),
                    }
                )
            nxt = pushes[-1]["id"] if pushes else since
            self.send_json(200, {"ok": True, "pushes": pushes, "next": nxt})
            return
        self.send_json(404, {"ok": False, "error": "not found"})

    def do_POST(self):
        parsed = urlparse(self.path)
        if parsed.path != "/push":
            self.send_json(404, {"ok": False, "error": "not found"})
            return
        if not self.authorized():
            self.send_json(401, {"ok": False, "error": "unauthorized"})
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = 0
        if length <= 0 or length > MAX_BODY_BYTES:
            self.send_json(400, {"ok": False, "error": "invalid content length"})
            return
        try:
            payload = json.loads(self.rfile.read(length).decode("utf-8"))
        except (UnicodeDecodeError, ValueError):
            self.send_json(400, {"ok": False, "error": "invalid json"})
            return
        if not isinstance(payload, dict):
            self.send_json(400, {"ok": False, "error": "expected a json object"})
            return

        title = str(payload.get("title", "")).strip()[:200]
        body = str(payload.get("body", "")).strip()[:4000]
        if not title and not body:
            self.send_json(400, {"ok": False, "error": "title or body is required"})
            return
        app = str(payload.get("app", "")).strip()[:80] or "Push"
        priority = str(payload.get("priority", "normal")).strip().lower()
        if priority not in ("normal", "high"):
            priority = "normal"
        url = str(payload.get("url", "")).strip()[:1000]
        source = str(payload.get("source", "")).strip()[:80]
        data = payload.get("data", {})
        if not isinstance(data, dict):
            data = {"value": str(data)[:500]}
        data = {str(k)[:80]: str(v)[:500] for k, v in list(data.items())[:20]}

        with _db_lock:
            cur = db().execute(
                "INSERT INTO pushes (title, body, app, priority, url, source, data_json, created_at) "
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                (title, body, app, priority, url, source, json.dumps(data, ensure_ascii=False), int(time.time())),
            )
            db().commit()
            push_id = cur.lastrowid
            prune_locked()
        self.send_json(201, {"ok": True, "id": push_id})


def main():
    if not TOKEN:
        sys.stderr.write(
            "ERROR: PUSH_BRIDGE_TOKEN is not set. Generate one with: openssl rand -hex 32\n"
        )
        return 2
    if len(TOKEN) < 16:
        sys.stderr.write("ERROR: PUSH_BRIDGE_TOKEN is too short (use at least 16 characters).\n")
        return 2
    db()
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    sys.stderr.write(f"Allioyth Push Bridge listening on http://{HOST}:{PORT} (db={DB_PATH})\n")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
