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
