package app.wristpipe.watch

import app.wristpipe.WristPipeDiagnosticLog

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaMetadataRetriever
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.PagerScaffoldDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.runtime.entryProvider
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.BufferedInputStream
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val PING_PATH = "/wristpipe/connection/ping"
private const val PONG_PATH = "/wristpipe/connection/pong"
private const val BATTERY_REQUEST_PATH = "/wristpipe/status/battery/request"
private const val BATTERY_RESPONSE_PATH = "/wristpipe/status/battery/response"
private const val PHONE_BATTERY_RESPONSE_TIMEOUT_MS = 6_000L
private const val PHONE_BATTERY_REFRESH_MIN_INTERVAL_MS = 5_000L
private const val OFFER_PATH = "/wristpipe/transfer/offer"
private const val ACCEPT_PATH = "/wristpipe/transfer/accept"
private const val CHANNEL_PREFIX = "/wristpipe/transfer/data/"
private const val REMOTE_LIBRARY_REQUEST = "/wristpipe/remote/library/request"
private const val REMOTE_LIBRARY_RESPONSE = "/wristpipe/remote/library/response"
private const val REMOTE_PLAY_REQUEST = "/wristpipe/remote/play/request"
private const val REMOTE_PLAY_READY = "/wristpipe/remote/play/ready"
private const val REMOTE_PLAY_FAILED = "/wristpipe/remote/play/failed"
private const val REMOTE_CHANNEL_PREFIX = "/wristpipe/remote/play/data/"
private const val PLAYLIST_SYNC_PATH = "/wristpipe/playlist/sync"
private const val PLAYLIST_PREFS = "wristpipe_playlists"
private const val PLAYLIST_KEY = "items"
private const val PLAYLIST_DELETED_KEY = "deleted_ids"
private const val BUFFER_SIZE = 512 * 1024
private const val PROGRESS_UPDATE_BYTES = 1024L * 1024L
private const val PROGRESS_UPDATE_MS = 400L
private const val TEMP_CACHE_TTL_MS = 24L * 60L * 60L * 1000L

@Composable
private fun SpeakerVolumeIcon(increase: Boolean) {
    Canvas(Modifier.size(18.dp)) {
        val color = Color(0xFF9BEAFF)
        val speaker = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.06f, size.height * 0.38f)
            lineTo(size.width * 0.27f, size.height * 0.38f)
            lineTo(size.width * 0.51f, size.height * 0.19f)
            lineTo(size.width * 0.51f, size.height * 0.81f)
            lineTo(size.width * 0.27f, size.height * 0.62f)
            lineTo(size.width * 0.06f, size.height * 0.62f)
            close()
        }
        drawPath(speaker, color)
        drawArc(color, -48f, 96f, false,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.47f, size.height * 0.27f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.31f, size.height * 0.46f),
            style = Stroke(width = size.width * 0.07f))
        if (increase) {
            drawArc(color, -48f, 96f, false,
                topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.59f, size.height * 0.16f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.30f, size.height * 0.68f),
                style = Stroke(width = size.width * 0.07f))
        }
    }
}

