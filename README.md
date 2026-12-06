# Pocket Clipboard

Pocket Clipboard lets an Android phone send a photo to a macOS computer. The macOS receiver writes the image to the system clipboard, shows a notification, and can optionally archive the image to 7bu through a token supplied by the Android app.

## Features

- Six-digit pairing code with refresh support.
- Android camera and gallery selection.
- Pairing code and 7bu token cached locally; the token is encrypted with Android Keystore.
- Custom relay server URL can be configured on both Android and macOS clients.
- On macOS, choose `配置服务器 URL…` from the application menu; changing it creates a new pairing session.
- macOS automatic clipboard copy, notification, launch at login, and image-host link copy.
- Server-side fan-out: computer delivery is independent from 7bu archive success.

## Repository Layout

- `android-app/`: native Android client.
- `mac-app/`: native macOS receiver.
- `server.mjs`: lightweight relay API.
- `docs/api.md`: relay API and 7bu integration details.
- `public/`: download website; release packages are generated into `public/downloads/`.
- `scripts/package-release.py`: generate client archives and SHA-256 checksums after building both clients.
- `pocket-clipboard.service`: systemd unit example.

## Build

Build Android with Android Studio or `android-app/gradlew assembleDebug` after setting the local Android SDK path. Build macOS with `cd mac-app && ./build.sh`.

Application packages are published in the [Releases](../../releases) section rather than committed to the source tree.

To package a release, build Android with `cd android-app && ./gradlew assembleDebug`, build macOS with `cd mac-app && ./build.sh "$PWD/build/Pocket Clipboard.app"`, then run `npm run package:release` at the repository root. Outputs appear in `dist/` and `public/downloads/`.

## Security

Do not commit real 7bu tokens, server environment files, Android `local.properties`, or signing keys. The relay accepts a per-upload `X-Sevenbu-Token` header from the Android client over HTTPS and never sends that token to the macOS receiver.

## 1.0.5 performance fixes

The macOS receiver keeps a Server-Sent Events connection for immediate image notifications, with conditional metadata polling as a fallback when the event stream is unavailable or misses an event. It downloads each new image once. Image decoding runs off the UI thread; network and image failures back off, and refreshed pairing sessions cancel stale requests. Quitting the macOS app does not trigger an automatic restart; login startup remains configurable through the existing LaunchAgent.

Android samples images before allocating pixels, builds a small preview in its worker, and permits only one upload at a time. The relay expires image data independently of polling, limits retained buffers and concurrent work, and streams downloads with backpressure. See [API limits](docs/api.md) and [the issue list](docs/performance-2026-10-16.md).

Run relay regressions with `npm test`. On macOS, run receiver regressions with:

```sh
swiftc mac-app/RelayClient.swift tests/mac-receiver/main.swift -framework Cocoa -o /tmp/pocket-receiver-tests
/tmp/pocket-receiver-tests
```
