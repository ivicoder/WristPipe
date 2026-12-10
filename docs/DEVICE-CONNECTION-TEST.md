# Phone/watch connection smoke test

This is a foreground connectivity test, not the media transfer implementation.

## Requirements

- Install the WristPipe phone APK on the paired Android phone.
- Install the WristPipe watch APK on the Wear OS watch.
- Both apps use the same Android application ID: `app.wristpipe`.
- Google Play services and the Wear OS Data Layer must be available.
- Keep both WristPipe screens open while testing.

## Test

1. Open WristPipe on the phone and on the watch.
2. On the phone, tap **Cerca orologio e invia ping**.
3. The phone should report that the ping was sent; the watch should report that it received the ping and sent a reply.
4. The phone should then report **Connessione bidirezionale verificata con l'orologio**.
5. Repeat in the opposite direction using **Ping telefono** on the watch.

## What this proves (and what it does not)

A successful PONG confirms that the two installed WristPipe apps can discover a connected Data Layer node and exchange a small MessageClient message while both screens are active.

It does not yet prove background delivery, file transfer, ChannelClient streaming, offline storage, or playback. The ping listener is intentionally attached only while the activity is visible; a later milestone will add a lifecycle-aware background receiver for transfer jobs.
