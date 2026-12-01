# LazyTap 🛋️👆

**Stay lazy. Tap it.** Control your Windows PC from your Android phone: trackpad, keyboard, media, volume and power. Fast, private, no ads, no account, no cloud.

> **Status: v0.3.** Now Playing card with album art and a seek bar, exact volume and brightness sliders, encrypted connection, QR pairing, tray app.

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
│  ├─ net/                   LazyTapClient (TLS + UDP), PairingLink, Discovery
│  └─ ui/                    HomeScreen, RemoteScreen, MediaTab, Trackpad, theme
├─ windows/
│  ├─ run-agent.bat          build + start the agent
│  ├─ publish.bat            make a single LazyTapAgent.exe
│  ├─ allow-firewall.ps1     open the ports manually (admin)
│  └─ LazyTap.Agent/
│     ├─ TrayApp.cs          tray icon + menu
│     ├─ PairingForm.cs      QR code window
│     ├─ DevicesForm.cs      paired phones list
│     ├─ AgentServer.cs      TLS server, auth, UDP motion, discovery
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
| "Your PC didn't answer" | Is the purple tray icon there? Same Wi-Fi? Is the Wi-Fi set to **Private** in Windows settings? Run `windows\allow-firewall.ps1` as admin. |
| "Security check failed" | The PC's identity changed (e.g. you deleted `%LOCALAPPDATA%\LazyTap`). On the phone tap **Forget**, then pair again. |
| "This phone isn't paired… any more" | It was removed in *Paired phones*. Pair again. |
| QR scanner doesn't open | It needs Google Play services. Use **Copy pairing link** on the PC and **Paste pairing link** on the phone. |
| Cursor can't click admin windows | Expected for now. Windows blocks normal apps from controlling admin windows (fixed with a signed build later). |

## Roadmap

- [x] v0.1: Wi-Fi trackpad, keyboard, media, volume, power
- [x] v0.2: TLS + QR pairing, auto-discovery, tray app, start with Windows
- [x] v0.3: Now Playing card (song, artwork, seek bar via Windows SMTC), exact volume slider, laptop brightness
- [ ] v0.4: Bluetooth + zero-install Bluetooth keyboard/mouse mode
- [ ] v1.0: Quick Settings tile, widgets, per-app volume mixer, external monitor brightness, installer, Play Store
