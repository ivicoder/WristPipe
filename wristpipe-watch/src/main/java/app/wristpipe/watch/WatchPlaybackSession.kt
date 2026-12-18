package app.wristpipe.watch

import android.media.MediaPlayer

/** Owns the active player and rejects callbacks from players that are no longer current. */
internal class WatchPlaybackSession(
    private val factory: WatchMediaPlayerFactory
) {
    var current: MediaPlayer? = null
        private set

    fun create(): MediaPlayer = factory.create().also { current = it }

    fun installPreparedListener(player: MediaPlayer, onPrepared: (MediaPlayer) -> Unit) {
        player.setOnPreparedListener { ready -> if (current === ready) onPrepared(ready) }
    }

    fun installBufferingListener(
        player: MediaPlayer,
        onBufferingChanged: (Boolean) -> Unit,
        onInfo: (what: Int, extra: Int, buffering: Boolean) -> Unit
    ) {
        player.setOnInfoListener { source, what, extra ->
            val buffering = when (what) {
                MediaPlayer.MEDIA_INFO_BUFFERING_START -> true
                MediaPlayer.MEDIA_INFO_BUFFERING_END -> false
                else -> null
            }
            if (buffering == null || current !== source) false else {
                onInfo(what, extra, buffering)
                onBufferingChanged(buffering)
                true
            }
        }
    }

    fun installCompletionListener(player: MediaPlayer, onCompletion: () -> Unit) {
        player.setOnCompletionListener { if (current === player) onCompletion() }
    }

    fun installErrorListener(player: MediaPlayer, onError: (what: Int, extra: Int) -> Unit) {
        player.setOnErrorListener { source, what, extra ->
            if (current === source) onError(what, extra)
            true
        }
    }

    fun start(player: MediaPlayer? = current) {
        requireNotNull(player) { "No active MediaPlayer" }.start()
    }

    fun pause(player: MediaPlayer? = current) {
        requireNotNull(player) { "No active MediaPlayer" }.pause()
    }

    fun seekTo(positionMs: Int, player: MediaPlayer? = current) {
        requireNotNull(player) { "No active MediaPlayer" }.seekTo(positionMs)
    }

    fun release(player: MediaPlayer? = current) {
        if (player == null) return
        if (current === player) current = null
        runCatching { player.release() }
    }
}
