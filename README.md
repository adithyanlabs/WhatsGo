<p align="center">
  <img src="docs/whatsgo-icon-readme.svg" alt="WhatsGo icon" width="96">
</p>

<h1 align="center">WhatsGo</h1>

<p align="center">An open-source, unofficial WhatsApp companion client for Android.</p>

<p align="center">
  <img src="docs/screenshots/link.jpg" alt="Link your phone" width="23%">
  <img src="docs/screenshots/chats.jpg" alt="Chat list" width="23%">
  <img src="docs/screenshots/chat.jpg" alt="Conversation" width="23%">
  <img src="docs/screenshots/sticker.jpg" alt="Sticker maker" width="23%">
</p>

## Features

- Anti view-once, deleted messages and edit history
- Read receipts on reply, hidden typing and online status
- Send audio as a voice note, and media in original quality
- Sticker maker with sound
- Save profile photos and statuses
- Chats, groups, channels, status updates and themes
- Voice and video calls (experimental)

## Requirements

- Android 7.0 or newer
- A 64-bit ARM (`arm64-v8a`) device
- An existing WhatsApp account on your phone

## Download

Get the APK from [GitHub Releases](https://github.com/adithyanlabs/WhatsGo/releases).

The [nightly build](https://github.com/adithyanlabs/WhatsGo/releases/tag/nightly) is rebuilt on every push to `main`. It is for testing and may contain unfinished changes.

## Built with

| Part | Technology |
|---|---|
| App | Kotlin, Jetpack Compose, Material 3 |
| Messaging engine | Go, [hypermeow](https://github.com/polymorfa/hypermeow) (a fork of whatsmeow) |
| Bridge | gomobile |
| Storage | SQLite and Room |
| Build | Gradle |

## Build from source

You need JDK 17, the Android SDK and NDK, Go 1.26.5 and gomobile.

```bash
git clone https://github.com/adithyanlabs/WhatsGo.git
cd WhatsGo/go
GOFLAGS=-mod=mod gomobile bind -target=android/arm64 -androidapi 24 -ldflags="-s -w" -o ../app/libs/engine.aar .
cd ..
./gradlew assembleDebug
```

The APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

## Project layout

```text
app/    Android application
go/     Go messaging engine
proto/  Engine event definitions
tools/  Code generation scripts
docs/   Notes and icon
gradle/ Gradle wrapper and version catalog
```

## Support

Questions and bug reports: [Telegram support](https://t.me/whatsgosupport).

## Thanks

Thanks to [whatsmeow](https://github.com/tulir/whatsmeow) and [hypermeow](https://github.com/polymorfa/hypermeow).

## Disclaimer

WhatsGo is an independent project. It is not affiliated with, endorsed by, or associated with WhatsApp or Meta. WhatsApp is a trademark of its owner. WhatsGo relies on an unofficial implementation of the WhatsApp Web API, and using it can get your account restricted or banned.

## License

Copyright © 2026 Adithyan

WhatsGo is licensed under the [GNU General Public License v3.0](LICENSE). It comes with no warranty.
