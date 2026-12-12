# WristPipe roadmap

## Phase 0 — project foundation

- [x] Create the phone and Wear OS app modules.
- [x] Add an initial architecture and security boundary.
- [x] Run successful Android builds in GitHub Actions.
- [x] Generate and commit the Gradle Wrapper.
- [x] Configure the same application ID for phone/watch Data Layer communication.
- [x] Add a foreground bidirectional ping/pong connectivity test.
- [x] Verify phone/watch connectivity on the actual Realme and OnePlus Watch 4.

## Phase 1 — one-file MP3 transfer (first functional milestone)

Implementation is in progress on `feature/mp3-transfer`. Items marked implemented still require a successful build and on-device test.

- [x] Select one MP3 on the phone with the system document picker.
- [x] Calculate source size and SHA-256 without loading the entire file into memory.
- [x] Send versioned transfer metadata and receive an explicit acceptance/rejection.
- [x] Stream bytes through ChannelClient using bounded buffers.
- [x] Save to a temporary file in watch app-private storage.
- [x] Verify file length and SHA-256 on the watch.
- [x] Promote only a verified file into the watch's app-private music folder.
- [ ] Build both APKs and validate the transfer on the actual Realme and OnePlus Watch 4.
- [ ] Confirm the received file's SHA-256 matches the source in a device test.
- [ ] Add a browsable local library and offline playback.
- [ ] Transfer the file back and verify the checksum again.
- [ ] Validate interrupted transfers, duplicate offers, and low-storage behavior.

**Acceptance criterion:** source, watch copy, and returned copy have identical SHA-256 values; playback works with the phone disconnected.

## Phase 2 — dependable media library

- [ ] Local library and metadata database.
- [ ] Transfer history, progress, cancellation, retry, and recovery after disconnect.
- [ ] Storage usage and delete controls.
- [ ] MP3 metadata and artwork.

## Phase 3 — broader media support

- [ ] MP4 transfer and local playback.
- [ ] Additional audio formats only after compatibility testing.
- [ ] Better watch playback controls and media session integration.

## Phase 4 — online features (deliberately deferred)

- [ ] Research lawful and technically supportable online discovery sources.
- [ ] Streaming and downloads only where the source and content rights permit them.
- [ ] Keep this separate from the offline library and transfer core.

No online extraction, NewPipe modification, or downloader is part of Phase 1.
