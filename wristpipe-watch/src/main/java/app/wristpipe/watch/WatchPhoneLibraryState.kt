package app.wristpipe.watch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Observable state owned exclusively by the phone-library controller. */
internal class WatchPhoneLibraryState {
    var tracks by mutableStateOf<List<RemoteMusicTrack>>(emptyList())
        private set

    fun replaceTracks(value: List<RemoteMusicTrack>) {
        tracks = value
    }
}
