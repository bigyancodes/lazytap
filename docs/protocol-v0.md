# LazyTap protocol v0 (spike)

Both apps must follow this document exactly. Version string: `LT1`.

## Ports

| Port | Transport | Purpose |
| --- | --- | --- |
| 47800 | TCP | Pairing + commands (reliable, ordered) |
| 47801 | UDP | Pointer motion and scrolling (fast, lossy-tolerant) |

## 1. Pairing (TCP)

All TCP messages are UTF-8 text lines ending in `\n`.

```
phone → PC   HELLO LT1 <pin> <base64(deviceName)>
PC → phone   WELCOME <token-hex-32> <base64(pcName)>
        or   DENIED <human readable reason>
```

- `<pin>`: the 6 digits shown by the agent.
- `<token-hex-32>`: 16 random bytes as hex. It identifies the session on the UDP channel.
- After 5 wrong PINs the agent refuses all pairing for 60 seconds.
- The agent closes the connection if `HELLO` doesn't arrive within 10 seconds.

## 2. Commands (TCP, after WELCOME)

| Command | Meaning |
| --- | --- |
| `PING <n>` | Agent replies `PONG <n>` (used to measure round-trip time) |
| `CLICK L\|R\|M` | Click left / right / middle |
| `DOWN L\|R\|M`, `UP L\|R\|M` | Press / release a button (drag) |
| `SCROLL <amount>` | Wheel; 120 = one notch, negative = down |
| `KEY <name>` | Tap a key: `ENTER BACKSPACE TAB ESC SPACE LEFT RIGHT UP DOWN HOME END PGUP PGDN DELETE WIN F1–F12` or a single letter/digit |
| `COMBO <a>+<b>[+<c>]` | Shortcut, e.g. `ALT+TAB`, `WIN+D`, `CTRL+C` (modifiers `CTRL ALT SHIFT WIN`) |
| `TEXT <base64(utf8)>` | Type text exactly (Unicode) |
| `VOL UP\|DOWN\|MUTE` | System volume keys |
| `MEDIA PLAYPAUSE\|NEXT\|PREV\|STOP` | Media keys |
| `POWER LOCK\|SLEEP\|SHUTDOWN\|RESTART\|CANCEL` | Power; shutdown/restart use a 30 s countdown that `CANCEL` aborts |

Only `PING` gets a reply. Unknown commands are ignored and logged.

## 3. Motion (UDP)

Each datagram is exactly 28 bytes, big-endian:

| Offset | Size | Field |
| --- | --- | --- |
| 0 | 2 | Magic `"LT"` (0x4C 0x54) |
| 2 | 1 | Version = 1 |
| 3 | 1 | Type: 1 = move, 2 = scroll |
| 4 | 16 | Session token (raw bytes) |
| 20 | 4 | Sequence number (uint32, increments per packet) |
| 24 | 2 | dx (int16); 0 for scroll |
| 26 | 2 | dy (int16); for scroll = wheel amount |

The agent drops a datagram if:
- the token is unknown,
- the sender IP differs from the paired TCP connection's IP, or
- the sequence number isn't newer than the last one accepted.

The phone batches movement and sends at most one move and one scroll packet every 8 ms.

## Security note

v0 isn't encrypted. The PIN, the token and all commands can be read by someone on the same network. v0.2 replaces this with TLS 1.3 and mutually pinned keys exchanged via QR code.
