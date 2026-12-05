# Security policy

LazyTap lets a phone control a PC, so security problems are taken seriously.

## Reporting a problem

**Please don't report security problems in public issues.** Instead, use GitHub's private reporting:

1. Go to the [Security tab](https://github.com/bigyancodes/lazytap/security) of this repository.
2. Click **Report a vulnerability**.
3. Describe the problem, how to reproduce it, and which versions are affected.

You'll get a reply as soon as possible, and you'll be credited in the release notes when the fix ships (unless you'd rather not be).

## Supported versions

Only the latest release gets security fixes. Please update both the phone app and the PC app.

## How LazyTap protects you

See the threat model in [docs/protocol-v2.md](docs/protocol-v2.md). In short: TLS with a pinned certificate, one-time QR pairing, per-phone keys that can be revoked from the PC, signed mouse packets, no cloud servers, and a visible notice on the PC whenever its screen is being viewed.
