# LazyTap protocol v2 (`LT2`)

Used from LazyTap v0.2. Replaces [protocol-v0.md](protocol-v0.md); the two versions don't interoperate.

## Ports

| Port | Transport | Purpose |
| --- | --- | --- |
| 47800 | TCP + TLS | Pairing, login, commands |
| 47801 | UDP | Pointer motion + scroll, HMAC-signed |
| 47802 | UDP | Discovery ("where is my PC?") |

## Identity and trust

- On first run the agent creates an ECDSA P-256 self-signed certificate (valid 10 years).
  It's stored in `%LOCALAPPDATA%\LazyTap\identity.bin`, encrypted with Windows DPAPI.
- The **fingerprint** is the uppercase hex SHA-256 of the certificate's DER bytes.
- The phone learns the fingerprint from the QR code and **pins** it: any other certificate fails the TLS handshake.
  There are no certificate authorities and no trust-on-first-use.

## Pairing link (QR code)

```
lazytap://pair?v=2&h=<ip1>,<ip2>&p=47800&f=<fingerprint>&c=<code>&n=<base64url(pcName)>
```

| Field | Meaning |
| --- | --- |
| `h` | The PC's IPv4 addresses, normal LAN first, VPN (e.g. Tailscale) last |
| `p` | TCP port |
| `f` | Certificate fingerprint (64 hex characters) |
| `c` | One-time pairing code: 12 random bytes, base64url. Valid 5 minutes, single use, and only while the pairing window is open |
| `n` | PC name, base64url without padding |

## TCP (TLS) messages

UTF-8 text lines ending in `\n`, sent inside TLS (1.3 where both sides support it, otherwise 1.2).

### First pairing

```
phone → PAIR LT2 <code> <base64(phoneName)>
PC    → PAIRED <deviceId> <base64(deviceKey)>
PC    → WELCOME <sessionId> <sessionKey> <base64(pcName)>
```

- `deviceId`: 8 random bytes as hex.
- `deviceKey`: 32 random bytes. The PC stores only its SHA-256; the phone stores it encrypted with an Android Keystore AES-256-GCM key.

### Later connections

```
phone → AUTH LT2 <deviceId> <base64(deviceKey)>
PC    → WELCOME <sessionId> <sessionKey> <base64(pcName)>
```

- `sessionId`: uint32 as 8 hex digits.
- `sessionKey`: 32 random bytes as hex. A new one is made for every connection, used to sign UDP packets.

### Refusal

```
PC → DENIED <human-readable reason>
```

Five failed `PAIR`/`AUTH` attempts block new connections for 60 seconds. Removing a phone in the tray's "Paired phones" window disconnects it immediately, and its key stops working.

### Commands (after WELCOME)

Same as v0: `PING`, `CLICK`, `DOWN`, `UP`, `SCROLL`, `KEY`, `COMBO`, `TEXT`, `VOL`, `MEDIA`, `POWER`.
See [protocol-v0.md](protocol-v0.md#2-commands-tcp-after-welcome).

## UDP 47801: motion (32 bytes, big-endian)

| Offset | Size | Field |
| --- | --- | --- |
| 0 | 2 | `"LT"` |
| 2 | 1 | Version = 2 |
| 3 | 1 | Type: 1 = move, 2 = scroll |
| 4 | 4 | Session id |
| 8 | 4 | Sequence number (increments per packet) |
| 12 | 2 | dx (int16) |
| 14 | 2 | dy (int16), or the wheel amount for scroll |
| 16 | 16 | First 16 bytes of HMAC-SHA256(sessionKey, bytes 0–15) |

The agent drops a packet if:
- the session is unknown,
- the sender IP isn't the TLS connection's IP,
- the MAC is wrong, or
- the sequence number isn't newer than the last one accepted (replay protection).

Motion isn't encrypted (cursor deltas aren't secret), but it can't be forged or replayed.

## UDP 47802: discovery

```
phone → (broadcast 255.255.255.255) LTDISCOVER2
PC    → (unicast reply) LTHERE2 <fingerprint> <tcpPort> <base64(pcName)>
```

The phone only uses a reply whose fingerprint matches a paired PC. The reply just tells it where to connect; TLS pinning still decides whether it trusts that PC.

## Threat model (short)

| Threat | Covered? |
| --- | --- |
| Someone on the same Wi-Fi reads what you type | ✅ TLS |
| Someone on the same Wi-Fi sends keystrokes or commands to your PC | ✅ Needs a device key, which only comes from scanning the QR code on the PC's screen |
| Fake PC pretending to be yours | ✅ Certificate pinning |
| Injected or replayed mouse movement | ✅ HMAC + sequence numbers + source IP check |
| PIN/code guessing | ✅ 96-bit one-time codes, 5-minute window, lockout |
| Malware already running on your PC or phone | ❌ Out of scope |

## v0.3 additions (still `LT2`, backwards compatible)

### Live state

```
phone → SUBSCRIBE
PC    → ART <artId> <base64 jpeg>        (when the artwork changes; ≤ 320 px)
PC    → STATE <base64 json>              (whenever something changes)
```

`STATE` JSON:

```json
{
  "media": { "app": "Spotify", "title": "…", "artist": "…", "album": "…",
             "status": "playing|paused|stopped", "positionMs": 61234, "durationMs": 215000,
             "canSeek": true, "canNext": true, "canPrev": true, "artId": "3FA2…" },
  "volume": { "level": 42, "muted": false },
  "brightness": { "supported": true, "level": 70 }
}
```

- `media` is `null` when nothing is playing; `volume` is `null` if there's no audio device.
- While playing, the phone animates `positionMs` itself. The PC only re-sends on a real change: pause/play, new track, seek, volume, brightness, or a position jump of more than 1.5 s.

### New commands

| Command | Meaning |
| --- | --- |
| `MEDIA PLAYPAUSE\|NEXT\|PREV\|STOP` | Now uses Windows media controls (SMTC) first, media keys as a fallback |
| `SEEK <ms>` | Jump to a position |
| `SEEKBY <±ms>` | Jump forward/back (arrow keys as a fallback for players without seeking) |
| `VOLSET <0-100>` | Exact system volume |
| `MUTE ON\|OFF` | Mute / un-mute |
| `BRIGHT <0-100>` | Laptop screen brightness |

## v0.4 additions: Bluetooth

### Full protocol over Bluetooth RFCOMM
- Service UUID `6c4df600-1a2b-4c3d-8e9f-4c617a795461`, service name "LazyTap".
- The Windows listener requires an **encrypted, authenticated** Bluetooth link (`BluetoothEncryptionWithAuthentication`), so only phones already paired in Windows can connect. No TLS on top: the Bluetooth link encryption protects the stream.
- The PC speaks first, so the phone can tell which paired computer it reached:
  ```
  PC    → LTPC <fingerprint> <base64(pcName)>
  phone → AUTH LT2 <deviceId> <base64(deviceKey)>      (only if the fingerprint matches a paired PC)
  PC    → WELCOME …
  ```
- No UDP over Bluetooth, so pointer movement uses a text command:

| Command | Meaning |
| --- | --- |
| `MOVE <dx> <dy>` | Relative pointer movement (Bluetooth only; Wi-Fi uses signed UDP) |

### Zero-install mode (Bluetooth HID)
The phone registers as a standard HID combo device (Android `BluetoothHidDevice`, Android 9+). It needs no protocol: the computer's built-in keyboard/mouse drivers handle it.

| Report ID | Device | Layout |
| --- | --- | --- |
| 1 | Keyboard | modifiers, reserved, 6 key slots |
| 2 | Mouse | buttons (3 bits), dx, dy, wheel (int8) |
| 3 | Consumer control | one 16-bit usage (play/pause 0xCD, next 0xB5, previous 0xB6, mute 0xE2, volume ±0xE9/0xEA, brightness ±0x6F/0x70) |

## v0.5 additions: timer

| Command | Meaning |
| --- | --- |
| `TIMER SLEEP <minutes>` | Put the PC to sleep in 1–1440 minutes (replaces any running timer) |
| `TIMER SHUTDOWN <minutes>` | Shut down in N minutes (then the usual 30 s warning, cancellable with `POWER CANCEL`) |
| `TIMER LOCK <minutes>` | Lock in N minutes |
| `TIMER CANCEL` | Cancel the running timer |

The state JSON gets a `timer` field: `{"action":"SLEEP","endsAtMs":1764583200000}` (Unix time in ms, so every phone can count down on its own), or `null` when no timer is running.

### Phone-side behaviour (no protocol change)
- **Dead-link detection:** the phone pings every 2 s; after 5 pings in a row with no answer it closes the connection. (Counting pings, not seconds, so a phone dozing with its screen off isn't mistaken for a dead link.)
- **Auto-reconnect:** after an established connection drops, the phone retries with `AUTH` (Wi-Fi, then Bluetooth) at 0.5 s, 1 s, 2 s, 3 s, then every 5 s, for ~2 minutes. It never retries after `DENIED` or a certificate mismatch.

## v0.6 additions

| Command | Reply | Meaning |
| --- | --- | --- |
| `MIXER` | `MIXER <base64 JSON>` | Per-app volumes: `[{"id":"spotify","name":"Spotify","level":80,"muted":false,"active":true}]`. One entry per app (all its streams), `id` = process name, `"system"` = system sounds |
| `APPVOL <id> <0-100>` | – | Set an app's volume (also un-mutes it when raised) |
| `APPMUTE <id> ON\|OFF` | `MIXER …` | Mute / un-mute an app; replies with the new list |
| `CLIP <base64 text>` | – | Put text on the PC's clipboard (max 100,000 characters) |
| `GETCLIP` | `CLIP <base64 text>` | The PC's clipboard text (empty if none) |
| `OPEN <base64 url>` | – | Open a link in the PC's default browser. **Only http:// and https://** are accepted; anything else is ignored |

`BRIGHT` and the state's `brightness` now also cover external monitors via DDC/CI when the PC has no built-in (WMI) screen.

## v1.1 additions: screen viewing

Phone → PC:

| Command | Meaning |
| --- | --- |
| `VIEW START <monitor> <maxWidth> <quality> <fps> [sharpen]` | Start streaming (or change settings). `monitor` 0 = main, then left to right; `maxWidth` 320–2560 px; JPEG `quality` 20–95; `fps` 1–30; `sharpen` 1 (default) = send one crisp full-size picture (quality 92, up to 2560 px) when the screen has been still for 350 ms, 0 = off. Always off over Bluetooth (v1.2) |
| `VIEW STOP` | Stop streaming (sent when the Screen tab closes or the app goes to the background) |
| `VIEWACK <frameId>` | The phone has decoded a frame |
| `CLICKAT <monitor> <x> <y> [L\|R\|D]` | Move the pointer to x, y (0–1 on that monitor) and click: Left, Right or Double |
| `MOVEAT <monitor> <x> <y>` | Just move the pointer there |

PC → phone:

| Message | Meaning |
| --- | --- |
| `FRAME <id> <monitor> <monitorCount> <width> <height> <base64 jpeg>` | One picture of the monitor |
| `CURSOR <x> <y>` | Pointer position, 0–1 on the viewed monitor; `-1 -1` = on another monitor. Sent up to ~30×/s, only when it moves |
| `VIEWDENIED` | Screen viewing is switched off on the PC (tray menu) |

How it stays light and real-time:
- **Capture + scale in one GDI call** (StretchBlt, halftone) at the phone's requested size, in physical pixels (the agent is per-monitor DPI aware).
- **Unchanged frames are skipped** (pixel hash), so a still screen costs almost nothing.
- **At most 2 frames in flight**: the PC waits for `VIEWACK` before sending more, so a slow link lowers the frame rate instead of adding delay. Missing acks are forgiven after 3 s.
- **Sharp when still** (v1.2): moving content uses the chosen size and quality; once nothing has changed for 350 ms and every frame has been acknowledged, one extra high-quality, full-size `FRAME` is sent. The next change goes back to normal frames.
- **The pointer is separate** from the pictures, so it moves smoothly even at low frame rates.
- **Streams only while the Screen tab is visible**; the PC shows a notification when viewing starts and can turn it off ("Allow phones to view the screen", saved in `HKCU\Software\LazyTap`).

