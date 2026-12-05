# Contributing to LazyTap

Thanks for wanting to help! LazyTap is free and open source, and every fix, idea, translation and bug report makes it better.

## Ways to help

- **Report a bug** or **suggest a feature**: open an [issue](https://github.com/bigyancodes/lazytap/issues/new/choose).
- **Ask a question or share an idea**: use [Discussions](https://github.com/bigyancodes/lazytap/discussions).
- **Pick up an issue** labelled [`good first issue`](https://github.com/bigyancodes/lazytap/labels/good%20first%20issue) or [`help wanted`](https://github.com/bigyancodes/lazytap/labels/help%20wanted).
- **Translate the Android app**: copy `android/app/src/main/res/values/strings.xml` to `values-<language>/strings.xml` (for example `values-ne` for Nepali) and translate the text.
- **Port the PC agent to Linux or macOS**: the phone talks to the PC with a small, documented protocol ([docs/protocol-v2.md](docs/protocol-v2.md)), so a new agent can be written in any language. Open a Discussion first so we can plan it together.

## Build it yourself

### Windows agent (C#, .NET 10)

1. Install the [.NET 10 SDK](https://dotnet.microsoft.com/download).
2. Double-click `windows\run-agent.bat`. It builds and starts the agent with a tray icon and a pairing QR code.
3. Optional: `windows\publish.bat` makes a single `LazyTapAgent.exe`, and `windows\build-installer.bat` makes the installer (needs [Inno Setup](https://jrsoftware.org/isinfo.php)).

### Android app (Kotlin, Jetpack Compose)

1. Open the `android/` folder in Android Studio and let Gradle sync.
2. Plug in a phone with USB debugging on (Android 9+) and press **Run ▶**.
3. Scan the QR code from the PC to pair.

Release builds need your own signing key; see `android/keystore.properties.example`. Never commit a keystore or `keystore.properties`.

## Making a change

1. **Fork** the repo and create a branch: `git checkout -b fix-trackpad-scroll`.
2. Keep each pull request focused on one thing.
3. Test on a real phone and PC if you can, and say in the PR what you tested.
4. Follow the style you see around you: Kotlin official style on Android, standard .NET style on Windows.
5. If you change the phone ↔ PC messages, update [docs/protocol-v2.md](docs/protocol-v2.md).
6. Add a line to `CHANGELOG.md` for anything users will notice.
7. Open the pull request and fill in the template.

## Ground rules

- **Privacy first.** LazyTap has no cloud, no account, no ads and no tracking. Changes that add analytics, ads or a server in the middle won't be accepted.
- **Security matters.** This app controls someone's computer. Found a security problem? Please don't open a public issue; see [SECURITY.md](SECURITY.md).
- **Be kind.** Everyone here is learning. Be respectful in issues, PRs and Discussions.

By contributing, you agree that your contribution is licensed under the [MIT License](LICENSE).
