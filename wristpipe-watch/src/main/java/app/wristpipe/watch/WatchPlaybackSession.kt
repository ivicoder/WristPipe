package app.wristpipe.watch

import android.media.MediaPlayer

/** Owns the active platform player and centralizes its creation and release lifecycle. */
internal class WatchPlaybackSession(
    private val factory: WatchMediaPlayerFactory
) {
    var current: MediaPlayer? = null
        private set

    fun create(): MediaPlayer = factory.create().also { current = it }

    fun release(player: MediaPlayer? = current) {
        if (player == null) return
        if (current === player) current = null
        runCatching { player.release() }
    }
}
