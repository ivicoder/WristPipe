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

The project uses Android Gradle Plugin 9.4.0, Gradle 9.6.0, JDK 17, and Kotlin Compose compiler plugin 2.4.10. It compiles against Android SDK 37. The SDK Manager package is named `platforms;android-37.0`; the CI workflow creates the directory alias expected by AGP.

With Android SDK 37 installed:

```bash
gradle :wristpipe-phone:assembleDebug :wristpipe-watch:assembleDebug
```

GitHub Actions builds both debug APKs and publishes them as workflow artifacts. The Gradle Wrapper will be generated and committed after the first successful build.

## Security and repository visibility

The repository is currently public. Source code and documentation are therefore public. Never commit signing keystores, passwords, API tokens, private media, personal data, or local configuration. Release-signing material must be stored in GitHub Actions Secrets and never in Git history.

See [the architecture](docs/ARCHITECTURE.md), [the roadmap](docs/ROADMAP.md), and [the security notes](docs/SECURITY.md).
