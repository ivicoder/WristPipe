package app.wristpipe.watch

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.PowerManager

/** Creates consistently configured platform players for every WristPipe playback source. */
internal class WatchMediaPlayerFactory(
    context: Context,
    private val audioAttributes: AudioAttributes
) {
    private val appContext = context.applicationContext

    fun create(): MediaPlayer = MediaPlayer().apply {
        setAudioAttributes(audioAttributes)
        setWakeMode(appContext, PowerManager.PARTIAL_WAKE_LOCK)
    }
}
