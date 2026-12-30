# Allioyth — Startup Guide

## First-Time Launch

### 1. Onboarding Flow
On your **first launch** (if the app has never been configured), a 3-step dialog appears:

| Step | Question | Action |
|------|----------|--------|
| **1/3** | "Allioyth turns your secondary Android phone into a self‑hosted Telegram bridge." | Grant **Notification Access** in Android Settings → Apps → Allioyth → Notification Access. Tap **Continue**. |
| **2/3** | "Add your Telegram Bot Token and Chat ID." | Open BotFather, create a bot, copy the **Bot Token**. Get your Chat ID (send `/start` to @userinfobot or check @MyTelegramBot). Enter both in the fields. Tap **Continue**. |
| **3/3** | "Enable the bridge (optional, for silent/data‑only pushes)." | - **Save**: Bridge is enabled; FCM payloads are mirrored silently to your VPS (no visible Android notifications affected).<br>- **Skip**: Bridge disabled; you can configure it later from **Settings → Telegram Bridge**.<br>Tap **Save & Finish** or **Skip**. |

The onboarding won't show again unless you clear the `first_launch` shared preference.

### 2. Configuring the Telegram Bridge (after onboarding)
1. Open **Settings** (bottom navigation → **Settings** tab).
2. Ensure **Master Forwarding** is **ON** (required to start the notification service).
3. Enter your **Bot Token** and **Chat ID** in the fields.
4. (Optional) Enter a **Push Bridge URL** (default: `http://127.0.0.1:8787`) and **Token** if you have a private VPS bridge.
5. Toggle **Bridge Poller** on/off (30‑second poll interval).
6. Tap **Save**.

### 3. Private Push Bridge — VPS Deployment (optional)
The push bridge is a stdlib Python + SQLite service. It is **disabled by default**; no remote push is performed.

**Bridge server** (`push-bridge/server.py`):
- Binds to `127.0.0.1:8787`
- Two endpoints:
  - `POST /push` — Bearer‑authenticated. Source app (e.g. FirebaseMessagingService) posts a data‑only FCM payload.
  - `GET /poll` — Bearer‑authenticated. Allioyth app polls for mirrored payloads.
- Stores payloads in `push-bridge/push_bridge.db` (SQLite).
- No external dependencies; Python 3 stdlib only.

**To deploy to your private VPS:**
1. Copy `push-bridge/server.py` and `push-bridge/push_bridge.db` to your VPS.
2. Edit `.env.example` → rename to `.env` and set `BEARER_TOKEN`.
3. Run: `python3 push-bridge/server.py` (or use systemd/service).
4. In Allioyth Settings, set **Push Bridge URL** to `http://<VPS_IP>:8787` and **Bridge Token** to the value you set.
5. Enable the **Bridge Poller**.

**Security notes**:
- Cleartext (`http://`) is allowed for private tunnels only.
- Do **not** expose the bridge to the public internet unless you add TLS.
- The bridge token is stored encrypted via `EncryptedSharedPreferences`.

### 4. Verifying Everything Works
- **Visible notifications**: Unchanged — Allioyth continues to forward notifications to Telegram as before.
- **Bridge**: If configured, you should see data‑only payloads arrive on your VPS (no notification appearing in the Android status bar for those messages).
- **Unit tests**: `testDebugUnitTest` → 41/41 pass. `assembleDebug` and `assembleRelease` both succeed.

## Quick Checklist
- [ ] Complete onboarding on first launch
- [ ] Enable **Master Forwarding** in Settings
- [ ] Enter **Bot Token** and **Chat ID**
- [ ] (Optional) Deploy push bridge to VPS and configure URL/token
- [ ] Toggle **Bridge Poller** on if using private bridge
- [ ] Run `testDebugUnitTest` to verify 41/41 tests pass

---
*All configuration is stored locally on the device. No data is sent to public servers unless you deploy the private push bridge to your own VPS.*

## 5. Shutdown & Resume (VPS Auto-Shutdown)

### Problem
Your VPS shuts down after certain time/inactivity. You want assurance that state is saved so you can resume from where you left off — not just for Allioyth, but for future projects too.

### Best Solutions

#### Option A: Use `suspend` instead of `stop` (Recommended, zero code)
The instabox sandbox **preserves full memory and process state** on suspend.
- **Before you're done for the day**: `instabox suspend m_agrl4fyhssq6n7gd44lstnznwq`
- All processes (push-bridge server, Android emulator, etc.) resume exactly as they were.
- No scripts, no data loss, instant resume.
- *Use this 95% of the time.*

#### Option B: Snapshot before `stop` (If you must stop)
If you need to `stop` (e.g., billing, long break), take a disk snapshot first:
```bash
# Before stopping, create a named snapshot
instabox snapshot create m_agrl4fyhssq6n7gd44lstnznwq "2026-12-29-before-shutdown"

# Then stop
instabox stop m_agrl4fyhssq6n7gd44lstnznwq

# To resume later:
instabox snapshot restore m_agrl4fyhssq6n7gd44lstnznwq "2026-12-29-before-shutdown"
# The machine restores exactly — push-bridge, files, everything preserved.
```

#### Option C: Pre-shutdown save script (For DB/config backups)
If you want file-level backups before stopping (supplements Option B), run this script:
```bash
bash /data/workspace/.shutdown-save.sh
```
This saves:
- ✅ Allioyth `push-bridge/push_bridge.db`
- ✅ Any `.env` files (project credentials/configs)
- ✅ Any `version.json` files
- ✅ Running process list (`ps aux`)
- Backups go to `/data/workspace/.shutdown-backups/<timestamp>/` with project-named folders.

#### Option D: Combination workflow (Recommended for all cases)
1. **Daily**: Use `instabox suspend` — no code needed, instant resume.
2. **Weekly/Long break**: Before `stop`, run `instabox snapshot create` + optionally `bash .shutdown-save.sh`.
3. **Resume**: `instabox snapshot restore` or just start the machine from snapshot.

### Allioyth-Specific Notes
- Push‑bridge SQLite DB (`push-bridge/push_bridge.db`) is saved by the script above.
- Bridge token is stored in encrypted `EncryptedSharedPreferences` — preserved on suspend/snapshot.
- Visible Android notifications are **unaffected** by suspend/stop/resume.
- Unit tests (`testDebugUnitTest` → 41/41 pass) remain valid across restarts.

### Quick Decision Table

| Situation | Action | Effort | Resume Quality |
|-----------|--------|--------|----------------|
| Done for day, resume next few hours | `instabox suspend` | 0 commands | ✅ Perfect (memory preserved) |
| Long break, must stop | `snapshot create` → `stop` | 2 commands | ✅ Perfect (disk preserved) |
| Must stop, want file backups | `.shutdown-save.sh` → `stop` | 1 command + script | ✅ Good (DB/config dumps) |
| Forgetting to save state | ⚠️ Risk of losing running process state | — | ⚠️ Without snapshot/suspend, processes die on stop |

### Future Projects
Copy `/data/workspace/.shutdown-save.sh` to any new project and adapt these three lines:
```bash
# Project‑specific DB dumps:
if [ -f /data/workspace/<PROJECT>/db/<file>.sqlite3 ]; then
    cp /data/workspace/<PROJECT>/db/<file>.sqlite3 "$SAVE_DIR/<PROJECT>/<file>.sqlite3"
fi
```
The script structure is already project‑agnostic — just add DB/env paths per project.

### Recommended Daily Workflow
1. **End of day**: `instabox suspend m_agrl4fyhssq6n7gd44lstnznwq` (or `instabox snapshot create ...` + `instabox stop` if you must).
2. **Next session**: Start the machine — it resumes from where you left off.
3. **Weekly**: Before a longer break, take a snapshot for insurance.

---
*All configuration is stored locally on the device. No data is sent to public servers unless you deploy the private push bridge to your own VPS.*