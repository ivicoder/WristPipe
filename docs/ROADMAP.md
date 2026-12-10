# WristPipe roadmap

## Phase 0 — project foundation

- [x] Create the phone and Wear OS app modules.
- [x] Add an initial architecture and security boundary.
- [x] Run successful Android builds in GitHub Actions.
- [x] Generate and commit the Gradle Wrapper.
- [x] Configure the same application ID for phone/watch Data Layer communication.
- [x] Add a foreground bidirectional ping/pong connectivity test.

## Phase 1 — one-file MP3 transfer (first functional milestone)

- [ ] Verify phone/watch connectivity on the actual Realme and OnePlus Watch 4.
- [ ] Select one MP3 on the phone with the system document picker.
- [ ] Send transfer metadata and receive an explicit acceptance.
- [ ] Stream bytes through ChannelClient.
- [ ] Save to a temporary file on the watch.
- [ ] Verify file length and SHA-256.
- [ ] Promote the verified file into the watch library.
- [ ] Play it offline on the watch.
- [ ] Transfer it back and verify the checksum again.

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
