package app.wristpipe.watch

import android.media.MediaPlayer

/**
 * Owns playback state transitions while the Activity retains UI and lifecycle state.
 * The player session and audio-focus components remain the single owners of their domains.
 */
internal class WatchPlaybackController(
    private val session: WatchPlaybackSession,
    private val audioFocusController: WatchAudioFocusController,
    private val focusCoordinator: WatchPlaybackFocusCoordinator,
    private val isCurrentPlayer: (MediaPlayer) -> Boolean,
    private val isPrepared: () -> Boolean,
    private val isPlaying: () -> Boolean,
    private val setPlaying: (Boolean) -> Unit,
    private val setStatus: (String) -> Unit,
    private val consumePauseOnPrepared: () -> Boolean,
    private val resetPlaybackPosition: () -> Unit,
    private val ensurePlaybackServiceRunning: () -> Unit,
    private val updatePlaybackProgress: (MediaPlayer) -> Unit,
    private val updateVolumeLabel: () -> Unit
) {
    fun startPreparedPlayback(
        player: MediaPlayer,
        playingMessage: String,
        waitingMessage: String = "Audio in attesa della disponibilità del sistema."
    ) {
        if (!isCurrentPlayer(player)) return

        if (consumePauseOnPrepared()) {
            // Il player appena preparato è già all'inizio: non chiamare pause()
            // prima di start(), perché MediaPlayer non è ancora nello stato Started.
            resetPlaybackPosition()
            setPlaying(false)
            focusCoordinator.clearResumeRequest()
            setStatus("Playlist riportata all'inizio. In pausa.")
            updateVolumeLabel()
            return
        }

        ensurePlaybackServiceRunning()
        if (audioFocusController.isHeld) {
            try {
                session.start(player)
                setPlaying(true)
                focusCoordinator.clearResumeRequest()
                setStatus(playingMessage)
            } catch (error: Exception) {
                setPlaying(false)
                focusCoordinator.clearResumeRequest()
                setStatus("Impossibile avviare la riproduzione: ${error.localizedMessage ?: "errore"}")
            }
        } else {
            // Il brano è pronto, ma partirà soltanto dopo AUDIOFOCUS_GAIN.
            focusCoordinator.requestResumeAfterFocusGain()
            setPlaying(false)
            setStatus(waitingMessage)
        }
    }

    fun toggle(player: MediaPlayer?) {
        val current = player ?: return
        if (!isPrepared()) return

        if (isPlaying()) {
            session.pause(current)
            updatePlaybackProgress(current)
            setPlaying(false)
            focusCoordinator.clearResumeRequest()
            setStatus("Riproduzione in pausa.")
        } else if (audioFocusController.request()) {
            session.start(current)
            setPlaying(true)
            setStatus("Riproduzione ripresa.")
        } else {
            setStatus("Audio occupato da un'altra applicazione.")
        }
    }
}
