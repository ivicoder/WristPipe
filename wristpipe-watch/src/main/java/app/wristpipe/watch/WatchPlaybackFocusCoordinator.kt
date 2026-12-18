package app.wristpipe.watch

import android.media.AudioManager

/**
 * Coordinates playback reactions to audio-focus changes.
 * Activity-specific effects are injected so focus policy stays independent
 * from Compose state and the MediaPlayer implementation.
 */
internal class WatchPlaybackFocusCoordinator(
    private val audioFocusController: WatchAudioFocusController,
    private val isPlaying: () -> Boolean,
    private val hasPlayer: () -> Boolean,
    private val isPrepared: () -> Boolean,
    private val pauseAndUpdateProgress: () -> Unit,
    private val resumePreparedPlayback: () -> Unit,
    private val restoreVolume: () -> Unit,
    private val setPlaying: (Boolean) -> Unit,
    private val setStatus: (String) -> Unit
) {
    var resumeAfterFocusGain: Boolean = false
        private set

    fun requestResumeAfterFocusGain() {
        resumeAfterFocusGain = true
    }

    fun clearResumeRequest() {
        resumeAfterFocusGain = false
    }

    fun handleFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                audioFocusController.updateFocusState(true)
                restoreVolume()
                if (resumeAfterFocusGain && isPrepared()) {
                    resumePreparedPlayback()
                }
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                resumeAfterFocusGain = isPlaying() || (hasPlayer() && !isPrepared())
                audioFocusController.updateFocusState(false)
                runCatching { if (isPlaying()) pauseAndUpdateProgress() }
                setPlaying(false)
                setStatus("Riproduzione sospesa per una chiamata o un audio prioritario.")
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                clearResumeRequest()
                audioFocusController.updateFocusState(false)
                runCatching { pauseAndUpdateProgress() }
                setPlaying(false)
                setStatus("Audio interrotto da un'altra app.")
            }
        }
    }
}
