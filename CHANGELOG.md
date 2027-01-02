# Changelog

## v2.0.3 — 2027-01-02

### Group & Sender mute buttons
- Group chat cards now show **two buttons**: `🔇 Mute Sender` (mutes only that person) and `🔇 Mute Group` (mutes the entire group across all senders).
- Mute keys ignore WhatsApp-style unread counters like `(11 messages)`, so muting a group actually stays muted as the count changes.
- Works for any app that supplies conversation title + sender (WhatsApp, Messenger, Instagram, Telegram-style chats, etc.), including photo, document and voice note cards.
- New `/mutegroup <group name>` command; `/unmute <name>` works for both senders and groups.
- UTF-8 safe callback payloads for Bangla / Unicode names (Telegram 64-byte limit).
- Home version badge is dynamic (shows the real BuildConfig version).

## v2.0.2 — 2026-12-31

### Home screen version badge fix
- Fixed the version pill next to "Allioyth" on the home screen showing the stale hardcoded `v1.4`; it now shows `v2.0.2`.

## v2.0.1 — 2026-12-30

### Location fix
- Fixed `/location` (📍 Location button) always replying "No cached GPS fix available right now."
  - Now requests a fresh single location fix from the OS (GPS, then network) when the cached fix is older than 2 minutes.
  - Falls back to the last cached fix and shows its age (e.g. `Fix: cached 12m ago`).
  - Clear error messages when Location services are off or background location permission is missing.
- Added `ACCESS_BACKGROUND_LOCATION` permission and an Android 10+ prompt to set Location to **"Allow all the time"** so `/location` works while the app is in the background.
- Android 10 and below fallback using `requestSingleUpdate`.

### Also included in this build
- 3-step first-launch onboarding (notification access, Telegram bot setup, optional private bridge).
- `BuildConfig.VERSION_NAME` / `BuildConfig.VERSION_CODE` fields.
- Explicit `try/catch` logging for loud-ring and SMS sending instead of silent `runCatching`.

## v2.0 — Earlier
- Calculator disguise launcher (PIN + `=` to unlock).
- Native OTA update manager and Telegram command hub.
- Private Push Bridge client (data-only/silent mirroring) — disabled by default, private only.
