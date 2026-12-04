<div align="center">
  <img src="docs/images/pol-logo.png" alt="Pol. Logo" width="96" height="96" />
  <h1>Pol. 3.0</h1>
  <p><strong>Local-First, Zero-Cloud Windows ↔ Android Phone Bridge</strong></p>
  <p>
    SMS &amp; Smart OTP · Offline RAM-Only Bank Dashboard · Live Wi-Fi Screen Mirror &amp; Interactive Touch Control · Continuity Camera · Auto-Sync Photos · Encrypted File &amp; Screenshot Bridge · Ad-Free Desktop Toasts
  </p>
  <p>
    <img src="https://img.shields.io/badge/Version-3.0.0-2D7DFF?style=flat-square" alt="Version 3.0.0" />
    <img src="https://img.shields.io/badge/Android_APK-355_KB_Pure_Kotlin-20BC62?style=flat-square" alt="355 KB Pure Kotlin APK" />
    <img src="https://img.shields.io/badge/Cloud_%26_Play_Services-Zero-12151A?style=flat-square" alt="Zero Cloud" />
    <img src="https://img.shields.io/badge/Encryption-Wire_v2_(P--256_ECDH_%2B_AES--256--GCM)-F58E12?style=flat-square" alt="Wire v2 E2E" />
    <img src="https://img.shields.io/badge/UI-Liquid_Glass_(EN_%2F_%D9%81%D8%A7%D8%B1%D8%B3%DB%8C)-8E56FF?style=flat-square" alt="Bilingual Liquid Glass" />
  </p>
</div>

<p align="center">
  <img src="docs/images/01-hero-overview.jpg" alt="Pol 3.0 Liquid Glass Overview — Windows Desktop & Android Companion" width="100%" />
</p>

> **Pol** (*"Bridge"* in Persian) connects your Android phone directly to your Windows PC over your own **Wi-Fi**, **USB cable (ADB fallback)**, or **private VPN (Tailscale / WireGuard)** — with **no cloud servers, no user accounts, no telemetry, and zero Google Play Services**.

---

## Visual Tour & Core Features

### 1. Smart Messages, OTP Engine 2.0 & Ad-Free Desktop Toasts
<p align="center">
  <img src="docs/images/02-messages-smart-otp.jpg" alt="Smart SMS Inbox, Category Filter Pills, and Instant OTP 2.0 in Studio Light Ceramic Glass" width="100%" />
</p>

- **Smart Inbox Categorization**: Automatically separates your SMS inbox into **All**, **Personal**, **Bank & OTP**, and **Ads** — filtering Iranian commercial shortcodes (`985000…`, `لغو11`, promo campaigns) away from real conversations.
- **OTP Engine 2.0**: Detects Persian & English verification codes across **both SMS and app notifications** (banks, Telegram, Gmail, apps), ignores false positives (national IDs, postal codes, order/tracking numbers), copies codes automatically to the Windows clipboard, keeps a 10-minute in-memory quick-copy pill in the sidebar/tray, and optionally **auto-clears the clipboard** after 1–5 minutes.
- **Ad-Free Windows Desktop Toasts** *(enabled by default)*: Silently suppresses promotional SMS and marketing push notifications (discounts, flash sales, giveaways) from popping up Windows desktop banners — while **always** letting OTPs, bank transactions, direct-reply chats, and delivery/ride status alerts through.
- **Full Messaging Workflow**: Inline quick-reply right from Windows 11 toast banners, dual-SIM selection, contact autocomplete, full-history search (`Ctrl+K`), and bilingual **English / Persian (RTL + Jalali solar calendar)** support.

---

### 2. 100% Local & RAM-Only Bank Dashboard
<p align="center">
  <img src="docs/images/03-offline-bank-dashboard.jpg" alt="100% Local & RAM-Only Iranian Bank SMS Dashboard in Obsidian Dark Glass" width="100%" />
</p>

- **Zero Disk Persistence**: Banking SMS messages are streamed on demand over the encrypted tunnel and parsed **strictly in RAM** — financial messages and balances are never written to disk or sent anywhere.
- **Built for Iranian Banks**: Automatically recognizes 20+ major Iranian banks (Blu Bank, Mellat, Melli, Saman, Pasargad, Saderat, Tejarat, Sepah, Refah, Keshavarzi, Shahr, Ayandeh, Parsian, Mehr Iran, Resalat, etc.), normalizes Persian/Arabic numerals and Rial → Toman amounts.
- **At-a-Glance Financial Overview**: Displays combined **Total Balance**, per-account cards, **Today** and **Last 30 Days** inflow/outflow KPIs, a **7-day In/Out bar chart**, and a recent transaction feed with **one-click IBAN (شبا) copy**.

---

### 3. Live Wi-Fi Screen Mirror, Full Interactive Control & Shared Scratchpad
<p align="center">
  <img src="docs/images/04-mirror-remote-control.jpg" alt="Live Encrypted Wi-Fi Screen Mirror, Interactive Touch Control, Navigation Dock & Shared Scratchpad" width="100%" />
</p>

- **Encrypted Live Wi-Fi Mirror**: Streams your Android screen directly over Pol's Wire v2 binary channel (Android 14/15/16 `mediaProjection` compliant, live portrait ↔ landscape rotation support, plus an optional one-click `scrcpy` launcher if installed).
- **Full Interactive Remote Control (Zero Root, Zero Cable)**: Powered by Android's official `AccessibilityService` (`RemoteControlService`):
  - **Click** = Tap · **Click & Hold** = Long press · **Drag** = Smooth swipe · **Mouse Wheel** = Vertical scroll
  - **Right-click** = Back · **Middle-click** = Home
  - **Liquid Glass System Dock**: `◁ Back` · `○ Home` · `▢ Recents` · `▾ Notification Shade` · `📷 Screenshot` · `🔒 Lock`
  - **Direct PC Keyboard Bridge**: Type Persian or English directly into the phone's active input field (including `Backspace`, `Enter`, and `Ctrl+V` paste).
- **Phone Audio Controls & Live Shared Scratchpad**: Switch phone ringer mode (**Ring / Vibrate / Silent**), drag **Media & Ring volume** sliders in real time, and sync quick notes instantaneously in the two-way **Shared Scratchpad** between PC and Android.

---

### 4. Continuity Camera, Local Photo Auto-Sync & Screenshot Bridge
<p align="center">
  <img src="docs/images/05-camera-photos-files.jpg" alt="Continuity Camera, Local Auto-Sync Photos, Gallery & PC Screenshot Bridge" width="100%" />
</p>

- **Continuity Camera & Scan**: Click **Capture from camera** on Windows to launch your phone's camera; the captured photo streams straight to your Windows clipboard (ready to `Ctrl+V` into any document or chat) and saves to `Downloads/Pol` with a live preview banner.
- **Silent Local Auto-Sync**: Enable **Auto-sync** to watch Android's `MediaStore` and silently stream newly taken photos and screenshots to `~/Pictures/Pol Sync` (loop-safe: ignores `Pictures/Pol` so PC-sent images never bounce back).
- **PC Screenshot → Phone Clipboard (`Ctrl+Alt+V`)**: Take a Windows screenshot with `Win+Shift+S` and hit `Ctrl+Alt+V` (or click **Send PC screenshot**); Pol pushes the PNG directly into Android's `Pictures/Pol` with an instant **Share** notification action.
- **Fast Encrypted File Transfer**: Drag & drop files anywhere onto the Pol window (or share from Android's native Share Sheet) over chunked 256 KB binary streams with **SHA-256** integrity verification.

---

### 5. Zero-Cloud Security & Ultra-Lightweight Android Companion
<p align="center">
  <img src="docs/images/06-mobile-and-architecture.jpg" alt="Pol 3.0 Android Companion App (355 KB Pure Kotlin) & Wire v2 Zero-Cloud Security Architecture" width="100%" />
</p>

| Component | Technical Specification |
|---|---|
| **Transport Encryption (`Wire v2`)** | Ephemeral **P-256 ECDH + Pre-Shared Key** handshake (mutual authentication + forward secrecy), **AES-256-GCM** frames with AAD binding, bidirectional JSON + binary stream multiplexing |
| **LAN Discovery Security** | **HMAC-SHA256 authenticated UDP probes** with nonce & timestamp replay protection — prevents LAN spoofing and session-drop attacks |
| **Key Storage** | **Windows DPAPI** on PC · **Android Keystore** hardware-backed wrapping on phone |
| **Android App Footprint** | **~355 KB** R8-minified APK · **Pure Kotlin**, zero AndroidX bloat, zero Google Play Services, zero third-party cloud SDKs |
| **Connectivity Resilience** | Virtual adapter filtering (ignores WSL/Docker/VMware for clean QR pairing), **automatic USB ADB fallback** on restricted Wi-Fi, optional **VPN / Tailscale / Manual IP** mode, and **multi-device** pairing |
| **Additional Desktop Polish** | Calls log + Click-to-Dial + Decline & Quick SMS · **Auto-pause Windows media** when phone rings · Now Playing controls · **Smart privacy mode** (pauses banners when PC is locked or fullscreen/presenting) · Studio Light Ceramic & Obsidian Dark **Liquid Glass** themes |

---

## Keyboard Shortcuts

| Shortcut | Action |
|---|---|
| `Ctrl+Alt+P` | Global: show / hide Pol window |
| `Ctrl+Alt+V` | Global: push Windows clipboard (text **or** `Win+Shift+S` screenshot) to phone |
| `Ctrl+K` | Focus SMS search across full history |
| `Ctrl+N` | Start a new SMS conversation with contact autocomplete |
| `Right-click` *(on Mirror)* | Android **Back** |
| `Middle-click` *(on Mirror)* | Android **Home** |
| `Esc` *(on focused Mirror)* | Android **Back** |

---

## Quick Start

1. **Download binaries from [GitHub Releases](https://github.com/siinsiw/Pol/releases/latest)**:
   - **Android (`Pol.apk`, ~355 KB)**: Install on any Android 8.0+ phone (zero Google Play Services).
   - **Windows (`Pol-Windows-3.0.0-Portable.zip` or `Pol-Setup-3.0.0.exe`)**: Unzip and run `Pol.exe`, or run from source:
     ```bash
     pip install -r pc/requirements.txt
     pythonw pc/pol.pyw
     ```
2. **Pair once**: Open **Pol** on your phone, tap **Scan code**, and point your camera at the QR code on Windows.
3. **Grant permissions** *(Android 13+ note)*:
   - For sideloaded APKs, Android 13+ requires allowing restricted settings once before enabling **Notification Access** or **Pol Remote Control (Accessibility)**:
   - Open **Settings → Apps → Pol → ⋮ (top right) → Allow restricted settings** *(or tap **Open App info** right inside Pol)*, then enable **App notifications** and **Remote touch & keyboard control**.

---

## Project Structure

```text
Pol/
├── pc/
│   ├── pol.pyw                 # Windows desktop launcher (no console window)
│   ├── build_exe.py            # Standalone PyInstaller build script
│   ├── installer.iss           # Inno Setup 6 Windows installer script
│   ├── pol/
│   │   ├── app.py              # Main desktop bridge, RPCs, file/mirror streams, tray
│   │   ├── wire.py             # Wire v2 protocol (P-256 ECDH + AES-256-GCM + HMAC UDP)
│   │   ├── link.py             # LAN discovery, USB ADB fallback, reconnect loop
│   │   ├── bank.py             # RAM-only Iranian bank SMS parser, SMS categorizer & ad toast filter
│   │   ├── otp.py              # Bilingual OTP Engine 2.0 & 10-min history
│   │   ├── store.py            # DPAPI-encrypted device store & settings
│   │   ├── toasts.py           # Interactive Windows 11 native toast banners
│   │   ├── winutil.py          # Clipboard (text + image), hotkeys, media pause, privacy check
│   │   ├── brand.py            # Frosted Ceramic Liquid Glass icon generator
│   │   └── ui/                 # Liquid Glass HTML / CSS / JS frontend + offline mock.js
│   └── tests/
│       └── test_link.py        # End-to-end protocol, OTP, bank parser & ad filter tests
├── android/
│   └── app/src/main/java/app/pol/
│       ├── LinkService.kt          # Foreground service, Wire v2 session, RPC router, photo auto-sync
│       ├── Wire.kt                 # P-256 ECDH + AES-256-GCM + binary multiplexing
│       ├── RemoteControlService.kt # Official AccessibilityService for touch, swipe, nav & keyboard
│       ├── ScreenMirrorService.kt  # MediaProjection Wi-Fi screen mirror (rotation-aware)
│       ├── CameraCaptureActivity.kt# Continuity Camera remote capture via MediaStore
│       ├── NotifListener.kt        # App notifications, inline reply, actions & media session control
│       ├── SmsStore.kt             # SMS threads, search, dual-SIM sending, contacts & call log
│       ├── MediaStoreBridge.kt     # Photos, thumbnails, auto-sync observer & Share receiving
│       └── MainActivity.kt         # Liquid Glass Android UI (zero AndroidX)
├── dist/
│   ├── Pol.apk                 # Release R8-minified Android APK (~355 KB)
│   └── pol-logo.png            # Official Frosted Ceramic Pol. icon
└── docs/images/                # Showcase screenshots & architecture visuals
```

---

## Build, Test & Preview

```bash
# 1. Install PC dependencies
pip install -r pc/requirements.txt

# 2. Run PC unit & Wire v2 end-to-end integration tests
python pc/tests/test_link.py

# 3. Preview the Liquid Glass desktop UI in any browser with sample data
#    Open pc/pol/ui/index.html?mock  (add &theme=light or &lang=fa)

# 4. Build Android Release APK (R8 minified, ~355 KB)
cd android && ./gradlew assembleRelease

# 5. Build standalone Windows EXE & Inno Setup installer
pip install pyinstaller
python pc/build_exe.py
# Then compile pc/installer.iss with Inno Setup 6
```

---

<div dir="rtl">

## خلاصه فارسی — پُل ۳.۰ (Pol)

**پُل** یک پل ارتباطی **کاملاً آفلاین، بدون کلود، بدون اکانت و بدون Google Play Services** بین گوشی اندروید و کامپیوتر ویندوز شماست که تمام ارتباطات را به‌صورت رمزنگاری‌شده (`Wire v2` با `P-256 ECDH + AES-256-GCM`) روی وای‌فای محلی، کابل USB یا VPN شخصی انجام می‌دهد:

- **پیامک هوشمند و OTP 2.0:** تفکیک خودکار پیامک‌ها (`همه / شخصی / بانک و کد / تبلیغاتی`)، کپی خودکار رمز پویا و کدهای تأیید با پاک‌سازی امن کلیپ‌بورد و **مسدودسازی خودکار نوتیف‌های تبلیغاتی روی دسکتاپ**.
- **داشبورد بانکی ۱۰۰٪ آفلاین (فقط در RAM):** تحلیل لحظه‌ای پیامک‌های بانک‌های ایرانی (بلو، ملت، ملی، سامان، پاسارگاد و…) با نمایش مجموع موجودی، تفکیک حساب‌ها، واریز/برداشت امروز و ۳۰ روزه، نمودار ۷ روزه و کپی تک‌کلیک شبا بدون ذخیره هیچ داده‌ای روی دیسک.
- **آینه زنده و کنترل کامل گوشی روی وای‌فای:** نمایش صفحه گوشی بدون کابل و روت همراه با **کلیک، لمس طولانی، اسوایپ، اسکرول موس، نوار دکمه‌های سیستم و تایپ مستقیم فارسی/انگلیسی از کیبورد کامپیوتر** + کنترل حالت زنگ، صدا و یادداشت مشترک دوطرفه.
- **دوربین پیوسته، سینک خودکار عکس و انتقال فایل:** عکاسی از راه دور مستقیم به کلیپ‌بورد ویندوز، همگام‌سازی بی‌صدای عکس‌ها و اسکرین‌شات‌های جدید به `Pictures/Pol Sync`، ارسال اسکرین‌شات ویندوز (`Win+Shift+S` → `Ctrl+Alt+V`) به گوشی و ارسال فایل با بررسی `SHA-256`.
- **اپ اندروید فوق‌سبک (`~355 KB`):** نوشته‌شده با کاتلین خالص بدون AndroidX و بدون سرویس‌های گوگل، با طراحی دوگانه **Liquid Glass** (روشن سرامیکی و تیره شیشه‌ای) و پشتیبانی کامل از **فارسی (راست‌چین + تقویم شمسی)**.

</div>
