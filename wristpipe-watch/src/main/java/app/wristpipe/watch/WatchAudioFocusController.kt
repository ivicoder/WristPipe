package app.wristpipe.watch

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/** Owns the platform audio-focus request independently from playback UI state. */
internal class WatchAudioFocusController(
    context: Context,
    onFocusChanged: (Int) -> Unit
) {
    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    var isHeld: Boolean = false
        private set

    var isRequested: Boolean = false
        private set

    private val focusRequest: AudioFocusRequest by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setOnAudioFocusChangeListener { change ->
                isHeld = change == AudioManager.AUDIOFOCUS_GAIN
                onFocusChanged(change)
            }
            .build()
    }

    fun request(): Boolean {
        val granted = audioManager.requestAudioFocus(focusRequest) ==
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        isHeld = granted
        isRequested = granted
        return granted
    }

    fun updateFocusState(held: Boolean) {
        isHeld = held
    }

    fun abandon() {
        if (isRequested) runCatching { audioManager.abandonAudioFocusRequest(focusRequest) }
        isRequested = false
        isHeld = false
    }
}
