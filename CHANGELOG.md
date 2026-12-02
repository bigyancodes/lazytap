# LazyTap version history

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

The v0.6.0 APK is a debug-signed Android testing build. The Windows x64 agent package requires the .NET 10 Desktop Runtime. Historical releases provide their original source snapshots; historical binaries are not attached.
