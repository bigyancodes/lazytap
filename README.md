<p align="center"><img src="docs/brand/lazytap-wordmark.png" alt="LazyTap" width="420"></p>

# LazyTap 🛋️👆

**Stay lazy. Tap it.** Control your Windows PC from your Android phone: trackpad, keyboard, media, volume and power. Fast, private, no ads, no account, no cloud.

> **Status: v1.1, free for everyone.** New: live screen view with tap-to-click. Windows installer, Android release build, website and privacy policy are ready; see [docs/RELEASE.md](docs/RELEASE.md) for publishing. Everything is free: no ads, no account, no in-app purchases.

## Download

- **Website:** https://bigyancodes.github.io/lazytap/
- **Windows 10/11:** `LazyTap-Setup-x.y.z.exe` from [Releases](https://github.com/bigyancodes/lazytap/releases/latest) (no .NET needed)
- **Android 9+:** `LazyTap-x.y.z.apk` from [Releases](https://github.com/bigyancodes/lazytap/releases/latest) (Google Play coming soon)

## Features

| Area | Features |
| --- | --- |
| Trackpad | 1-finger move with acceleration, tap = left click, 2-finger tap = right click, 2-finger scroll, hold buttons to drag, speed slider |
| Keyboard | Type text in any language, special keys (Enter, Esc, Tab, arrows…), shortcuts (Alt+Tab, Win+D, Ctrl+C/V/Z, Alt+F4…) |
| Media (v0.3) | Now Playing card: title, artist, app, **album art**, live **seek bar**, ±10 s, play/pause, next/previous, using Windows' real media controls (works with Spotify, YouTube/Netflix in browsers, Media Player, VLC…) |
| Volume (v0.3) | **Exact volume slider** + mute (Windows Core Audio); the phone's volume buttons control PC volume |
| Brightness (v0.3) | Laptop screen brightness slider (shown only when the screen supports it) |
| Power | Lock, sleep, restart / shut down (30 s countdown, cancellable) |
| Security (v0.2) | TLS with certificate pinning, one-time QR pairing, per-phone keys you can revoke, signed mouse packets |
| Convenience (v0.2) | Auto-connects on app launch, finds the PC if its IP changes, tray app, start with Windows |
| Bluetooth (v0.4) | Falls back to Bluetooth automatically when Wi-Fi isn't available (PC must be Bluetooth-paired with the phone) |
| Zero-install mode (v0.4) | Phone acts as a standard **Bluetooth keyboard + mouse + media remote** for any PC, Mac, TV or tablet. No app on the computer |
| Background (v0.5) | Stays connected when you leave the app. What's playing on the PC appears in the **notification, on the lock screen and in Quick Settings** with play/pause, next/previous, ±10 s, seek and Disconnect. Volume buttons can control the PC with the screen off |
| Auto-reconnect (v0.5) | If Wi-Fi blips or the PC sleeps for a moment, reconnects by itself (for about 2 minutes) |
| Quick Settings tile (v0.5) | Tap to connect to your PC (opens LazyTap), tap again to disconnect |
| Widget (v0.5) | Home-screen widget: now playing, play/pause, next/previous, volume, mute, lock |
| Slides (v0.5) | Presentation mode: huge Next/Back buttons, start show (F5) / from current slide, black/white screen, timer; volume buttons flip slides |
| Screen (v1.1) | See your PC's screen live on the phone. Tap to click there, hold to right-click, pinch to zoom, full-screen landscape view, multi-monitor, typing bar. Light on CPU and data: only changed frames are sent and they adapt to your connection. The PC shows a notice when it's being viewed and can turn this off |
| App volumes (v0.6) | Volume mixer: a slider and mute button for each app (Spotify, Chrome, games…) |
| My buttons (v0.6) | Make your own buttons: a shortcut (Ctrl+Shift+T), text you type often, or a website to open |
| Send to PC (v0.6) | Share a link from any app → **Send to PC** opens it on the PC; shared text goes to the PC's clipboard |
| Clipboard (v0.6) | Phone → PC and PC → phone with one tap |
| Monitor brightness (v0.6) | Desktop monitors too, over DDC/CI (if the monitor has DDC/CI switched on in its menu) |
| Settings (v0.6) | Theme (system/light/dark), trackpad speed, natural scrolling, vibration, keep screen on; welcome tour on first launch |
| Timer (v0.5) | Sleep or shut down the PC in 15 min – 2 h (great for falling asleep to a film); shown and cancellable on every phone |

## Quick start

### 1. Windows agent

Requirements: Windows 10/11 and the [.NET 10 SDK](https://dotnet.microsoft.com/download).

1. Double-click **`windows\run-agent.bat`**. It builds and starts the agent.
2. A purple **LazyTap icon** appears in the system tray (near the clock) and a **QR code** window opens.
3. If Windows Firewall asks, allow **Private networks**. Missed it? See *Troubleshooting*.

**Tray menu (right-click the icon):** Pair new phone · Paired phones (remove access) · Start with Windows · Open log · Quit.

### 2. Android app

Requirements: Android Studio (latest), a phone with Android 9+ and Google Play services.

1. Open `android/` in Android Studio and let Gradle sync. Accept version-upgrade suggestions if offered.
2. Plug in your phone (USB debugging on) and press **Run ▶**.
3. Tap **Scan QR code** and point the camera at the QR window on your PC. Done: you're paired and connected.

Next time, just open the app: it reconnects by itself.

## Bluetooth

**A) Full app over Bluetooth (no Wi-Fi):**
1. Pair once with the QR code over Wi-Fi as usual.
2. Pair the phone with the PC in **Windows Settings → Bluetooth & devices → Add device**.
3. From then on, if Wi-Fi isn't reachable, the app connects over Bluetooth by itself ("Connected · Bluetooth").

**B) Zero-install Bluetooth mode (any computer):**
1. In the app: **Bluetooth mode → Start Bluetooth mode → Make phone visible**.
2. On the computer: **Settings → Bluetooth & devices → Add device → Bluetooth**, pick your phone, accept the code.
3. The remote opens by itself. Next time, tap your computer under *Computers you've paired before*.

In zero-install mode you get the trackpad, typing (English/US layout), shortcuts, media keys, volume keys, brightness keys and Lock. Now Playing, the sliders, sleep and shut down need the PC app.

## Upgrading from v0.1

- Close the old v0.1 console window first (both use the same ports).
- Pairing replaces the PIN. Scan the QR code once.
- v0.1 and v0.2 can't talk to each other, so update both apps.

## How it works

```
Phone ──TLS 1.3/1.2 (pinned cert)── TCP 47800 ──► pairing, login, keys, clicks, media, power
Phone ──HMAC-signed UDP──────────── UDP 47801 ──► cursor movement + scrolling (fast, lossy-OK)
Phone ──broadcast "where are you?"─ UDP 47802 ──► finds the PC if its IP changed
```

Full details: [docs/protocol-v2.md](docs/protocol-v2.md), including the threat model.

## Project layout

```
lazytap/
├─ android/app/src/main/java/com/bigyancodes/lazytap/
│  ├─ MainActivity.kt        entry point, volume-key mapping
│  ├─ data/                  PairedPc, PairingStore, KeyCipher (Android Keystore)
│  ├─ net/                   Remote, LazyTapClient (TLS/UDP + Bluetooth), PairingLink, Discovery
│  ├─ hid/                   HidRemote + HidDescriptor (zero-install Bluetooth keyboard/mouse)
│  └─ ui/                    HomeScreen, BluetoothModeScreen, RemoteScreen, MediaTab, Trackpad, theme
├─ windows/
│  ├─ run-agent.bat          build + start the agent
│  ├─ publish.bat            make a single self-contained LazyTapAgent.exe
│  ├─ build-installer.bat    make LazyTap-Setup.exe (needs Inno Setup)
│  ├─ installer/LazyTap.iss  the installer script
│  ├─ allow-firewall.ps1     open the ports manually (admin)
│  └─ LazyTap.Agent/
│     ├─ TrayApp.cs          tray icon + menu
│     ├─ PairingForm.cs      QR code window
│     ├─ DevicesForm.cs      paired phones list
│     ├─ AgentServer.cs      TLS server, auth, UDP motion, discovery
│     ├─ BluetoothServer.cs  Bluetooth (RFCOMM) server
│     ├─ AgentIdentity.cs    certificate (DPAPI-encrypted on disk)
│     ├─ DeviceStore.cs      paired phones (key hashes only)
│     ├─ PairingService.cs   one-time codes
│     ├─ StateMonitor.cs     watches media/volume/brightness, pushes live updates
│     ├─ MediaService.cs     Windows media controls (SMTC): now playing, artwork, seek
│     ├─ AudioService.cs     exact volume + mute (Core Audio via NAudio)
│     ├─ BrightnessService.cs laptop brightness (WMI)
│     ├─ InputService.cs     SendInput: mouse, keyboard, media keys
│     └─ PowerService.cs     lock, sleep, restart, shut down
└─ docs/
   ├─ protocol-v2.md         current protocol + threat model
   └─ protocol-v0.md         old v0.1 protocol
```

The agent's files live in `%LOCALAPPDATA%\LazyTap\`: `identity.bin`, `devices.json`, `agent.log`.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| "Your PC didn't answer" | Is the purple tray icon there? Same Wi-Fi? Is the Wi-Fi set to **Private** in Windows settings? (The installer adds the firewall rule; for a dev build, run `windows\allow-firewall.ps1` as admin.) |
| Disconnects when the phone screen is off | Xiaomi, Samsung, Oppo, Vivo… stop background apps. In the app: ⚙ Settings → "Stay connected with the screen off". |
| "Security check failed" | The PC's identity changed (e.g. you deleted `%LOCALAPPDATA%\LazyTap`). On the phone tap **Forget**, then pair again. |
| "This phone isn't paired… any more" | It was removed in *Paired phones*. Pair again. |
| QR scanner doesn't open | It needs Google Play services. Use **Copy pairing link** on the PC and **Paste pairing link** on the phone. |
| Cursor can't click admin windows | Expected for now. Windows blocks normal apps from controlling admin windows (fixed with a signed build later). |

## Roadmap

- [x] v0.1: Wi-Fi trackpad, keyboard, media, volume, power
- [x] v0.2: TLS + QR pairing, auto-discovery, tray app, start with Windows
- [x] v0.3: Now Playing card (song, artwork, seek bar via Windows SMTC), exact volume slider, laptop brightness
- [x] v0.4: Bluetooth + zero-install Bluetooth keyboard/mouse mode
- [x] v0.5: Logo, background connection with notification/lock-screen media controls, auto-reconnect, Quick Settings tile, widget, Slides mode, sleep/shutdown timer
- [x] v0.6: Welcome tour, settings, per-app volume mixer, custom buttons, Send to PC, clipboard, external monitor brightness
- [x] v1.0: Windows installer, Android 16 + release build, background-use helper for Xiaomi/Samsung/etc., website, privacy policy, Play Store listing
- [ ] Next: publish on Google Play, code-signed installer, winget
