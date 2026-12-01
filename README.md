# LazyTap 🛋️👆

**Stay lazy. Tap it.** Control your Windows PC from your Android phone: trackpad, keyboard, media, volume and power. Fast, private, no ads, no account, no cloud.

> **Status: v0.1 "spike".** It's the first working build, made for testing speed and feel on your own home Wi-Fi.
> Encryption (TLS + QR pairing) arrives in v0.2, so for now only use it on networks you trust.

## What works in v0.1

| Area | Features |
| --- | --- |
| Trackpad | 1-finger move with acceleration, tap = left click, 2-finger tap = right click, 2-finger scroll, hold buttons for drag, speed slider |
| Keyboard | Type text (Unicode, any language), special keys (Enter, Esc, Tab, arrows…), shortcuts (Alt+Tab, Win+D, Ctrl+C/V/Z, Alt+F4) |
| Media | Play/pause, next, previous, seek (arrow keys), fullscreen (F) |
| Volume | Up, down, mute; **the phone's volume buttons control PC volume** |
| Power | Lock, sleep, restart / shut down (30 s countdown, cancellable) |
| Connection | Wi-Fi, 6-digit PIN pairing, live ping display |

## Quick start

### 1. Windows agent (on your laptop)

Requirements: Windows 10/11 and the [.NET 10 SDK](https://dotnet.microsoft.com/download).

```powershell
cd windows\LazyTap.Agent
dotnet run
```

The agent prints your PC's **IP address** and a **6-digit PIN**.
When Windows Firewall asks, allow access on **Private networks** only.

### 2. Android app (on your phone)

Requirements: Android Studio (latest), a phone with Android 9+.

1. Open the `android/` folder in Android Studio and let Gradle sync. Accept any version-upgrade suggestions it offers.
2. Turn on Developer options + USB debugging on your phone and plug it in.
3. Press **Run ▶**.
4. In the app, enter the IP and PIN shown by the agent, then tap **Connect**.

Phone and PC must be on the **same Wi-Fi** (or the PC connected to the phone's hotspot).

## Project layout

```
lazytap/
├─ android/                 Kotlin + Jetpack Compose phone app
│  └─ app/src/main/java/com/bigyancodes/lazytap/
│     ├─ MainActivity.kt    entry point, volume-key mapping
│     ├─ net/               LazyTapClient (TCP commands + UDP motion)
│     └─ ui/                Connect screen, Remote screen, Trackpad, theme
├─ windows/LazyTap.Agent/   C# .NET 10 agent
│  ├─ AgentServer.cs        TCP/UDP server, PIN pairing, sessions
│  ├─ CommandHandler.cs     text command dispatcher
│  ├─ InputService.cs       SendInput: mouse, keyboard, media, volume
│  ├─ PowerService.cs       lock, sleep, restart, shutdown
│  └─ Native.cs             Win32 P/Invoke declarations
└─ docs/
   └─ protocol-v0.md        wire protocol used by both sides
```

## How it works

1. The phone opens a TCP connection to the PC (port **47800**) and sends the PIN.
2. The agent replies with a random 128-bit session token.
3. Clicks, keys, media, volume and power travel over TCP (reliable).
4. Cursor movement and scrolling travel over UDP (port **47801**). They're tagged with the session token and a sequence number, so a lost packet never makes the cursor lag.
5. The agent turns each message into a Windows action using `SendInput`, `LockWorkStation` and `SetSuspendState`.

See [docs/protocol-v0.md](docs/protocol-v0.md) for the full message format.

## Known limitations (v0.1)

- Traffic isn't encrypted yet; the PIN stops casual access but not someone sniffing your network. → **v0.2: TLS 1.3 + QR pairing with pinned keys**
- The cursor can't control admin (elevated) windows or the UAC prompt. → signed agent with `uiAccess` later
- Seek uses arrow keys; volume uses media keys. → **v0.3: SMTC seek + now-playing, Core Audio exact volume**
- No brightness yet, no Bluetooth yet, and the agent is a console window, not a tray app yet.

## Roadmap

- [x] v0.1 spike: Wi-Fi trackpad, keyboard, media, volume, power
- [ ] v0.2: TLS 1.3 + QR pairing, mDNS auto-discovery, tray agent, installer with firewall rule
- [ ] v0.3: Now Playing card (SMTC) with seek, Core Audio volume slider, laptop brightness
- [ ] v0.4: Bluetooth (RFCOMM) + zero-install Bluetooth HID mode
- [ ] v1.0: Quick Settings tile, widgets, per-app mixer, external monitor brightness, Play Store release

## Testing the speed

The header in the app shows the round-trip **ping** to your PC. On good home Wi-Fi expect single-digit to low-double-digit milliseconds. If it jumps around:
- use 5 GHz Wi-Fi,
- keep the phone's screen on (the app does this automatically while connected),
- turn off battery saver on the phone.
