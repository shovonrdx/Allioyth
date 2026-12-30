# Allioyth — Social & Business Profile Setup Pack

Copy-paste ready content for Facebook Business Page and Google Business Profile.
Both platforms require **you** to log in with your own personal account — a page
cannot be created on your behalf without that login.

---

## 1. Facebook Business Page

**Create at:** https://www.facebook.com/pages/create → choose **Business or Brand**

| Field | Value |
|---|---|
| **Page name** | Allioyth |
| **Category** | *Software* (or *Product/Service → Software*) |
| **Username** | `@allioyth` (if taken: `@allioyth.app` / `@allioythapp`) |

### About / Bio (short, 101 chars max)
```
Self-hosted Android notification bridge & Telegram remote control hub. No root, no analytics.
```

### Description (long)
```
Allioyth is an open-source, self-hosted Android app that forwards your notifications,
OTPs, SMS, missed calls and WhatsApp media straight to your private Telegram chat — with
GPS location, OTA updates, a PIN vault and remote-control commands.

✅ Notification bridge (OTP, SMS, calls, messaging)
✅ WhatsApp media forwarder (voice notes, photos, PDFs)
✅ Telegram bot remote control (battery, location, ring, lock)
✅ Verified in-app OTA updates
✅ PIN & Biometric encrypted vault
✅ 100% self-hosted — no cloud relay, no subscription, no analytics
✅ No root, no Shizuku, no Accessibility Service

Educational & personal use only — install on devices you own.

🌐 Website: https://shovonrdx.github.io/Allioyth/
💻 GitHub: https://github.com/shovonrdx/Allioyth
⬇️ Download APK: https://github.com/shovonrdx/Allioyth/releases/latest
```

### Website / Links
- Website: `https://shovonrdx.github.io/Allioyth/`
- GitHub: `https://github.com/shovonrdx/Allioyth`
- Download: `https://github.com/shovonrdx/Allioyth/releases/latest`

### Profile picture
- App icon: `app/src/main/res/drawable/ic_launcher_allioyth.xml` (purple "A" logo)
- Screenshots to post: `docs/images/app-dashboard-vault.jpg`,
  `docs/images/telegram-cards-ui.jpg`, `docs/images/telegram-control-panel.jpg`

### Contact / Location
- Skip physical location (it's a software project, not a storefront).

---

## 2. Google Business Profile

**Create at:** https://business.google.com/create

> ⚠️ Note: Google Business Profile is designed for **local businesses with a
> serviceable address**. For an open-source app you can register as an **online
> business** (no storefront) and choose **"Service business"** or **"Brand"**,
> or simply skip GBP and rely on the GitHub Pages site + Search Console.

| Field | Value |
|---|---|
| **Business name** | Allioyth |
| **Business category** | Software company (or App developer) |
| **Business type** | Online / Service business |
| **Website** | https://shovonrdx.github.io/Allioyth/ |
| **Phone / Address** | Leave blank if not applicable (online business) |
| **Service area** | Worldwide (online only) |

### Description (750 chars)
```
Allioyth is an open-source Android notification bridge that forwards OTPs, SMS,
missed calls and WhatsApp media to your private Telegram chat. It is self-hosted,
requires no root, and includes GPS location, OTA updates, a PIN vault and remote
control commands. Educational & personal use only. Available free on GitHub.
```

### Verification
- Google will ask to verify ownership — the easiest method is the **website
  meta tag / Search Console** route using `https://shovonrdx.github.io/Allioyth/`.
  Add the verification token to `docs/index.html` `<head>` and push.

---

## 3. Recommended: Google Search Console (do this first)

This is the real SEO unlock for Google indexing:

1. Go to https://search.google.com/search-console
2. Add property → **URL prefix**: `https://shovonrdx.github.io/Allioyth/`
3. Verify via **HTML tag** — add the `<meta name="google-site-verification" ...>`
   to `docs/index.html` and push to `main` (Pages rebuilds in ~30s).
4. Submit sitemap: `https://shovonrdx.github.io/Allioyth/sitemap.xml`
5. Click **Request Indexing** for the homepage.

---

## Artwork note
The app icon is currently a vector drawable (Android XML). For social profiles
you'll need a **1024×1024 PNG**. Ask the maintainer to export one, or I can
generate one from the vector design.
