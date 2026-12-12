# WristPipe architecture

## Product boundary

WristPipe is an independent phone/watch application pair. It does not integrate by modifying NewPipe and does not depend on NewPipe internals. The installed NewPipe 0.29.1 remains unchanged.

## Components

### Phone app

- Presents a document picker through the Storage Access Framework.
- Reads the selected media as a stream; it does not need broad storage access.
- Calculates a SHA-256 checksum before sending.
- Starts, monitors, pauses/retries, and cancels transfer jobs.
- Receives files sent back by the watch and verifies them.

### Watch app

- Receives media into app-private storage.
- Verifies size and SHA-256 before marking an item complete.
- Maintains a local media catalogue.
- Plays local audio offline.
- Exposes transfer status and storage information in a watch-friendly UI.

### Shared transfer contract

Use the Wearable Data Layer, with responsibilities separated by API:

- **DataClient**: small metadata and catalogue state that should synchronize.
- **MessageClient**: short control messages such as offer, accept, cancel, and status request.
- **ChannelClient**: streaming file bytes. Do not send an entire MP3/MP4 as a large MessageClient payload.

The phone and watch application modules must share the same Android `applicationId` for their Wearable Data Layer messages to be addressed to the matching app on the paired device. Their Kotlin namespaces may remain different.

The foreground connectivity smoke test uses a small MessageClient ping/pong. It is only a connectivity check.

The first MP3 transfer implementation is being developed on `feature/mp3-transfer`. The phone uses the Storage Access Framework document picker, calculates the source length and SHA-256 with a bounded buffer, and sends a versioned offer containing transfer ID, display name, MIME type, byte length, and SHA-256. The watch validates the metadata and asks the user to accept or reject. After acceptance, the phone opens a ChannelClient channel and streams the bytes; the watch writes to an app-private temporary file, verifies exact length and SHA-256, then renames the verified file into its app-private `music` folder. This first slice is foreground-only and does not yet include a browsable library, playback, retry/recovery, or reverse transfer. Its code must pass CI and a real-device transfer test before being treated as validated.

## Transfer state machine

`OFFERED → ACCEPTED → TRANSFERRING → VERIFYING → COMPLETED`

Failure and cancellation are explicit terminal or retryable states. A partially received file must never appear as a completed library item. Write to a temporary file, verify length and checksum, then atomically rename it into the media library.

## Reliability requirements

- Stream data in bounded buffers; never load the whole media file into memory.
- Use unique transfer IDs and make control messages idempotent.
- Validate filenames and never trust a remote path.
- Detect disconnects and retain enough state to report/retry safely.
- Verify SHA-256 on both sides.
- Keep a transfer log that avoids private media content.
- Do not delete the sender's original file after a successful transfer.

## Playback and library

For the first audio milestone, use AndroidX Media3 ExoPlayer/MediaSession for local playback. The media catalogue should store metadata and app-owned file references, not arbitrary absolute paths. MP4 playback and richer library features come after the MP3 transfer path is proven.

## Security and permissions

Use the Storage Access Framework on the phone. Keep received media in app-private storage initially. Request only permissions required by a concrete feature. Do not request broad file access merely for convenience.

Signing keys and secrets are never part of the repository. See [SECURITY.md](SECURITY.md).
