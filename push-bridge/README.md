# 🔒 PRIVATE — Allioyth Push Bridge (do not publish yet)

> **Keep this on your private VPS only. Do not push this branch, this folder,
> or any bridge URL/token to the public GitHub repo until the owner says so.**

## Why this exists

Allioyth already captures every notification that Android posts to the
notification shade (via `NotificationListenerService`) — including FCM pushes
*after* the source app displays them.

What Android deliberately does **not** allow is reading another app's
*silent / data-only* FCM payload: those messages are delivered privately to
the target app's `FirebaseMessagingService` and never touch the notification
shade, so no third-party app can observe them with standard APIs.

The Push Bridge closes that gap for apps/servers **you control**:

```
source app / your server ──mirror──▶ Push Bridge (your VPS) ──poll──▶ Allioyth phone ──▶ your Telegram
        (data-only FCM)          POST /push (Bearer)        GET /poll?since=<id>
```

## Run it on your VPS

Requires Python 3.9+ only (standard library, nothing to install).

```bash
mkdir -p /opt/allioyth-push-bridge
cp server.py /opt/allioyth-push-bridge/
cd /opt/allioyth-push-bridge

# Long random secret - keep it only here and in Allioyth Settings:
export PUSH_BRIDGE_TOKEN="$(openssl rand -hex 32)"
export HOST=127.0.0.1 PORT=8787 DB_PATH=./push_bridge.db
python3 server.py
```

Test it (spawns its own throwaway instance):

```bash
python3 test_server.py
curl -s http://127.0.0.1:8787/health
curl -s -X POST http://127.0.0.1:8787/push \
  -H "Authorization: Bearer $PUSH_BRIDGE_TOKEN" -H 'Content-Type: application/json' \
  -d '{"title":"Hello","body":"silent push test","app":"MyApi","priority":"high"}'
curl -s "http://127.0.0.1:8787/poll?since=0" -H "Authorization: Bearer $PUSH_BRIDGE_TOKEN"
```

## Reach it from the phone (pick one, private first)

1. **Private tunnel (recommended):** bind `127.0.0.1` and expose only over
   Tailscale/WireGuard, e.g. `tailscale serve --bg http://127.0.0.1:8787`
   or SSH tunnel. Allioyth's cleartext allowance exists for this case.
2. **HTTPS reverse proxy:** put Caddy/nginx in front with a real certificate,
   e.g. Caddy:
   ```
   push-bridge.your-domain.example {
       reverse_proxy 127.0.0.1:8787
   }
   ```
   Then use `https://push-bridge.your-domain.example` as the bridge URL.

Never expose port 8787 directly to the internet without HTTPS + the token.

### systemd unit (optional)

```ini
[Unit]
Description=Allioyth Private Push Bridge
After=network.target

[Service]
WorkingDirectory=/opt/allioyth-push-bridge
Environment=PUSH_BRIDGE_TOKEN=put-the-long-secret-here
Environment=HOST=127.0.0.1
Environment=PORT=8787
Environment=DB_PATH=/opt/allioyth-push-bridge/push_bridge.db
ExecStart=/usr/bin/python3 /opt/allioyth-push-bridge/server.py
Restart=on-failure

[Install]
WantedBy=multi-user.target
```

## Configure Allioyth (Android)

Settings → Telegram Bridge card:

- **Push Bridge URL:** `https://push-bridge.your-domain.example` (a trailing
  `/` or `/poll` is tolerated)
- **Push Bridge Token:** the same `PUSH_BRIDGE_TOKEN`
- **Private Push Bridge switch:** ON → tap **Save Settings**

The phone polls every 30 seconds, forwards new pushes to your Telegram chat
as cards, and remembers its cursor (`lastPushBridgeId`) so nothing repeats.
`priority: "high"` cards are non-silent and bypass Quiet Hours; normal
priority cards arrive silently. Changing the bridge URL resets the cursor.

## Feed it

- **Your own server:** alongside sending FCM, POST the same payload to
  `POST /push` (see curl above). Fields: `title`, `body`, `app`, `priority`
  (`normal|high`), `url`, `source`, `data` (flat key/value object).
- **Your own Android app:** mirror inside its `FirebaseMessagingService`
  — see `examples/SourceAppFirebaseRelay.kt.txt`.
- **Apps you don't control:** impossible to capture silently, and deliberately
  out of scope — Allioyth still captures them the moment they post a visible
  notification.

## Notes

- Storage: local SQLite (`push_bridge.db`); keeps newest 1000 pushes / 30 days.
- All endpoints except `/health` require the Bearer token (constant-time compared).
- `.env`, `*.db`, and `__pycache__/` are git-ignored in this folder.
- This folder and the Android client changes live on the private branch
  `private/push-bridge`. Nothing here is published until the owner asks.
