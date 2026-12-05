# LazyTap version history

## v1.2.0 — Swipe, sharper screen, new Media

- **Swipe between sections:** swipe left or right to move between Trackpad, Screen, Media, Keys, Slides and Power. On Trackpad and Screen (where your finger controls the PC), swipe along the new tab bar at the bottom instead.
- **New tab bar** at the bottom, closer to your thumb, and a cleaner connection header.
- **Sharper screen view:**
  - New quality options: Saver, Smooth, **HD** and **Ultra** (full resolution).
  - "Sharp when still": when the PC's screen stops changing, it sends one extra crisp, full-size picture, so small text is easy to read, while moving things stay fast. Off on Saver and Bluetooth.
  - Smoother scaling on the phone, and a compact toolbar so the picture gets more room.
- **New Media screen:** big album artwork, a card tinted with the artwork's colours, larger play controls, and Fullscreen/Esc buttons below the volume.
- Trackpad: the pad gets more space; the speed slider and help moved out of the way.
- **Sharper album art:** the PC sends covers up to 640 px with high-quality scaling, the phone never blows a small cover up until it's blurry, and wide video thumbnails keep their shape.
- **Sharper album covers, automatically:** the PC finds a 600 px cover for the song that's playing (by title and artist, via Apple's iTunes Search) and uses it when it matches. Kept in memory only. Can be switched off in the tray menu ("Sharper album covers"); see the privacy policy.

## v1.1.0 — Live screen view

- New **Screen** tab: see the PC's screen live on your phone.
  - Tap the picture to click there, hold to right-click, tap twice to double-click, pinch to zoom.
  - Full-screen landscape view, a typing bar, and a monitor switch for PCs with several screens.
  - Quality presets: Data saver, Smooth (default) and Sharp. Bluetooth starts on Data saver.
- Built to be light and real-time: the PC only sends pictures that changed, waits for the phone to show each one (no growing delay), and sends the mouse pointer separately so it moves smoothly.
- Privacy: the PC shows a notification when its screen is being viewed, and "Allow phones to view the screen" in the tray menu turns it off. Streaming stops as soon as the Screen tab or the app is closed.

- Android controls: all six sections stay visible, Fullscreen and Esc are pinned on Media, and Power directly exposes Lock, Sleep, Restart and Shut down. Agent-only actions are visibly disabled with an explanation in keyboard-only Bluetooth mode.

## v1.0.0 — Free release

Everything in LazyTap is free: no ads, no account and no in-app purchases.

- Windows installer (`LazyTap-Setup-1.0.0.exe`): Start-menu shortcut, start with Windows, firewall rule, clean uninstall. No .NET install needed.
- "Get the phone app" link in the tray menu and pairing window.
- Android app targets Android 16 (API 36) and has an optimised, signed release build for Google Play.
- "Stay connected with the screen off" helper with steps for Xiaomi, Samsung, Oppo, Vivo, Huawei and others.
- Website, privacy policy, Google Play listing text and a step-by-step release guide (`docs/RELEASE.md`).

## v0.6.0 — Customization and PC integration

- Per-app volume mixer and mute controls.
- Custom shortcut, text, and website buttons.
- Android Share menu integration: Send to PC.
- Clipboard transfer in both directions.
- Brightness controls for supported external DDC/CI monitors.
- Welcome tour and settings for theme, trackpad speed, scrolling, vibration, and screen timeout.

This release also contains the v0.4 and v0.5 milestones below. They were developed in the same working folder without separate saved source snapshots. Their first published source snapshot is v0.6.0.

### v0.5 milestone — Background controls and convenience

- LazyTap branding and app icons.
- Background connection, media notification, and lock-screen controls.
- Automatic reconnect, Quick Settings tile, and home-screen remote widget.
- Presentation controls and sleep/shutdown timer.

### v0.4 milestone — Bluetooth

- Bluetooth RFCOMM fallback when Wi-Fi is unavailable.
- Zero-install Bluetooth HID keyboard, trackpad, and media remote mode.

## v0.3.0 — Live media and secure pairing

Source snapshot: `4d2bec851291ff00d40227982e8cd016660457d4`.

- Now Playing with artwork and seek controls.
- Exact system volume and supported laptop brightness controls.
- Includes the v0.2 security and convenience work: TLS certificate pinning, QR pairing, per-device keys, signed pointer packets, PC discovery, Windows tray app, and autostart.

The v0.2 work was incorporated into v0.3 without a separate saved source snapshot.

## v0.1.0 — First Wi-Fi remote

Source snapshot: `674ccf29d434623100081ed72aaa005ce7125edb`.

- Wi-Fi trackpad, keyboard, media, volume, and Windows power controls.
- PIN pairing with TCP commands and UDP pointer movement.
- Historical testing spike; predates encrypted pairing.

## Release downloads

See [GitHub Releases](https://github.com/bigyancodes/lazytap/releases).

From v1.0.0, the Windows installer is self-contained (no .NET needed) and the APK is release-signed. The v0.6.0 APK is a debug-signed Android testing build, and the v0.6.0 Windows x64 agent package requires the .NET 10 Desktop Runtime. Historical releases provide their original source snapshots; historical binaries are not attached.
