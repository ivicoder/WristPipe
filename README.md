# WristPipe

**Multimedia companion for OnePlus Watch 4 — Android + Wear OS.**

WristPipe is a separate project. It does not modify, replace, or patch the NewPipe app installed on the phone.

## First milestone

Prove reliable, bidirectional transfer of a single MP3 file between the Android phone and the watch:

1. Select an MP3 on the phone using Android's Storage Access Framework.
2. Transfer it to the watch over the Wearable Data Layer.
3. Save it in WristPipe's private media storage on the watch.
4. Verify the received bytes with SHA-256.
5. Play the file offline on the watch.
6. Transfer it back to the phone and verify the checksum again.

Only after this path is reliable will the project grow into a media library, MP4 support, and online discovery/streaming features.

## Target devices

- Phone: realme GT Neo 2 (RMX3370), Android 13.
- Watch: OnePlus Watch 4, Wear OS 6.
- Existing phone app: NewPipe 0.29.1 — left untouched.

## Repository layout

- `wristpipe-phone/`: Android companion app.
- `wristpipe-watch/`: Wear OS app.
- `docs/ARCHITECTURE.md`: system design and transfer protocol.
- `docs/ROADMAP.md`: staged delivery plan.

## Build

The project uses Gradle 9.6.0, Android Gradle Plugin 9.4.0, JDK 17, and Kotlin 2.5.0 (Compose compiler plugin). Android Gradle Plugin 9 has built-in Kotlin support.

From the repository root, with Android SDK installed:

```bash
gradle :wristpipe-phone:assembleDebug :wristpipe-watch:assembleDebug
```

The GitHub Actions workflow runs the same debug build and publishes both APKs as workflow artifacts. A Gradle Wrapper will be generated and committed as part of the first verified build environment setup; until then the build uses the installed Gradle command.

## Security and repository visibility

The repository is currently public. Source code and documentation are therefore public. Never commit signing keystores, passwords, API tokens, private media, personal data, or local configuration. Release-signing material must be stored in GitHub Actions Secrets and never in Git history.

See [the architecture](docs/ARCHITECTURE.md), [the roadmap](docs/ROADMAP.md), and [the security notes](docs/SECURITY.md).
