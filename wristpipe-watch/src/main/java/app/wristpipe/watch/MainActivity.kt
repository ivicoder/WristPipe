package app.wristpipe.watch

import app.wristpipe.WristPipeDiagnosticLog

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaDataSource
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs
import kotlin.math.sin
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.PagerScaffoldDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Slider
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
import java.io.BufferedOutputStream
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

private data class IncomingOffer(
    val id: String,
    val name: String,
    val size: Long,
    val sha256: String,
    val sourceNodeId: String
)

private data class RemoteMusicTrack(val id: String, val name: String, val size: Long)
private data class PlaylistItem(val source: String, val id: String, val name: String, val size: Long)
private data class PlaylistSelectionEntry(
    val key: String,
    val source: String,
    val id: String,
    val name: String,
    val size: Long
)

private data class MusicTrack(val file: File) {
    val name: String get() = file.name
    val size: Long get() = file.length()
}

private enum class LibraryPlaybackMode { NORMAL, SINGLE, LOOP }


@Composable
private fun WearPageTitle(title: String, subtitle: String? = null) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val titleIcon = when {
            title.contains("PLAYLIST") -> "list-music"
            title.contains("WATCH") -> "watch"
            title.contains("TELEFONO") -> "smartphone"
            title.contains("DOWNLOAD") -> "download"
            title.contains("SPAZIO") || title == "CACHE" -> "clock"
            title.contains("SELEZIONA") -> "list"
            else -> null
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (titleIcon != null) {
                WearOutlineIcon(titleIcon, MaterialTheme.colorScheme.primary, Modifier.size(14.dp))
                Spacer(Modifier.size(4.dp))
            }
            Text(
                text = title,
                fontSize = if (title.length > 16) 12.sp else 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}


@Composable
private fun IconChoiceDialog(
    title: String,
    message: String,
    destructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // Mantiene lo stesso linguaggio visivo della conferma "ELIMINA?" di Brani Watch:
        // titolo centrato e due pulsanti circolari X / conferma, senza card o bottoni testuali.
        Box(
            modifier = Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(0.86f).padding(horizontal = 8.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    message,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        WearOutlineIcon("x", MaterialTheme.colorScheme.error, Modifier.size(21.dp))
                    }
                    Box(
                        Modifier.size(44.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable(onClick = onConfirm),
                        contentAlignment = Alignment.Center
                    ) {
                        WearOutlineIcon(
                            "check-circle",
                            MaterialTheme.colorScheme.primary,
                            Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WearOutlineIcon(name: String, tint: Color, modifier: Modifier = Modifier, animated: Boolean = false) {
    // Non creare un'animazione infinita per ogni icona statica:
    // sul Watch le decine di transizioni inutili causavano lavoro continuo
    // e ritardi percepibili quando il menu veniva ricomposto.
    val rotation = if (animated) {
        val transition = rememberInfiniteTransition(label = "wristpipe-icon")
        transition.animateFloat(
            0f, 360f,
            infiniteRepeatable(tween(1100, easing = LinearEasing)),
            label = "wristpipe-icon-rotation"
        )
    } else null
    Canvas(modifier.then(if (rotation != null) Modifier.graphicsLayer { rotationZ = rotation.value } else Modifier)) {
        val k = size.minDimension / 24f
        fun p(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x*k, y*k)
        fun l(x: Float, y: Float, xx: Float, yy: Float, w: Float = 1.8f) =
            drawLine(tint, p(x,y), p(xx,yy), w*k, StrokeCap.Round)
        fun c(x: Float, y: Float, r: Float = 1.8f) =
            drawCircle(tint, r*k, p(x,y), style = Stroke(1.8f*k))
        when(name) {
            "save" -> { drawRoundRect(tint,p(4f,3f),androidx.compose.ui.geometry.Size(16*k,18*k),androidx.compose.ui.geometry.CornerRadius(1.5f*k),style=Stroke(1.8f*k)); l(8f,3f,8f,9f); l(8f,9f,16f,9f); l(16f,9f,16f,3f); drawRoundRect(tint,p(8f,13f),androidx.compose.ui.geometry.Size(8*k,8*k),androidx.compose.ui.geometry.CornerRadius(1*k),style=Stroke(1.5f*k)) }
            "database" -> { drawOval(tint,p(4f,3f),androidx.compose.ui.geometry.Size(16*k,6*k),style=Stroke(1.8f*k)); l(4f,6f,4f,18f); l(20f,6f,20f,18f); drawArc(tint,0f,180f,false,p(4f,15f),androidx.compose.ui.geometry.Size(16*k,6*k),style=Stroke(1.8f*k)); drawArc(tint,0f,180f,false,p(4f,9f),androidx.compose.ui.geometry.Size(16*k,6*k),style=Stroke(1.4f*k)) }
            "hard-drive" -> { drawRoundRect(tint,p(2f,5f),androidx.compose.ui.geometry.Size(20*k,14*k),androidx.compose.ui.geometry.CornerRadius(2*k),style=Stroke(1.8f*k)); l(3f,14f,21f,14f); c(17f,17f,0.8f); c(20f,17f,0.8f) }
            "log-out" -> { drawRoundRect(tint,p(3f,3f),androidx.compose.ui.geometry.Size(11*k,18*k),androidx.compose.ui.geometry.CornerRadius(1.5f*k),style=Stroke(1.8f*k)); l(10f,12f,22f,12f); l(18f,8f,22f,12f); l(18f,16f,22f,12f) }
            "arrow-left" -> { l(20f,12f,4f,12f); l(4f,12f,11f,5f); l(4f,12f,11f,19f) }
            "play" -> drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(7*k,4*k); lineTo(19*k,12*k); lineTo(7*k,20*k); close() }, tint, style = Stroke(1.8f*k))
            "pause" -> {
                drawRoundRect(tint, p(7f,5f), androidx.compose.ui.geometry.Size(4.5f*k,14f*k),
                    androidx.compose.ui.geometry.CornerRadius(1.1f*k))
                drawRoundRect(tint, p(14f,5f), androidx.compose.ui.geometry.Size(4.5f*k,14f*k),
                    androidx.compose.ui.geometry.CornerRadius(1.1f*k))
            }
            "skip-back" -> { l(6f,5f,6f,19f); l(19f,6f,9f,12f); l(9f,12f,19f,18f) }
            "skip-forward" -> { l(18f,5f,18f,19f); l(5f,6f,15f,12f); l(15f,12f,5f,18f) }
            "smartphone" -> { drawRoundRect(tint,p(6f,2f),androidx.compose.ui.geometry.Size(12*k,20*k),androidx.compose.ui.geometry.CornerRadius(2*k),style=Stroke(1.8f*k)); l(10f,19f,14f,19f,1.2f) }
            "battery" -> { drawRoundRect(tint,p(2f,6f),androidx.compose.ui.geometry.Size(18*k,12*k),androidx.compose.ui.geometry.CornerRadius(2*k),style=Stroke(1.8f*k)); drawRoundRect(tint,p(20f,9f),androidx.compose.ui.geometry.Size(2*k,6*k),androidx.compose.ui.geometry.CornerRadius(0.8f*k)); drawRoundRect(tint,p(5f,9f),androidx.compose.ui.geometry.Size(5*k,6*k),androidx.compose.ui.geometry.CornerRadius(0.8f*k)) }
            "settings" -> {
                c(12f,12f,4f)
                c(12f,12f,8f)
                l(12f,1.5f,12f,4f)
                l(12f,20f,12f,22.5f)
                l(1.5f,12f,4f,12f)
                l(20f,12f,22.5f,12f)
                l(4.6f,4.6f,6.4f,6.4f)
                l(17.6f,17.6f,19.4f,19.4f)
                l(17.6f,6.4f,19.4f,4.6f)
                l(4.6f,19.4f,6.4f,17.6f)
            }
            "watch" -> { drawRoundRect(tint,p(9f,1f),androidx.compose.ui.geometry.Size(6*k,22*k),androidx.compose.ui.geometry.CornerRadius(2*k),style=Stroke(1.6f*k)); drawRoundRect(tint,p(5f,5f),androidx.compose.ui.geometry.Size(14*k,14*k),androidx.compose.ui.geometry.CornerRadius(3*k),style=Stroke(1.8f*k)) }
            "music" -> { l(9f,17f,9f,5f); l(9f,5f,19f,3f); l(19f,3f,19f,15f); c(6.5f,18f,2.5f); c(16.5f,16f,2.5f) }
            "list" -> { l(9f,6f,21f,6f); l(9f,12f,21f,12f); l(9f,18f,21f,18f); c(4f,6f,0.8f); c(4f,12f,0.8f); c(4f,18f,0.8f) }
            "list-music" -> { l(4f,6f,13f,6f); l(4f,11f,13f,11f); l(4f,16f,10f,16f); l(18f,18f,18f,5f); l(18f,5f,22f,4f); c(15.5f,19f,2f) }
            // Azione "riproduci da qui": variante specchiata, freccia rivolta verso la lista.
            "list-start" -> {
                l(3f,6f,15f,6f)
                l(3f,12f,15f,12f)
                l(3f,18f,15f,18f)
                l(21f,6f,17f,6f)
                l(19f,4f,17f,6f)
                l(19f,8f,17f,6f)
            }
            "list-play" -> {
                l(3f,6f,10f,6f); l(3f,11f,10f,11f); l(3f,16f,7f,16f)
                drawPath(androidx.compose.ui.graphics.Path().apply {
                    moveTo(13f*k,8f*k); lineTo(21f*k,12f*k); lineTo(13f*k,16f*k); close()
                }, tint, style = Stroke(1.8f*k))
            }
            "plus" -> { l(12f,4f,12f,20f); l(4f,12f,20f,12f) }
            "more-horizontal" -> { c(5f,12f,1f); c(12f,12f,1f); c(19f,12f,1f) }
            "search" -> { c(10.5f,10.5f,6f); l(15f,15f,21f,21f,2f) }
            "arrow-down-up" -> { l(7f,4f,7f,20f); l(3.5f,8f,7f,4f); l(10.5f,8f,7f,4f); l(17f,20f,17f,4f); l(13.5f,16f,17f,20f); l(20.5f,16f,17f,20f) }
            "clock" -> { c(12f,12f,9f); l(12f,6f,12f,12f); l(12f,12f,16f,14f) }
            "trash-2" -> { l(4f,7f,20f,7f); l(9f,4f,15f,4f); l(6f,7f,7f,20f); l(18f,7f,17f,20f); l(7f,20f,17f,20f); l(10f,10f,10f,17f); l(14f,10f,14f,17f) }
            "shuffle" -> { l(4f,7f,7f,7f); l(7f,7f,17f,17f); l(4f,17f,7f,17f); l(7f,17f,17f,7f); l(15f,5f,20f,5f); l(20f,5f,20f,10f); l(15f,19f,20f,19f); l(20f,14f,20f,19f) }
            "rotate-ccw" -> {
                // Freccia singola antioraria: punta costruita sull'estremità dell'arco.
                // I due lati hanno la stessa lunghezza e sono ortogonali, così restano
                // entrambi leggibili anche alla dimensione ridotta usata nel player.
                drawArc(
                    tint, 135f, -285f, false,
                    p(4f, 4f), androidx.compose.ui.geometry.Size(16f*k, 16f*k),
                    style = Stroke(width = 1.8f*k, cap = StrokeCap.Round)
                )
                val tip = p(5.07f, 8f)
                val upperRight = p(9.9f, 6.7f)
                val upperLeft = p(3.8f, 3.2f)
                drawLine(tint, tip, upperRight, 1.8f*k, StrokeCap.Round)
                drawLine(tint, tip, upperLeft, 1.8f*k, StrokeCap.Round)
            }
            "audio-lines" -> { l(4f,10f,4f,14f,2.2f); l(8f,6f,8f,18f,2.2f); l(12f,3f,12f,21f,2.2f); l(16f,7f,16f,17f,2.2f); l(20f,10f,20f,14f,2.2f) }
            "download" -> { l(12f,3f,12f,15f); l(7f,10f,12f,15f); l(17f,10f,12f,15f); l(4f,19f,20f,19f); l(4f,19f,4f,16f); l(20f,19f,20f,16f) }
            "wifi-off" -> { l(3f,3f,21f,21f); l(6f,8f,18f,8f); l(9f,12f,15f,18f); c(12f,20f,0.8f) }
            "refresh-cw" -> { l(5f,7f,5f,3f); l(5f,3f,9f,3f); l(5f,3f,9f,7f); l(19f,17f,19f,21f); l(19f,21f,15f,21f); l(19f,21f,15f,17f); l(6f,8f,9f,5f); l(18f,16f,15f,19f); }
            "link" -> { l(8f,16f,16f,8f); l(5f,9f,8f,6f); l(8f,6f,11f,6f); l(13f,18f,16f,18f); l(16f,18f,19f,15f) }
            "circle" -> c(12f,12f,9f)
            "check-circle" -> { c(12f,12f,9f); l(7f,12f,10f,15f); l(10f,15f,17f,8f) }
            "chevron-right" -> { l(9f,5f,16f,12f); l(16f,12f,9f,19f) }
            "edit-3" -> { l(5f,19f,7f,14f); l(7f,14f,16f,5f); l(16f,5f,19f,8f); l(19f,8f,10f,17f) }
            "x" -> { l(6f,6f,18f,18f); l(18f,6f,6f,18f) }
            "chevron-down" -> { l(5f,9f,12f,16f); l(12f,16f,19f,9f) }
            "chevron-up" -> { l(5f,15f,12f,8f); l(12f,8f,19f,15f) }
            else -> { c(12f,12f,8f); l(8f,12f,16f,12f) }
        }
    }
}

@Composable
private fun WearIconBadge(
    glyph: String,
    tint: Color,
    container: Color,
    size: androidx.compose.ui.unit.Dp = 34.dp
) {
    Box(Modifier.size(size).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
        WearOutlineIcon(glyph, tint, Modifier.size(size * 0.56f))
    }
}

@Composable
private fun WearPhoneConnectionIcon(connected: Boolean) {
    Box(
        modifier = Modifier.fillMaxWidth().height(22.dp),
        contentAlignment = Alignment.Center
    ) {
        WearOutlineIcon(
            if (connected) "smartphone" else "watch",
            if (connected) Color(0xFF79DFFF) else Color(0xFF9AA8BE),
            Modifier.size(18.dp)
        )
    }
}


@Composable
private fun WearBufferingWave(tint: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "wristpipe-buffering-wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(1050, easing = LinearEasing)),
        label = "wristpipe-buffering-phase"
    )
    Canvas(modifier) {
        val bars = 5
        val step = size.width / (bars + 1f)
        val strokeWidth = (size.width / 8f).coerceAtLeast(1.2.dp.toPx())
        for (index in 0 until bars) {
            val wave = 0.18f + 0.82f * ((sin(phase - index * 0.86f) + 1f) / 2f)
            val barHeight = (size.height * wave).coerceAtLeast(strokeWidth)
            val x = step * (index + 1)
            drawLine(
                color = tint,
                start = androidx.compose.ui.geometry.Offset(x, (size.height - barHeight) / 2f),
                end = androidx.compose.ui.geometry.Offset(x, (size.height + barHeight) / 2f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun WatchMenuLibraryCard(
    title: String,
    subtitle: String,
    icon: String,
    iconTint: Color,
    iconBackground: Color,
    onOpen: () -> Unit
) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WearIconBadge(icon, iconTint, iconBackground, 27.dp)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WatchMenuPlaylistCard(
    playlistCount: Int,
    onOpenPlaylists: () -> Unit
) {
    Card(onClick = onOpenPlaylists, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WearIconBadge("list-music", Color(0xFF77E2D2), Color(0x33317E79), 27.dp)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("PLAYLIST", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    "$playlistCount playlist",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            WearOutlineIcon("chevron-right", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun WatchMenuCacheCard(onOpenCache: () -> Unit) {
    Card(onClick = onOpenCache, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WearIconBadge("clock", Color(0xFFFFCF78), Color(0x335E4B26), 27.dp)
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text("CACHE", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            WearOutlineIcon("chevron-right", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun WatchBatteryStatusHeader(watchPercent: Int, phonePercent: Int) {
    val watchTint = when {
        watchPercent < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        watchPercent <= 20 -> Color(0xFFFF7185)
        watchPercent <= 50 -> Color(0xFFFFCF78)
        else -> Color(0xFF77E2D2)
    }
    val phoneTint = when {
        phonePercent < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        phonePercent <= 20 -> Color(0xFFFF7185)
        phonePercent <= 50 -> Color(0xFFFFCF78)
        else -> Color(0xFF77E2D2)
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            WearOutlineIcon("watch", watchTint, Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
            Text(if (watchPercent >= 0) "$watchPercent%" else "--%",
                fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                color = watchTint, maxLines = 1)
        }
        Box(modifier = Modifier.size(27.dp), contentAlignment = Alignment.Center) {
            WearOutlineIcon("battery", MaterialTheme.colorScheme.primary, Modifier.fillMaxSize())
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Text(if (phonePercent >= 0) "$phonePercent%" else "--%",
                fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                color = phoneTint, maxLines = 1)
            Spacer(Modifier.width(3.dp))
            WearOutlineIcon("smartphone", phoneTint, Modifier.size(15.dp))
        }
    }
}

@Composable
private fun WatchHomeMenu(
    scaffoldPadding: PaddingValues,
    listState: LazyListState,
    watchTrackCount: Int,
    phoneTrackCount: Int,
    playlistCount: Int,
    phoneConnected: Boolean,
    watchBatteryPercent: Int,
    phoneBatteryPercent: Int,
    onOpenWatchLibrary: () -> Unit,
    onOpenPhoneLibrary: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenCache: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            contentPadding = PaddingValues(
                top = scaffoldPadding.calculateTopPadding() + 8.dp,
                bottom = scaffoldPadding.calculateBottomPadding()
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item(key = "menu-header", contentType = "menu-header") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "MENU",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    WatchBatteryStatusHeader(watchBatteryPercent, phoneBatteryPercent)
                }
            }

            item(key = "menu-watch-library", contentType = "menu-card") {
                WatchMenuLibraryCard(
                    title = "MUSICA WATCH",
                    subtitle = "$watchTrackCount brani",
                    icon = "music",
                    iconTint = Color(0xFF77E2D2),
                    iconBackground = Color(0x33317E79),
                    onOpen = onOpenWatchLibrary
                )
            }

            item(key = "menu-phone-library", contentType = "menu-card") {
                WatchMenuLibraryCard(
                    title = "MUSICA PHONE",
                    subtitle = "$phoneTrackCount brani",
                    icon = "smartphone",
                    iconTint = Color(0xFFC5B4FF),
                    iconBackground = Color(0x334E3E91),
                    onOpen = onOpenPhoneLibrary
                )
            }

            item(key = "menu-playlists", contentType = "menu-card") {
                WatchMenuPlaylistCard(
                    playlistCount = playlistCount,
                    onOpenPlaylists = onOpenPlaylists
                )
            }

            item(key = "menu-cache", contentType = "menu-card") {
                WatchMenuCacheCard(onOpenCache = onOpenCache)
            }

            item(key = "menu-phone-status", contentType = "menu-status") {
                WearPhoneConnectionIcon(phoneConnected)
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            WristPipeDiagnosticLog.append(
                this,
                "NOTIFICATION_PERMISSION_RESULT",
                "granted=$granted notificationsEnabled=${NotificationManagerCompat.from(this).areNotificationsEnabled()}"
            )
        }
    private var status by mutableStateOf("Pronta: invia un MP3 dal telefono.")
    private val touchDiagnosticAttachListeners = mutableListOf<Pair<android.view.View, android.view.View.OnAttachStateChangeListener>>()
    private val touchDiagnosticLayoutListeners = mutableListOf<Pair<android.view.View, android.view.View.OnLayoutChangeListener>>()
    private var touchDiagnosticViewsInstalled = false
    // currentPage è solo uno snapshot per UI/diagnostica; il back stack Navigation 3
    // è la fonte di verità e viene aggiornato esclusivamente dai dispatcher qui sotto.
    private var currentPage by mutableStateOf(1)
    private var navigationDispatcher: ((Int) -> Unit)? = null
    private var backNavigationDispatcher: (() -> Unit)? = null
    private var menuVisible by mutableStateOf(false)
    private var offer by mutableStateOf<IncomingOffer?>(null)
    private var tracks by mutableStateOf<List<MusicTrack>>(emptyList())
    private var remoteTracks by mutableStateOf<List<RemoteMusicTrack>>(emptyList())
    // Single source of truth for playlist selection. The selected keys are derived from
    // the canonical entries, so the two representations cannot become inconsistent.
    private var playlistSelectionEntries by mutableStateOf<Map<String, PlaylistSelectionEntry>>(emptyMap())
    private val playlistSelection: Set<String>
        get() = playlistSelectionEntries.keys
    private var playlistNameInput by mutableStateOf("")
    private var editingPlaylistId by mutableStateOf<String?>(null)
    private var playlistParentPage by mutableStateOf(11)
    private var cacheParentPage by mutableStateOf(0)
    private var mainTabsParentPage by mutableStateOf(1)
    private var savedPlaylistsParentPage by mutableStateOf(1)
    private var pendingPlaylistDeleteId by mutableStateOf<String?>(null)
    private var expandedPlaylistId by mutableStateOf<String?>(null)
    private var draggingPlaylistTrackIndex by mutableStateOf<Int?>(null)
    private var returnToPlaylistAfterLibrary by mutableStateOf(false)
    private var playAllPhoneAfterLibrary by mutableStateOf(false)
    private var playlistStatus by mutableStateOf("Seleziona brani dalle due librerie.")
    private var playlistShuffle by mutableStateOf(false)
    private var shuffleEnabled by mutableStateOf(false)
    private var savedPlaylists by mutableStateOf<List<JSONObject>>(emptyList())
    private var activePlaylistQueue by mutableStateOf<List<PlaylistItem>>(emptyList())
    private var activePlaylistIndex by mutableStateOf(-1)
    // Il prossimo MediaPlayer preparato deve restare in pausa (reset playlist).
    private var pauseOnNextPreparedPlayback = false
    private var remotePlayingName by mutableStateOf<String?>(null)
    private var remotePlayingId by mutableStateOf<String?>(null)
    private var remoteExpectedSize by mutableStateOf(0L)
    @Volatile private var remoteReceivedBytes = 0L
    private var remoteProgressBytes by mutableLongStateOf(0L)
    private var remoteTrackDurationMs by mutableStateOf(0)
    private var remoteRetryCount = 0
    private var remoteRetryRunnable: Runnable? = null
    private var activeRemoteChannel: ChannelClient.Channel? = null
    private var remoteChannelWatchdog: Runnable? = null
    private var pendingRemoteRequestId by mutableStateOf<String?>(null)
    private var remoteTransferFinalized by mutableStateOf(false)
    private var remoteReconnectInProgress by mutableStateOf(false)
    private val remoteRequestHandler = Handler(Looper.getMainLooper())
    private var remoteRequestTimeout: Runnable? = null
    private var remoteTempFile: File? = null
    private var temporaryCacheSize by mutableStateOf(0L)
    private var temporaryCacheFilesState by mutableStateOf<List<File>>(emptyList())
    private var temporaryCacheCompletionTimes by mutableStateOf<Map<String, Long>>(emptyMap())
    private var temporaryCacheDisplayNames by mutableStateOf<Map<String, String>>(emptyMap())
    private var cacheInfoRequestId = 0L
    private var showClearCacheConfirmation by mutableStateOf(false)
    private var pendingCacheActionFile by mutableStateOf<File?>(null)
    private var selectedCacheFile by mutableStateOf<File?>(null)
    private var pendingCacheAction by mutableStateOf("")
    private var cacheCountdownTick by mutableStateOf(System.currentTimeMillis())
    private var progressiveAudioSource: ProgressiveAudioDataSource? = null
    private var selectedTrack by mutableStateOf<MusicTrack?>(null)
    // Keeps the library origin independent from the physical file used for playback.
    private var activePlaybackSource by mutableStateOf("watch")
    private var libraryPlaybackMode by mutableStateOf(LibraryPlaybackMode.NORMAL)
    private var activePhoneTrackId by mutableStateOf<String?>(null)
    private var pendingDelete by mutableStateOf<MusicTrack?>(null)
    private var playingName by mutableStateOf<String?>(null)
    private var playerPrepared by mutableStateOf(false)
    private var isPlaying by mutableStateOf(false)
    private var isBuffering by mutableStateOf(false)
    private var playerInfoBuffering = false
    private var sourceWaitingForData = false
    private var phoneConnected by mutableStateOf(false)
    private var watchBatteryPercent by mutableStateOf(-1)
    private var phoneBatteryPercent by mutableStateOf(-1)
    private var batteryRequestInFlight = false
    private var batteryRequestAttempts = 0
    private var batteryRequestGeneration = 0L
    private var batteryRequestTimeout: Runnable? = null
    private var lastBatteryRefreshAtMs = 0L
    private var activityResumed by mutableStateOf(false)
    private var lastRemoteLibraryRequestAt = 0L
    private val connectionHandler = Handler(Looper.getMainLooper())
    private val connectionMonitor = object : Runnable {
        override fun run() {
            if (!activityResumed) return
            refreshPhoneConnection()
            connectionHandler.postDelayed(this, 3000L)
        }
    }
    private var volumePercent by mutableStateOf(0)
    private var playbackPositionMs = 0
    private var playbackDurationMs by mutableIntStateOf(0)
    // Un'unica frazione campionata alimenta sia la percentuale sia l'anello del lettore.
    private var playbackProgressFraction by mutableFloatStateOf(0f)
    private var artistName by mutableStateOf<String?>(null)
    private var albumName by mutableStateOf<String?>(null)
    private var listenerRegistered = false
    private var channelCallbackRegistered = false
    private val screenStateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            val action = intent?.action ?: return
            WristPipeDiagnosticLog.append(this@MainActivity, "DISPLAY_STATE",
                "action=$action page=$currentPage playing=$isPlaying pos=$playbackPositionMs")
        }
    }
    private var screenStateReceiverRegistered = false
    private var focusHeld = false
    private var audioFocusRequested = false
    private var resumeAfterFocusGain = false
    private var ducked = false
    private val executor = Executors.newSingleThreadExecutor()
    // I/O leggero e metadati hanno un thread dedicato: non contendono il thread UI
    // né la coda usata per i trasferimenti audio Wearable.
    private val backgroundExecutor = Executors.newSingleThreadExecutor()
    private var metadataLoadSequence = 0L
    private var mediaPlayer: MediaPlayer? = null
    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private val listRotaryFocusRequester = FocusRequester()


    private fun loadInitialLocalData() {
        val protectedCachePath = remoteTempFile?.absolutePath
        val protectActivePlayback = isPlaying
        backgroundExecutor.execute {
            val library = File(filesDir, "music")
            if (!library.exists()) library.mkdirs()
            val loadedTracks = library.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in setOf("mp3", "m4a") }
                ?.map { MusicTrack(it) }
                ?.sortedBy { it.name.lowercase() }
                ?: emptyList()

            val now = System.currentTimeMillis()
            val cacheEntries = temporaryCacheEntries()
            cacheEntries.forEach { (file, completedAt) ->
                val isProtected = file.absolutePath == protectedCachePath && protectActivePlayback
                if (!isProtected && now - completedAt > TEMP_CACHE_TTL_MS) {
                    try { file.delete() } catch (_: Exception) { }
                    try { cacheMetadataFile(file).delete() } catch (_: Exception) { }
                    try { cacheCompletionTimestampFile(file).delete() } catch (_: Exception) { }
                }
            }
            val remainingCacheEntries = cacheEntries.filter { it.first.exists() }
            val remainingCacheFiles = remainingCacheEntries.map { it.first }
            val loadedCacheSize = remainingCacheFiles.sumOf { it.length() }
            val loadedCacheCompletionTimes = remainingCacheEntries.associate { it.first.absolutePath to it.second }
            val loadedCacheDisplayNames = remainingCacheFiles.associate {
                it.absolutePath to readTemporaryCacheDisplayName(it)
            }

            val loadedPlaylists = try {
                val raw = getSharedPreferences(PLAYLIST_PREFS, MODE_PRIVATE)
                    .getString(PLAYLIST_KEY, "[]") ?: "[]"
                val array = JSONArray(raw)
                (0 until array.length()).mapNotNull { array.optJSONObject(it) }
            } catch (_: Exception) {
                emptyList()
            }

            // La snapshot Phone viene letta in background. Una risposta live già
            // arrivata dal telefono ha sempre la precedenza sulla cache locale.
            val loadedRemoteTracks = try {
                val raw = getSharedPreferences("wristpipe_remote_library", MODE_PRIVATE)
                    .getString("tracks", null)
                if (raw.isNullOrBlank()) {
                    emptyList()
                } else {
                    val array = JSONObject(raw).optJSONArray("tracks") ?: JSONArray()
                    val found = LinkedHashMap<String, RemoteMusicTrack>()
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val id = item.optString("id").trim()
                        val name = item.optString("name").trim()
                        if (id.isNotBlank() && name.isNotBlank() && !found.containsKey(id)) {
                            found[id] = RemoteMusicTrack(id, name, item.optLong("size"))
                        }
                    }
                    found.values.toList()
                }
            } catch (_: Exception) {
                emptyList()
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                tracks = loadedTracks
                savedPlaylists = loadedPlaylists
                if (remoteTracks.isEmpty() && loadedRemoteTracks.isNotEmpty()) {
                    remoteTracks = loadedRemoteTracks
                }
                temporaryCacheFilesState = remainingCacheFiles
                temporaryCacheCompletionTimes = loadedCacheCompletionTimes
                temporaryCacheDisplayNames = loadedCacheDisplayNames
                temporaryCacheSize = loadedCacheSize
                selectedTrack?.let { selected ->
                    selectedTrack = tracks.firstOrNull { it.name == selected.name }
                    if (selectedTrack == null) pendingDelete = null
                }
            }
        }
    }

    private fun readCurrentBatteryPercent(): Int {
        val battery = registerReceiver(
            null,
            android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
        ) ?: return -1
        val level = battery.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
        return if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else -1
    }

    private fun clearBatteryRequestTimeout() {
        batteryRequestTimeout?.let { Handler(Looper.getMainLooper()).removeCallbacks(it) }
        batteryRequestTimeout = null
    }

    private fun requestPhoneBatteryStatus() {
        if (!listenerRegistered || batteryRequestInFlight || batteryRequestAttempts >= 2) {
            WristPipeDiagnosticLog.append(this, "BATTERY_REQUEST_SKIPPED",
                "listener=$listenerRegistered inFlight=$batteryRequestInFlight attempts=$batteryRequestAttempts")
            return
        }
        clearBatteryRequestTimeout()
        batteryRequestInFlight = true
        batteryRequestAttempts++
        val requestGeneration = ++batteryRequestGeneration
        WristPipeDiagnosticLog.append(this, "BATTERY_REQUEST_BEGIN",
            "attempt=$batteryRequestAttempts generation=$requestGeneration")

        // Arm the timeout before any asynchronous node lookup/send operation.
        // This prevents a fast response from arriving before the timeout exists.
        val timeout = Runnable {
            if (batteryRequestGeneration != requestGeneration || !batteryRequestInFlight) {
                WristPipeDiagnosticLog.append(this, "BATTERY_TIMEOUT_IGNORED",
                    "generation=$requestGeneration current=$batteryRequestGeneration inFlight=$batteryRequestInFlight")
                return@Runnable
            }
            batteryRequestTimeout = null
            batteryRequestInFlight = false
            batteryRequestGeneration++
            WristPipeDiagnosticLog.append(this, "BATTERY_RESPONSE_TIMEOUT",
                "attempts=$batteryRequestAttempts generation=$requestGeneration page=$currentPage resumed=$activityResumed")
            if (currentPage == 1 && menuVisible && activityResumed && batteryRequestAttempts < 2) {
                requestPhoneBatteryStatus()
            }
        }
        batteryRequestTimeout = timeout
        Handler(Looper.getMainLooper()).postDelayed(timeout, PHONE_BATTERY_RESPONSE_TIMEOUT_MS)

        Wearable.getNodeClient(this).connectedNodes
            .addOnSuccessListener { nodes ->
                if (batteryRequestGeneration != requestGeneration || !batteryRequestInFlight) {
                    WristPipeDiagnosticLog.append(this, "BATTERY_NODE_RESULT_IGNORED",
                        "generation=$requestGeneration current=$batteryRequestGeneration")
                    return@addOnSuccessListener
                }
                WristPipeDiagnosticLog.append(this, "BATTERY_NODES_RESULT", "count=${nodes.size}")
                if (nodes.isEmpty()) {
                    clearBatteryRequestTimeout()
                    batteryRequestInFlight = false
                    batteryRequestGeneration++
                    WristPipeDiagnosticLog.append(this, "BATTERY_NO_NODES")
                    return@addOnSuccessListener
                }
                nodes.forEach { node ->
                    Wearable.getMessageClient(this).sendMessage(
                        node.id, BATTERY_REQUEST_PATH, byteArrayOf(1)
                    ).addOnSuccessListener {
                        WristPipeDiagnosticLog.append(this, "BATTERY_REQUEST_SENT", "node=${node.id}")
                    }.addOnFailureListener { error ->
                        WristPipeDiagnosticLog.append(this, "BATTERY_REQUEST_SEND_FAILED",
                            "node=${node.id} error=${error.javaClass.simpleName}")
                        if (batteryRequestGeneration == requestGeneration && batteryRequestInFlight) {
                            clearBatteryRequestTimeout()
                            batteryRequestInFlight = false
                            batteryRequestGeneration++
                            if (batteryRequestAttempts < 2 && currentPage == 1 && menuVisible) {
                                requestPhoneBatteryStatus()
                            }
                        }
                    }
                }
            }
            .addOnFailureListener { error ->
                if (batteryRequestGeneration == requestGeneration && batteryRequestInFlight) {
                    clearBatteryRequestTimeout()
                    batteryRequestInFlight = false
                    batteryRequestGeneration++
                    WristPipeDiagnosticLog.append(this, "BATTERY_NODES_FAILED", error.javaClass.simpleName)
                } else {
                    WristPipeDiagnosticLog.append(this, "BATTERY_NODES_FAILURE_IGNORED",
                        "generation=$requestGeneration current=$batteryRequestGeneration")
                }
            }
    }

    private fun refreshMenuBatteryStatus() {
        val now = SystemClock.elapsedRealtime()
        if (batteryRequestInFlight) {
            WristPipeDiagnosticLog.append(this, "BATTERY_REFRESH_SKIPPED", "reason=in_flight")
            watchBatteryPercent = readCurrentBatteryPercent()
            return
        }
        if (lastBatteryRefreshAtMs != 0L &&
            now - lastBatteryRefreshAtMs < PHONE_BATTERY_REFRESH_MIN_INTERVAL_MS) {
            WristPipeDiagnosticLog.append(this, "BATTERY_REFRESH_SKIPPED",
                "reason=throttled elapsedMs=${now - lastBatteryRefreshAtMs}")
            watchBatteryPercent = readCurrentBatteryPercent()
            return
        }
        lastBatteryRefreshAtMs = now
        watchBatteryPercent = readCurrentBatteryPercent()
        batteryRequestAttempts = 0
        requestPhoneBatteryStatus()
    }

    private fun refreshPhoneConnection() {
        Wearable.getNodeClient(this).connectedNodes
            .addOnSuccessListener { nodes ->
                val connected = nodes.isNotEmpty()
                val justConnected = connected && !phoneConnected
                phoneConnected = connected
                if (justConnected && activityResumed && listenerRegistered) {
                    requestRemoteLibrary(showStatus = false, force = false)
                }
            }
            .addOnFailureListener { phoneConnected = false }
    }

    private fun refreshBufferingState() {
        isBuffering = playerInfoBuffering || sourceWaitingForData
    }

    private fun resetBufferingState() {
        playerInfoBuffering = false
        sourceWaitingForData = false
        isBuffering = false
    }

    private fun installBufferingListener(player: MediaPlayer) {
        player.setOnInfoListener { source, what, extra ->
            val buffering = when (what) {
                MediaPlayer.MEDIA_INFO_BUFFERING_START -> true
                MediaPlayer.MEDIA_INFO_BUFFERING_END -> false
                else -> null
            }
            if (buffering == null) {
                false
            } else {
                WristPipeDiagnosticLog.append(this, "MEDIAPLAYER_INFO",
                    "what=$what extra=$extra buffering=$buffering")
                runOnUiThread {
                    if (mediaPlayer === source) {
                        playerInfoBuffering = buffering
                        refreshBufferingState()
                    }
                }
                true
            }
        }
    }

    // Le schede principali ricordano se sono state aperte dal lettore o dal menu.
    private fun parentPage(page: Int): Int = when (page) {
        2, 3, 8 -> mainTabsParentPage
        6, 7 -> 9
        9 -> 12
        10 -> cacheParentPage
        11 -> savedPlaylistsParentPage
        12 -> playlistParentPage
        13 -> 2
        else -> 0
    }

    private fun traceComposePointer(layer: String, change: androidx.compose.ui.input.pointer.PointerInputChange) {
        val action = when {
            !change.previousPressed && change.pressed -> "DOWN"
            change.previousPressed && !change.pressed -> "UP"
            else -> null
        } ?: return
        val eventAgeMs = (SystemClock.uptimeMillis() - change.uptimeMillis).coerceAtLeast(0L)
        WristPipeDiagnosticLog.append(
            this, "COMPOSE_POINTER_$layer",
            "action=$action pointerId=${change.id.value} page=$currentPage eventAgeMs=$eventAgeMs x=${change.position.x.toInt()} y=${change.position.y.toInt()}"
        )
    }

    private fun traceFocusChange(layer: String, isFocused: Boolean, hasFocus: Boolean, isCaptured: Boolean) {
        WristPipeDiagnosticLog.append(
            this, "COMPOSE_FOCUS_$layer",
            "page=$currentPage isFocused=$isFocused hasFocus=$hasFocus isCaptured=$isCaptured"
        )
    }

    private fun tracePlayerControlClick(control: String, action: () -> Unit) {
        val startedAt = SystemClock.elapsedRealtime()
        WristPipeDiagnosticLog.append(this, "PLAYER_CONTROL_CALLBACK_BEGIN", "control=$control page=$currentPage")
        try {
            action()
        } finally {
            WristPipeDiagnosticLog.append(
                this, "PLAYER_CONTROL_CALLBACK_END",
                "control=$control page=$currentPage elapsedMs=${SystemClock.elapsedRealtime() - startedAt}"
            )
        }
    }

    private fun navigateTo(page: Int) {
        if (page == 0) refreshMenuBatteryStatus()
        val dispatch = navigationDispatcher
        if (dispatch != null) {
            dispatch(page)
        } else {
            WristPipeDiagnosticLog.append(
                this, "NAVIGATION_DISPATCH_UNAVAILABLE",
                "requestedPage=$page currentPage=$currentPage"
            )
        }
    }

    private fun openMainTab(page: Int) {
        mainTabsParentPage = currentPage
        navigateTo(page)
    }

    private fun openSavedPlaylists() {
        savedPlaylistsParentPage = currentPage
        navigateTo(11)
    }

    private fun openCache() {
        cacheParentPage = currentPage
        refreshTemporaryCacheInfo()
        navigateTo(10)
    }

    private fun goBack() {
        when (currentPage) {
            0 -> navigateTo(1) // Dal menu, Indietro torna al lettore.
            1 -> finish()      // Dal lettore, Indietro esce dall'app.
            else -> {
                val dispatch = backNavigationDispatcher
                if (dispatch != null) dispatch() else navigateTo(parentPage(currentPage))
            }
        }
    }

    private val mediaAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val audioFocusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(mediaAudioAttributes)
            .setOnAudioFocusChangeListener(::handleAudioFocusChange)
            .build()
    }

    private val messageListener = MessageClient.OnMessageReceivedListener { event ->
        when (event.path) {
            PING_PATH -> {
                status = "Ping ricevuto dal telefono. Invio risposta…"
                Wearable.getMessageClient(this).sendMessage(event.sourceNodeId, PONG_PATH, byteArrayOf(1))
                    .addOnSuccessListener { status = "Telefono raggiungibile: risposta inviata." }
                    .addOnFailureListener { error -> status = "Errore ping: ${error.localizedMessage}" }
            }
            PONG_PATH -> status = "Connessione bidirezionale verificata con il telefono."
            BATTERY_RESPONSE_PATH -> {
                try {
                    val response = JSONObject(String(event.data, Charsets.UTF_8))
                    phoneBatteryPercent = response.optInt("level", -1).takeIf { it in 0..100 } ?: -1
                    WristPipeDiagnosticLog.append(this, "BATTERY_RESPONSE_RECEIVED", "level=$phoneBatteryPercent bytes=${event.data.size}")
                    batteryRequestInFlight = false
                    batteryRequestAttempts = 0
                    batteryRequestGeneration++
                    clearBatteryRequestTimeout()
                } catch (error: Exception) {
                    WristPipeDiagnosticLog.append(this, "BATTERY_RESPONSE_PARSE_FAILED", error.javaClass.simpleName)
                    phoneBatteryPercent = -1
                    batteryRequestInFlight = false
                    batteryRequestGeneration++
                    clearBatteryRequestTimeout()
                }
            }
            PLAYLIST_SYNC_PATH -> Handler(Looper.getMainLooper()).postDelayed({ refreshSavedPlaylists() }, 250L)
            REMOTE_LIBRARY_RESPONSE -> receiveRemoteLibrary(event.data)
            REMOTE_PLAY_READY -> receiveRemotePlayReady(event.data)
            REMOTE_PLAY_FAILED -> receiveRemotePlayFailure(event.data)
            OFFER_PATH -> receiveOffer(event)
        }
    }

    private val channelCallback = object : ChannelClient.ChannelCallback() {
        override fun onChannelOpened(channel: ChannelClient.Channel) {
            WristPipeDiagnosticLog.append(this@MainActivity, "CHANNEL_OPENED",
                "path=${channel.path} page=$currentPage playing=$isPlaying")
            if (channel.path.startsWith(REMOTE_CHANNEL_PREFIX)) {
                val requestId = channel.path.removePrefix(REMOTE_CHANNEL_PREFIX)
                if (requestId != pendingRemoteRequestId) { Wearable.getChannelClient(this@MainActivity).close(channel); return }
                clearRemoteRequestTimeout()
                cancelRemoteRetry()
                remoteReconnectInProgress = false
                activeRemoteChannel = channel
                scheduleRemoteChannelWatchdog(requestId, remoteReceivedBytes)
                executor.execute { receiveRemoteAudioChannel(channel, requestId) }
                return
            }
            if (!channel.path.startsWith(CHANNEL_PREFIX)) return
            val transferId = channel.path.removePrefix(CHANNEL_PREFIX)
            val incoming = offer
            if (incoming == null || incoming.id != transferId) {
                Wearable.getChannelClient(this@MainActivity).close(channel)
                return
            }
            status = "Ricezione di ${incoming.name}…"
            executor.execute { receiveChannel(channel, incoming) }
        }
    }

    private fun logTouchViewSnapshot(stage: String) {
        val decor = window.decorView
        val content = decor.findViewById<android.view.View>(android.R.id.content)
        fun describe(view: android.view.View?): String {
            if (view == null) return "missing"
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            return "class=${view.javaClass.simpleName} attached=${view.isAttachedToWindow} shown=${view.isShown} visibility=${view.visibility} enabled=${view.isEnabled} focused=${view.isFocused} hasFocus=${view.hasFocus()} windowFocus=${view.hasWindowFocus()} size=${view.width}x${view.height} bounds=${view.left},${view.top},${view.right},${view.bottom} screen=${location[0]},${location[1]}"
        }
        val firstChild = (content as? android.view.ViewGroup)?.let { if (it.childCount > 0) it.getChildAt(0) else null }
        WristPipeDiagnosticLog.append(
            this, "TOUCH_WINDOW_SNAPSHOT",
            "stage=$stage page=$currentPage activityWindowFocus=${decor.hasWindowFocus()} decor[${describe(decor)}] content[${describe(content)}] child[${describe(firstChild)}]"
        )
    }

    private fun installTouchViewDiagnostics() {
        if (touchDiagnosticViewsInstalled) return
        touchDiagnosticViewsInstalled = true
        val decor = window.decorView
        val content = decor.findViewById<android.view.View>(android.R.id.content)
        val views = linkedSetOf<android.view.View>()
        views.add(decor)
        if (content != null) {
            views.add(content)
            (content as? android.view.ViewGroup)?.let { group ->
                for (index in 0 until group.childCount) views.add(group.getChildAt(index))
            }
        }
        views.forEach { view ->
            val attachListener = object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) {
                    logTouchViewSnapshot("VIEW_ATTACHED:${v.javaClass.simpleName}")
                }
                override fun onViewDetachedFromWindow(v: android.view.View) {
                    WristPipeDiagnosticLog.append(this@MainActivity, "TOUCH_VIEW_DETACHED", "class=${v.javaClass.simpleName} page=$currentPage")
                }
            }
            view.addOnAttachStateChangeListener(attachListener)
            touchDiagnosticAttachListeners.add(view to attachListener)
            val layoutListener = android.view.View.OnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) {
                    val location = IntArray(2)
                    v.getLocationOnScreen(location)
                    WristPipeDiagnosticLog.append(
                        this@MainActivity, "TOUCH_VIEW_LAYOUT",
                        "class=${v.javaClass.simpleName} page=$currentPage size=${right-left}x${bottom-top} bounds=$left,$top,$right,$bottom screen=${location[0]},${location[1]}"
                    )
                }
            }
            view.addOnLayoutChangeListener(layoutListener)
            touchDiagnosticLayoutListeners.add(view to layoutListener)
        }
        WristPipeDiagnosticLog.append(this, "TOUCH_VIEW_DIAGNOSTICS_INSTALLED", "views=${views.size}")
        logTouchViewSnapshot("INSTALLED")
    }

    private fun scheduleTouchViewDiagnostics() {
        window.decorView.post { installTouchViewDiagnostics() }
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        val actionMasked = event.actionMasked
        val action = when (actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> "DOWN"
            android.view.MotionEvent.ACTION_UP -> "UP"
            android.view.MotionEvent.ACTION_CANCEL -> "CANCEL"
            else -> null
        }
        val eventTime = event.eventTime
        val x = event.x.toInt()
        val y = event.y.toInt()
        val pageAtDispatch = currentPage
        val ageAtDispatch = (SystemClock.uptimeMillis() - eventTime).coerceAtLeast(0L)
        val decor = window.decorView
        val content = decor.findViewById<android.view.View>(android.R.id.content)
        val handled = super.dispatchTouchEvent(event)
        if (action != null) {
            WristPipeDiagnosticLog.append(
                this, "TOUCH_DISPATCH",
                "action=$action handled=$handled page=$pageAtDispatch eventAgeMs=$ageAtDispatch x=$x y=$y windowFocus=${decor.hasWindowFocus()} decorAttached=${decor.isAttachedToWindow} decorShown=${decor.isShown} decorSize=${decor.width}x${decor.height} contentAttached=${content?.isAttachedToWindow} contentShown=${content?.isShown} contentSize=${content?.width}x${content?.height}"
            )
            logTouchViewSnapshot("TOUCH_$action")
        }
        return handled
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        WristPipeDiagnosticLog.append(this, "ACTIVITY_WINDOW_FOCUS", "hasFocus=$hasFocus page=$currentPage")
        logTouchViewSnapshot("WINDOW_FOCUS:$hasFocus")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logAndRequestNotificationPermission()
        WristPipeDiagnosticLog.append(this, "ACTIVITY_CREATE", "savedState=${savedInstanceState != null}")
        try {
            val screenFilter = android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_SCREEN_OFF)
                addAction(android.content.Intent.ACTION_SCREEN_ON)
            }
            @Suppress("DEPRECATION")
            registerReceiver(screenStateReceiver, screenFilter)
            screenStateReceiverRegistered = true
        } catch (error: Exception) {
            WristPipeDiagnosticLog.append(this, "DISPLAY_RECEIVER_REGISTER_FAILED", error.javaClass.simpleName)
        }
        // La schermata viene composta subito; scansione libreria/cache e lettura playlist
        // partono in background per evitare blocchi all'apertura dell'app.
        updateVolumeLabel()
        setContent {
            MaterialTheme(
                colorScheme = ColorScheme(
                    primary = Color(0xFF9AAEFF),
                    onPrimary = Color(0xFF10172B),
                    secondary = Color(0xFFB7A7FF),
                    onSecondary = Color(0xFF171329),
                    tertiary = Color(0xFF65D7F2),
                    background = Color(0xFF070B16),
                    onBackground = Color(0xFFF4F6FF),
                    onSurface = Color(0xFFF4F6FF),
                    onSurfaceVariant = Color(0xFFB6C0D8),
                    error = Color(0xFFFF7185)
                )
            ) {
                // Stato LazyList standard e indipendente per ogni schermata.
                // Le liste restano lazy e non compongono tutti i brani in una volta,
                // ma non eseguono trasformazioni di altezza/scala durante lo scroll.
                val wearListStates = listOf(
                    rememberLazyListState(), // 0 menu
                    rememberLazyListState(), // 1 player
                    rememberLazyListState(), // 2 libreria Watch
                    rememberLazyListState(), // 3 libreria Phone
                    rememberLazyListState(), // 4 playlist
                    rememberLazyListState(), // 5 cache
                    rememberLazyListState(), // 6 selezione playlist Watch
                    rememberLazyListState(), // 7 selezione playlist Phone
                    rememberLazyListState(), // 8 trasferimento
                    rememberLazyListState(), // 9 gestione playlist
                    rememberLazyListState(), // 10 dettaglio cache
                    rememberLazyListState(), // 11 playlist salvate
                    rememberLazyListState(), // 12 modifica playlist
                    rememberLazyListState()  // 13 conferma eliminazione
                )
                // Callback stabili: un cambio di stato in Activity non invalida
                // tutte le card del menu solo perché sono state create nuove lambda.
                val menuOnOpenWatchLibrary = remember(this@MainActivity) { { mainTabsParentPage = 1; navigateTo(2); refreshLibraryAsync() } }
                val menuOnPlayAllWatch = remember(this@MainActivity) {
                    {
                        refreshLibraryAsync {
                            val queue = tracks.map { PlaylistItem("watch", it.name, it.name, it.size) }
                            if (queue.isEmpty()) {
                                status = "Nessun brano disponibile sul Watch."
                            } else {
                                shuffleEnabled = false
                                activePlaylistQueue = queue
                                activePlaylistIndex = 0
                                status = "Riproduzione di tutti i brani Watch (" + queue.size + ")."
                                navigateTo(1)
                                playPlaylistItem(0)
                            }
                        }
                    }
                }
                val menuOnOpenPhoneLibrary = remember(this@MainActivity) { { mainTabsParentPage = 1; navigateTo(3) } }
                val menuOnPlayAllPhone = remember(this@MainActivity) {
                    { playAllPhoneAfterLibrary = true; requestRemoteLibrary() }
                }
                val menuOnOpenPlaylists = remember(this@MainActivity) {
                    { savedPlaylistsParentPage = 1; navigateTo(11); refreshLibraryAsync(); requestRemoteLibrary() }
                }
                val menuOnCreatePlaylist = remember(this@MainActivity) {
                    {
                        clearPlaylistSelection()
                        playlistNameInput = ""
                        editingPlaylistId = null
                        playlistParentPage = 1
                        playlistShuffle = false
                        playlistStatus = "Seleziona brani dalle due librerie."
                        refreshLibraryAsync()
                        requestRemoteLibrary()
                        navigateTo(9)
                    }
                }
                val menuOnOpenCache = remember(this@MainActivity) {
                    { cacheParentPage = 1; refreshTemporaryCacheInfo(); navigateTo(10) }
                }
                AppScaffold {
                    // Mantiene il Pager vivo durante la navigazione secondaria: il ritorno
                    // al Lettore non deve ricreare la gerarchia di gesture e focus.
                    val rootComposeView = LocalView.current
                    var lastRootGeometry by remember { mutableStateOf("") }
                    DisposableEffect(rootComposeView) {
                        WristPipeDiagnosticLog.append(this@MainActivity, "ROOT_POINTER_COMPOSE_ENTER", "page=$currentPage view=${rootComposeView.javaClass.simpleName}")
                        val attachListener = object : android.view.View.OnAttachStateChangeListener {
                            override fun onViewAttachedToWindow(v: android.view.View) {
                                WristPipeDiagnosticLog.append(this@MainActivity, "ROOT_POINTER_VIEW_ATTACHED", "page=$currentPage class=${v.javaClass.simpleName} attached=${v.isAttachedToWindow}")
                                logTouchViewSnapshot("COMPOSE_VIEW_ATTACHED")
                            }
                            override fun onViewDetachedFromWindow(v: android.view.View) {
                                WristPipeDiagnosticLog.append(this@MainActivity, "ROOT_POINTER_VIEW_DETACHED", "page=$currentPage class=${v.javaClass.simpleName}")
                            }
                        }
                        rootComposeView.addOnAttachStateChangeListener(attachListener)
                        onDispose {
                            rootComposeView.removeOnAttachStateChangeListener(attachListener)
                            WristPipeDiagnosticLog.append(this@MainActivity, "ROOT_POINTER_COMPOSE_EXIT", "page=$currentPage")
                        }
                    }
                    Box(
                        Modifier.fillMaxSize()
                            .onGloballyPositioned { coordinates ->
                                val position = coordinates.positionInWindow()
                                val geometry = "page=$currentPage size=${coordinates.size.width}x${coordinates.size.height} position=${position.x.toInt()},${position.y.toInt()} attached=${rootComposeView.isAttachedToWindow} shown=${rootComposeView.isShown}"
                                if (geometry != lastRootGeometry) {
                                    lastRootGeometry = geometry
                                    WristPipeDiagnosticLog.append(this@MainActivity, "ROOT_POINTER_GEOMETRY", geometry)
                                }
                            }
                            .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(
                                        pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial
                                    )
                                    event.changes.forEach { traceComposePointer("ROOT", it) }
                                }
                            }
                        }
                    ) {
                        Box(
                            Modifier.fillMaxSize()
                                .onFocusChanged {
                                    traceFocusChange("PLAYER_GROUP", it.isFocused, it.hasFocus, it.isCaptured)
                                }
                                .hierarchicalFocusGroup(active = currentPage == 1)
                        ) {
                            PlayerPagerScreen(
                            isActive = currentPage == 1,
                            menuListState = wearListStates[0],
                            onOpenWatchLibrary = menuOnOpenWatchLibrary,
                            onOpenPhoneLibrary = menuOnOpenPhoneLibrary,
                            onOpenPlaylists = menuOnOpenPlaylists,
                                onOpenCache = menuOnOpenCache
                            )
                        }
                        val watchBackStack = rememberNavBackStack(WatchDestination.PlayerAndMenu as NavKey)
                    val swipeDismissableStrategy = rememberSwipeDismissableSceneStrategy<NavKey>()

                    DisposableEffect(watchBackStack) {
                        navigationDispatcher = { requestedPage ->
                            val target = WatchDestination.forPage(requestedPage)
                            val existingIndex = watchBackStack.indexOf(target)
                            if (existingIndex >= 0) {
                                while (watchBackStack.lastIndex > existingIndex) {
                                    watchBackStack.removeAt(watchBackStack.lastIndex)
                                }
                            } else {
                                watchBackStack.add(target)
                            }
                        }
                        backNavigationDispatcher = {
                            if (watchBackStack.size > 1) {
                                watchBackStack.removeAt(watchBackStack.lastIndex)
                            }
                        }
                        onDispose {
                            navigationDispatcher = null
                            backNavigationDispatcher = null
                        }
                    }

                    LaunchedEffect(watchBackStack.lastOrNull()) {
                        val page = (watchBackStack.lastOrNull() as? WatchDestination)?.page ?: 1
                        if (currentPage != page) {
                            currentPage = page
                            WristPipeDiagnosticLog.append(
                                this@MainActivity, "NAVIGATION_DESTINATION_CHANGED",
                                "destination=${watchBackStack.lastOrNull()} page=$page stackSize=${watchBackStack.size}"
                            )
                        }
                    }

                    @Composable
                    fun SecondaryScreenContent(destination: WatchDestination) {
                        val currentPage = destination.page
                        // Le side effect della schermata devono essere attivi solo quando
                        // la destinazione è quella in cima al back stack.
                        val isActiveDestination = this@MainActivity.currentPage == currentPage
                        val wearListState = wearListStates[currentPage.coerceIn(wearListStates.indices)]
                        val listRotaryBehavior = remember(wearListState) {
                            RotaryScrollableDefaults.behavior(scrollableState = wearListState)
                        }
                                            ScreenScaffold(
                                                scrollState = wearListState,
                                                scrollIndicator = { ScrollIndicator(state = wearListState) }
                                            ) { scaffoldPadding ->
                                                LaunchedEffect(currentPage) {
                                                    if (currentPage != 0 && currentPage != 1) wearListState.scrollToItem(0)
                                                }
                                                LaunchedEffect(
                                                    currentPage, isActiveDestination,
                                                    pendingRemoteRequestId, remoteTransferFinalized, remoteTempFile
                                                ) {
                                                    val completedFile = remoteTempFile
                                                    if (isActiveDestination && currentPage == 8 &&
                                                        pendingRemoteRequestId == null && remoteTransferFinalized &&
                                                        completedFile != null && completedFile.exists() &&
                                                        cacheCompletionTimestampFile(completedFile).exists()) {
                                                        cacheParentPage = 0
                                                        refreshTemporaryCacheInfo()
                                                        navigateTo(10)
                                                    }
                                                }
                                        LaunchedEffect(currentPage, isActiveDestination) {
                                            if (currentPage == 10 && isActiveDestination) {
                                                while (isActiveDestination && this@MainActivity.currentPage == 10) {
                                                    cacheCountdownTick = System.currentTimeMillis()
                                                    delay(60_000L)
                                                }
                                            }
                                        }
                                        Box(
                                            modifier = Modifier.fillMaxSize()
                                                .background(MaterialTheme.colorScheme.background)
                                                .onFocusChanged {
                                                    traceFocusChange("SECONDARY_GROUP", it.isFocused, it.hasFocus, it.isCaptured)
                                                }
                                                .hierarchicalFocusGroup(active = currentPage != 1)
                                                // Questo nodo stabile copre l'intero schermo secondario:
                                                // i tocchi restano nella gerarchia di questa schermata e
                                                // non raggiungono il Pager sottostante. Non consuma eventi,
                                                // quindi i clickable dei figli continuano a funzionare.
                                                .pointerInput(Unit) {
                                                    awaitPointerEventScope {
                                                        while (true) {
                                                            val event = awaitPointerEvent(
                                                                pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial
                                                            )
                                                            event.changes.forEach { traceComposePointer("SECONDARY", it) }
                                                        }
                                                    }
                                                }
                                                .requestFocusOnHierarchyActive()
                                                .rotaryScrollable(
                                                    behavior = listRotaryBehavior,
                                                    focusRequester = listRotaryFocusRequester
                                                )
                                        ) {
                                            when (destination) {
                                                WatchDestination.HomeMenu -> WatchHomeMenu(
                                                    scaffoldPadding = scaffoldPadding,
                                                    listState = wearListStates[0],
                                                    watchTrackCount = tracks.size,
                                                    phoneTrackCount = remoteTracks.size,
                                                    playlistCount = savedPlaylists.size,
                                                    phoneConnected = phoneConnected,
                                                    watchBatteryPercent = watchBatteryPercent,
                                                    phoneBatteryPercent = phoneBatteryPercent,
                                                    onOpenWatchLibrary = menuOnOpenWatchLibrary,
                                                    onOpenPhoneLibrary = menuOnOpenPhoneLibrary,
                                                    onOpenPlaylists = menuOnOpenPlaylists,
                                                    onOpenCache = menuOnOpenCache
                                                )
                                                WatchDestination.WatchLibrary -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    item {
                                                        Column(
                                                            Modifier.fillMaxWidth(),
                                                            horizontalAlignment = Alignment.CenterHorizontally
                                                        ) {
                                                            WearPageTitle("MUSICA WATCH")
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                                                                horizontalArrangement = Arrangement.Center,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                WearOutlineIcon("watch", Color(0xFF72DFFF), Modifier.size(16.dp))
                                                                Spacer(Modifier.size(6.dp))
                                                                Text(
                                                                    "${tracks.size} brani",
                                                                    fontSize = 12.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                    }
                                                    item {
                                                        Box(
                                                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Box(
                                                                Modifier.size(44.dp).clickable(onClick = menuOnPlayAllWatch),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Box(
                                                                    Modifier.size(34.dp).clip(CircleShape)
                                                                        .background(Color(0x553B6E9D)),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    WearOutlineIcon("play", Color(0xFF72DFFF), Modifier.size(18.dp))
                                                                }
                                                            }
                                                        }
                                                    }
                                                    if (tracks.isEmpty()) {
                                                        item {
                                                            Card(onClick = { refreshLibraryAsync() }, modifier = Modifier.fillMaxWidth()) {
                                                                Text(
                                                                    "Nessun brano offline sul Watch. Tocca per aggiornare.",
                                                                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                                                                    fontSize = 12.sp,
                                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                                                )
                                                            }
                                                        }
                                                    } else {
                                                        items(tracks, key = { "watch-library-${it.name}" }) { track ->
                                                            Card(
                                                                onClick = {
                                                                    libraryPlaybackMode = LibraryPlaybackMode.SINGLE
                                                                    playTrack(track)
                                                                    navigateTo(1)
                                                                },
                                                                modifier = Modifier.fillMaxWidth()
                                                            ) {
                                                                Row(
                                                                    Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 1.dp),
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    WearOutlineIcon("music", Color(0xFF72DFFF), Modifier.size(16.dp))
                                                                    Column(Modifier.weight(1f).padding(start = 7.dp)) {
                                                                        Text(
                                                                            track.name,
                                                                            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2),
                                                                            fontSize = 12.sp,
                                                                            maxLines = 1,
                                                                            overflow = TextOverflow.Clip
                                                                        )
                                                                        Text(
                                                                            formatSize(track.size),
                                                                            fontSize = 10.sp,
                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                        )
                                                                    }
                                                                    WearOutlineIcon("list-start", MaterialTheme.colorScheme.primary,
                                                                        Modifier.size(18.dp).clickable {
                                                                            libraryPlaybackMode = LibraryPlaybackMode.LOOP
                                                                            playTrack(track)
                                                                            navigateTo(1)
                                                                        })
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                WatchDestination.SavedPlaylists -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    item {
                                                        Column(
                                                            Modifier.fillMaxWidth(),
                                                            horizontalAlignment = Alignment.CenterHorizontally
                                                        ) {
                                                            WearPageTitle("PLAYLIST", "${savedPlaylists.size} playlist")
                                                            Box(
                                                                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Box(
                                                                    Modifier.size(44.dp).clickable(onClick = menuOnCreatePlaylist),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    Box(
                                                                        Modifier.size(34.dp).clip(CircleShape)
                                                                            .background(Color(0x33317E65)),
                                                                        contentAlignment = Alignment.Center
                                                                    ) {
                                                                        WearOutlineIcon("plus", Color(0xFF8EE6C2), Modifier.size(18.dp))
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                        if (savedPlaylists.isEmpty()) {
                                                            item {
                                                                
                                                                Box(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        
                                                                ) {
                                                                    Text(
                                                                        "Non hai ancora creato playlist.",
                                                                        fontSize = 12.sp,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                                                    )
                                                                }
                                                            }
                                                        } else {
                                                            items(savedPlaylists, key = { "saved-playlist-" + it.optString("id") }) { playlist ->
                                                                
                                                                val playlistId = playlist.optString("id")
                                                                val isExpanded = expandedPlaylistId == playlistId
                                                                val playlistTracks = playlist.optJSONArray("tracks") ?: JSONArray()
                                                                Box(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        
                                                                ) {
                                                                    Card(modifier = Modifier.fillMaxWidth()) {
                                                                        Column(Modifier.fillMaxWidth().padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                                Column(
                                                                                    modifier = Modifier.weight(1f).clickable {
                                                                                        expandedPlaylistId = if (isExpanded) null else playlistId
                                                                                    }
                                                                                ) {
                                                                                    Text(
                                                                                        playlist.optString("name", "Playlist"),
                                                                                        modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2),
                                                                                        fontSize = 13.sp,
                                                                                        fontWeight = FontWeight.Bold,
                                                                                        maxLines = 1,
                                                                                        overflow = TextOverflow.Clip
                                                                                    )
                                                                                    Text(
                                                                                        "${playlistTracks.length()} brani",
                                                                                        fontSize = 11.sp,
                                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                                    )
                                                                                }
                                                                                Row(
                                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                                    verticalAlignment = Alignment.CenterVertically
                                                                                ) {
                                                                                    Box(Modifier.size(23.dp).clickable { playSavedPlaylist(playlist) }, contentAlignment = Alignment.Center) {
                                                                                        WearOutlineIcon("play", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                                                                    }
                                                                                    Box(Modifier.size(23.dp).clickable { beginEditSavedPlaylist(playlist) }, contentAlignment = Alignment.Center) {
                                                                                        WearOutlineIcon("edit-3", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                                                                    }
                                                                                    Box(Modifier.size(23.dp).clickable { pendingPlaylistDeleteId = playlistId }, contentAlignment = Alignment.Center) {
                                                                                        WearOutlineIcon("x", MaterialTheme.colorScheme.error, Modifier.size(17.dp))
                                                                                    }
                                                                                }
                                                                            }
                                                                            if (isExpanded) {
                                                                                if (playlistTracks.length() == 0) {
                                                                                    Text("Playlist vuota", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                                } else {
                                                                                    for (index in 0 until playlistTracks.length()) {
                                                                                        val trackItem = playlistTracks.optJSONObject(index) ?: continue
                                                                                        val source = trackItem.optString("source")
                                                                                        val haptic = LocalHapticFeedback.current
                                                                                        Row(
                                                                                            Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 1.dp)
                                                                                                 .pointerInput(playlistId, index) {
                                                                                                     var accumulated = 0f
                                                                                                     var currentIndex = index
                                                                                                     detectDragGesturesAfterLongPress(
                                                                                                         onDragStart = {
                                                                                                             draggingPlaylistTrackIndex = currentIndex
                                                                                                             haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                                                         },
                                                                                                         onDragEnd = { draggingPlaylistTrackIndex = null },
                                                                                                         onDragCancel = { draggingPlaylistTrackIndex = null }
                                                                                                     ) { change, dragAmount ->
                                                                                                         accumulated += dragAmount.y
                                                                                                         if (abs(accumulated) >= 30.dp.toPx()) {
                                                                                                             val step = if (accumulated > 0f) 1 else -1
                                                                                                             val nextIndex = currentIndex + step
                                                                                                             if (moveSavedPlaylistTrack(playlistId, currentIndex, nextIndex)) {
                                                                                                                 currentIndex = nextIndex
                                                                                                                 draggingPlaylistTrackIndex = currentIndex
                                                                                                                 haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                                                             }
                                                                                                             accumulated = 0f
                                                                                                         }
                                                                                                         change.consume()
                                                                                                     }
                                                                                                 }
                                                                                                 .graphicsLayer {
                                                                                                     val active = draggingPlaylistTrackIndex == index
                                                                                                     scaleX = if (active) 1.075f else 1f
                                                                                                     scaleY = if (active) 1.075f else 1f
                                                                                                     rotationZ = if (active) 2.4f else 0f
                                                                                                 },
                                                                                            verticalAlignment = Alignment.CenterVertically
                                                                                        ) {
                                                                                            WearOutlineIcon(if (source == "watch") "watch" else "smartphone", MaterialTheme.colorScheme.primary, Modifier.size(14.dp))
                                                                                            Text(
                                                                                                trackItem.optString("name", "Brano"),
                                                                                                modifier = Modifier.weight(1f).padding(start = 7.dp).basicMarquee(iterations = 2),
                                                                                                fontSize = 11.sp,
                                                                                                maxLines = 1,
                                                                                                overflow = TextOverflow.Clip
                                                                                            )
                                                                                        }
                                                                                    }
                                                                                }
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                }
                                                WatchDestination.WatchTrackPicker -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         WearPageTitle("BRANI SUL WATCH", "Tocca un brano per selezionarlo") 
                                        }
                        }
                                                    if (tracks.isEmpty()) {
                                                        item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         Text("Nessun brano offline sul Watch.", fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant) 
                                        }
                        }
                                                    } else {
                                                        items(tracks, key = { "playlist-watch-${it.name}" }) {
                                            track ->
                                             
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         
                                                            val key = "watch:" + track.name
                                                            val chosen = playlistSelection.contains(key)
                                                            val duplicateName = !chosen &&
                                                                selectedPlaylistNames(excludingKey = key).contains(normalizedPlaylistName(track.name))
                                                            Card(
                                                                onClick = {
                                                                    setPlaylistTrackSelected(
                                                                        source = key.substringBefore(':'),
                                                                        id = key.substringAfter(':'),
                                                                        name = track.name,
                                                                        size = track.size,
                                                                        selected = !chosen
                                                                    )
                                                                },
                                                                enabled = chosen || !duplicateName, modifier = Modifier.fillMaxWidth().graphicsLayer {
                                                                alpha = if (duplicateName) 0.38f else 1f
                                                            }) {
                                                                Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                                                                    WearOutlineIcon(if (chosen) "check-circle" else "circle", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                                                    Text(track.name, modifier = Modifier.weight(1f).padding(start = 7.dp).basicMarquee(iterations = 2),
                                                                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Clip)
                                                                    WearOutlineIcon("play", MaterialTheme.colorScheme.primary, Modifier.size(17.dp).clickable { playTrack(track); navigateTo(1) })
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    }
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                        
                                                        Text("\${playlistSelection.size} selezionati", fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    
                                        }
                        }
                                                }
                                                WatchDestination.PhoneTrackPicker -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         WearPageTitle("BRANI SUL TELEFONO", "Tocca un brano per selezionarlo") 
                                        }
                        }
                                                    if (remoteTracks.isEmpty()) {
                                                        item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         Text("Nessun brano trovato. Verifica la connessione con il telefono.", fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant) 
                                        }
                        }
                                                    } else {
                                                        items(remoteTracks, key = { "playlist-phone-${it.id}" }) {
                                            track ->
                                             
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         
                                                            val key = "phone:" + track.id
                                                            val chosen = playlistSelection.contains(key)
                                                            val duplicateName = !chosen &&
                                                                selectedPlaylistNames(excludingKey = key).contains(normalizedPlaylistName(track.name))
                                                            Card(
                                                                onClick = {
                                                                    setPlaylistTrackSelected(
                                                                        source = key.substringBefore(':'),
                                                                        id = key.substringAfter(':'),
                                                                        name = track.name,
                                                                        size = track.size,
                                                                        selected = !chosen
                                                                    )
                                                                },
                                                                enabled = chosen || !duplicateName, modifier = Modifier.fillMaxWidth().graphicsLayer {
                                                                alpha = if (duplicateName) 0.38f else 1f
                                                            }) {
                                                                Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                                                                    WearOutlineIcon(if (chosen) "check-circle" else "circle", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                                                    Column(Modifier.weight(1f).padding(start = 7.dp)) {
                                                                        Text(track.name, modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Clip)
                                                                        Text(formatSize(track.size), fontSize = 12.sp,
                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                    }
                                                                    WearOutlineIcon("play", MaterialTheme.colorScheme.primary, Modifier.size(17.dp).clickable { playRemoteTrack(track); navigateTo(1) })
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    }
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                        
                                                        Text("\${playlistSelection.size} selezionati", fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    
                                        }
                        }
                                                }
                                                WatchDestination.DownloadBuffer -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         WearPageTitle("DOWNLOAD E BUFFERING") 
                                        }
                        }
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                        
                                                        Card(modifier = Modifier.fillMaxWidth()) {
                                                            Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                                                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                                Text("STATO ATTUALE", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                                                    color = MaterialTheme.colorScheme.primary)
                                                                val transferProgress = if (remoteExpectedSize > 0L)
                                                                    (remoteProgressBytes.toFloat() / remoteExpectedSize.toFloat()).coerceIn(0f, 1f)
                                                                    else 0f
                                                                Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                                                                    drawRoundRect(Color(0xFF27334B), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
                                                                    if (transferProgress > 0f) drawRoundRect(
                                                                        Color(0xFF65D7F2), size = androidx.compose.ui.geometry.Size(size.width * transferProgress, size.height),
                                                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                                                                    )
                                                                }
                                                                if (remoteExpectedSize > 0L) Row(verticalAlignment = Alignment.CenterVertically) {
                                                                    WearOutlineIcon("download", MaterialTheme.colorScheme.primary, Modifier.size(14.dp))
                                                                    Spacer(Modifier.size(5.dp))
                                                                    Text("${(transferProgress * 100).toInt()}% · ${formatSize(remoteProgressBytes)} / ${formatSize(remoteExpectedSize)}",
                                                                        fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                                                }
                                                            }
                                                        }
                                                    
                                        }
                        }
                                                }
                                                WatchDestination.PhoneLibrary -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    item {
                                                        Column(
                                                            Modifier.fillMaxWidth(),
                                                            horizontalAlignment = Alignment.CenterHorizontally
                                                        ) {
                                                            WearPageTitle("MUSICA PHONE")
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                                                                horizontalArrangement = Arrangement.Center,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                WearOutlineIcon("smartphone", Color(0xFFC5B4FF), Modifier.size(16.dp))
                                                                Spacer(Modifier.size(6.dp))
                                                                Text(
                                                                    "${remoteTracks.size} brani",
                                                                    fontSize = 12.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                    }
                                                    item {
                                                        Box(
                                                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Box(
                                                                Modifier.size(44.dp).clickable(onClick = menuOnPlayAllPhone),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Box(
                                                                    Modifier.size(34.dp).clip(CircleShape)
                                                                        .background(Color(0x553B6E9D)),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    WearOutlineIcon("play", Color(0xFFC5B4FF), Modifier.size(18.dp))
                                                                }
                                                            }
                                                        }
                                                    }
                                                    if (remoteTracks.isEmpty()) {
                                                        item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                        
                                                            Card(onClick = { requestRemoteLibrary() }, modifier = Modifier.fillMaxWidth()) {
                                                                Text("Aggiorna libreria remota", modifier = Modifier.fillMaxWidth().padding(8.dp), fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                                            }
                                                        
                                        }
                        }
                                                    } else {
                                                        items(remoteTracks, key = { "remote-" + it.id }) {
                                            track ->
                                             
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         
                                                            Card(onClick = {
                                                                libraryPlaybackMode = LibraryPlaybackMode.SINGLE
                                                                playRemoteTrack(track)
                                                                navigateTo(1)
                                                            }, modifier = Modifier.fillMaxWidth()) {
                                                                val offlineAvailable = tracks.any {
                                                                    canonicalLibraryName(it.name) == canonicalLibraryName(track.name)
                                                                }
                                                                val cachedFile = remoteCacheFile(track)
                                                                val cacheAvailable = !offlineAvailable &&
                                                                    track.size > 0L && cachedFile.exists() && cachedFile.length() == track.size
                                                                Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                                                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                                        WearIconBadge("smartphone", Color(0xFFC5B4FF), Color(0x334E3E91))
                                                                        if (offlineAvailable) {
                                                                            WearOutlineIcon("watch", Color(0xFF77E2D2), Modifier.size(13.dp))
                                                                        } else if (cacheAvailable) {
                                                                            WearOutlineIcon("clock", Color(0xFFFFCF78), Modifier.size(13.dp))
                                                                        }
                                                                    }
                                                                    Column(Modifier.weight(1f).padding(start = 7.dp)) {
                                                                        Text(track.name, modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Clip)
                                                                        Text(formatSize(track.size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                    }
                                                                    WearOutlineIcon("list-start", MaterialTheme.colorScheme.primary,
                                                                        Modifier.size(18.dp).clickable {
                                                                            libraryPlaybackMode = LibraryPlaybackMode.LOOP
                                                                            playRemoteTrack(track)
                                                                            navigateTo(1)
                                                                        })
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    }
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         Card(onClick = { requestRemoteLibrary() }, modifier = Modifier.fillMaxWidth()) { Text("AGGIORNA ELENCO", modifier = Modifier.fillMaxWidth().padding(9.dp), fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) } 
                                        }
                        }
                                                }
                                                WatchDestination.Cache -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         WearPageTitle("CACHE", "Scadenza automatica: 24 ore") 
                                        }
                        }
                                                    val cacheFiles = temporaryCacheFilesState
                                                    val cacheTransferInProgress = remotePlayingName != null &&
                                                        !remoteTransferFinalized && remoteExpectedSize > 0L
                                                    if (cacheTransferInProgress) {
                                                        item {
                                                            val received = remoteProgressBytes.coerceIn(0L, remoteExpectedSize)
                                                            val progress = (received.toFloat() / remoteExpectedSize.toFloat()).coerceIn(0f, 1f)
                                                            val percent = (progress * 100f).toInt().coerceIn(0, 100)
                                                            
                                                            Box(
                                                                modifier = Modifier.fillMaxWidth()
                                                            ) {
                                                                Card(modifier = Modifier.fillMaxWidth()) {
                                                                    Column(
                                                                        Modifier.fillMaxWidth().padding(10.dp),
                                                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                                                    ) {
                                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                                            WearOutlineIcon("download", MaterialTheme.colorScheme.primary, Modifier.size(16.dp))
                                                                            Text("TRASFERIMENTO IN CORSO", modifier = Modifier.padding(start = 6.dp),
                                                                                fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                                                                color = MaterialTheme.colorScheme.primary)
                                                                        }
                                                                        Text(remotePlayingName ?: "Audio dal Phone", fontSize = 13.sp,
                                                                            fontWeight = FontWeight.SemiBold, maxLines = 2,
                                                                            overflow = TextOverflow.Ellipsis)
                                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                                            Text("$percent%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                                            Text("${formatSize(received)} / ${formatSize(remoteExpectedSize)}",
                                                                                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                        }
                                                                        Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                                                                            .background(Color(0x553B6E9D))) {
                                                                            Box(Modifier.fillMaxWidth(progress).height(7.dp).clip(CircleShape)
                                                                                .background(Color(0xFF38C8F4)))
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                    item {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
                                                            horizontalArrangement = Arrangement.Center,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            WearOutlineIcon("hard-drive", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                                            Text(formatSize(temporaryCacheSize), modifier = Modifier.padding(start = 7.dp),
                                                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                                        }
                                                    }
                                                    if (cacheFiles.isEmpty() && !cacheTransferInProgress) {
                                                        item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                        
                                                            Card(modifier = Modifier.fillMaxWidth()) {
                                                                Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                                    WearOutlineIcon("clock", MaterialTheme.colorScheme.primary, Modifier.size(26.dp))
                                                                    Text("Cache vuota", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                                                    Text("I brani riprodotti dal telefono compariranno qui.",
                                                                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    } else {
                                                        items(cacheFiles, key = { it.name }) {
                                            cacheFile ->
                                             
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         
                                                            val cacheName = temporaryCacheDisplayName(cacheFile)
                                                            val remaining = formatCacheRemaining(cacheFile, cacheCountdownTick)
                                                            Card(onClick = {
                                                                selectedCacheFile = if (selectedCacheFile == cacheFile) null else cacheFile
                                                                pendingCacheActionFile = null
                                                                pendingCacheAction = ""
                                                            }, modifier = Modifier.fillMaxWidth()) {
                                                                Column(Modifier.fillMaxWidth().padding(7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                                    Text(cacheName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                                                    Text("${formatSize(cacheFile.length())} · scadenza tra $remaining",
                                                                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                    if (selectedCacheFile == cacheFile) {
                                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                                                                            verticalAlignment = Alignment.CenterVertically) {
                                                                            Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF176B58))
                                                                                .clickable { pendingCacheActionFile = cacheFile; pendingCacheAction = "save" },
                                                                                contentAlignment = Alignment.Center) {
                                                                                Text("↓", fontSize = 21.sp, color = Color.White)
                                                                            }
                                                                            Spacer(Modifier.size(10.dp))
                                                                            Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF9D3548))
                                                                                .clickable { pendingCacheActionFile = cacheFile; pendingCacheAction = "delete" },
                                                                                contentAlignment = Alignment.Center) {
                                                                                Text("♲", fontSize = 19.sp, color = Color.White)
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    }
                                                    item {
                                                        Card(
                                                            onClick = { showClearCacheConfirmation = true },
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) {
                                                            Row(
                                                                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                WearIconBadge("trash-2", Color(0xFFFF9AA8), Color(0x335D2632))
                                                                Column(Modifier.weight(1f).padding(start = 9.dp)) {
                                                                    Text("SVUOTA CACHE", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                                                }
                                                                WearOutlineIcon("chevron-right", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(16.dp))
                                                            }
                                                        }
                                                    }
                                                }
                                                WatchDestination.PlaylistEditor -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         WearPageTitle("SELEZIONA BRANI", "${playlistSelection.size} selezionati") 
                                        }
                        }
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                                                Card(modifier = Modifier.fillMaxWidth()) {
                                                    Column(Modifier.fillMaxWidth().padding(7.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        BasicTextField(
                                                            value = playlistNameInput,
                                                            onValueChange = { playlistNameInput = it },
                                                            singleLine = true,
                                                            textStyle = androidx.compose.ui.text.TextStyle(
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                fontSize = 14.sp
                                                            ),
                                                            decorationBox = { inner ->
                                                                if (playlistNameInput.isBlank()) {
                                                                    Text("Nome playlist", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                }
                                                                inner()
                                                            }
                                                        )
                                                        Text(
                                                            if (playlistShuffle) "Ordine casuale" else "Ordine lineare",
                                                            modifier = Modifier.clickable { playlistShuffle = !playlistShuffle },
                                                            fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         Text("MUSICA WATCH", fontSize = 13.sp, fontWeight = FontWeight.Bold) 
                                        }
                        }
                                                    if (tracks.isEmpty()) {
                                                        item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         Text("Nessun brano offline.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) 
                                        }
                        }
                                                    } else {
                                                        items(tracks, key = { "newpl-watch-${it.name}" }) {
                                            track ->
                                             
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         
                                                            val key = "watch:" + track.name
                                                            val chosen = playlistSelection.contains(key)
                                                            val duplicateName = !chosen &&
                                                                selectedPlaylistNames(excludingKey = key).contains(normalizedPlaylistName(track.name))
                                                            Card(
                                                                modifier = Modifier.fillMaxWidth().graphicsLayer {
                                                                    alpha = if (duplicateName) 0.38f else 1f
                                                                }) {
                                                                Row(
                                                                    Modifier.fillMaxWidth()
                                                                        .clickable(enabled = chosen || !duplicateName) {
                                                                            setPlaylistTrackSelected(
                                                                                source = "watch",
                                                                                id = track.name,
                                                                                name = track.name,
                                                                                size = track.size,
                                                                                selected = !chosen
                                                                            )
                                                                        }
                                                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    WearOutlineIcon(if (chosen) "check-circle" else "circle", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                                                    Text(track.name, modifier = Modifier.weight(1f).padding(start = 6.dp).basicMarquee(iterations = 2),
                                                                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Clip)
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    }
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         Text("MUSICA PHONE", fontSize = 13.sp, fontWeight = FontWeight.Bold) 
                                        }
                        }
                                                    if (remoteTracks.isEmpty()) {
                                                        item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         Text("Nessun brano remoto. Controlla la cartella musicale sul Phone.", fontSize = 11.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant) 
                                        }
                        }
                                                    } else {
                                                        items(remoteTracks, key = { "newpl-phone-${it.id}" }) {
                                            track ->
                                             
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         
                                                            val key = "phone:" + track.id
                                                            val chosen = playlistSelection.contains(key)
                                                            val duplicateName = !chosen &&
                                                                selectedPlaylistNames(excludingKey = key).contains(normalizedPlaylistName(track.name))
                                                            Card(
                                                                modifier = Modifier.fillMaxWidth().graphicsLayer {
                                                                    alpha = if (duplicateName) 0.38f else 1f
                                                                }) {
                                                                Row(
                                                                    Modifier.fillMaxWidth()
                                                                        .clickable(enabled = chosen || !duplicateName) {
                                                                            setPlaylistTrackSelected(
                                                                                source = "phone",
                                                                                id = track.id,
                                                                                name = track.name,
                                                                                size = track.size,
                                                                                selected = !chosen
                                                                            )
                                                                        }
                                                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    WearOutlineIcon(if (chosen) "check-circle" else "circle", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                                                    Column(Modifier.weight(1f).padding(start = 6.dp)) {
                                                                        Text(track.name, modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Clip)
                                                                        Text(formatSize(track.size), fontSize = 11.sp,
                                                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                    }
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    }
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                        
                                                        Text(
                                                            "Torna indietro per scegliere Play, Salva o Annulla.",
                                                            modifier = Modifier.fillMaxWidth(),
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                                        )
                                                    
                                        }
                        }
                                                }
                                                WatchDestination.PlaylistActions -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    item {
                                                        Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                                                            Column(
                                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                                verticalArrangement = Arrangement.spacedBy(24.dp)
                                                            ) {
                                                                Row(horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                                    verticalAlignment = Alignment.CenterVertically) {
                                                                    Box(Modifier.size(44.dp).clickable(enabled = playlistSelection.isNotEmpty()) { playSelectedTracks() }, contentAlignment = Alignment.Center) {
                                                                        Box(Modifier.size(34.dp).clip(CircleShape)
                                                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                                                            contentAlignment = Alignment.Center) {
                                                                            WearOutlineIcon("play", MaterialTheme.colorScheme.primary, Modifier.size(19.dp))
                                                                        }
                                                                    }
                                                                    Box(Modifier.size(44.dp).clickable(enabled = playlistSelection.isNotEmpty()) { createPlaylist() }, contentAlignment = Alignment.Center) {
                                                                        Box(Modifier.size(34.dp).clip(CircleShape)
                                                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                                                            contentAlignment = Alignment.Center) {
                                                                            WearOutlineIcon("save", MaterialTheme.colorScheme.primary, Modifier.size(19.dp))
                                                                        }
                                                                    }
                                                                    Box(Modifier.size(44.dp).clickable { navigateTo(9) }, contentAlignment = Alignment.Center) {
                                                                        Box(Modifier.size(34.dp).clip(CircleShape)
                                                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                                                            contentAlignment = Alignment.Center) {
                                                                            WearOutlineIcon("arrow-left", MaterialTheme.colorScheme.primary, Modifier.size(19.dp))
                                                                        }
                                                                    }
                                                                    Box(Modifier.size(44.dp).clickable {
                                                                            clearPlaylistSelection()
                                                                            playlistNameInput = ""
                                                                            playlistShuffle = false
                                                                            editingPlaylistId = null
                                                                            playlistStatus = "Seleziona brani dalle due librerie."
                                                                            navigateTo(playlistParentPage)
                                                                        }, contentAlignment = Alignment.Center) {
                                                                        Box(Modifier.size(34.dp).clip(CircleShape)
                                                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                                                            contentAlignment = Alignment.Center) {
                                                                            WearOutlineIcon("log-out", MaterialTheme.colorScheme.primary, Modifier.size(19.dp))
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                WatchDestination.DeleteTrack -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.Center
                                                ) {
                                                    item {
                                                        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                                                            horizontalAlignment = Alignment.CenterHorizontally,
                                                            verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                                            Text("ELIMINA?", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.error)
                                                            Row(horizontalArrangement = Arrangement.spacedBy(28.dp),
                                                                verticalAlignment = Alignment.CenterVertically) {
                                                                Box(Modifier.size(40.dp).clip(CircleShape)
                                                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                                                    .clickable { pendingDelete = null; selectedTrack = null; navigateTo(2) },
                                                                    contentAlignment = Alignment.Center) {
                                                                    WearOutlineIcon("x", MaterialTheme.colorScheme.error, Modifier.size(21.dp))
                                                                }
                                                                Box(Modifier.size(40.dp).clip(CircleShape)
                                                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                                                    .clickable { pendingDelete?.let { deleteTrack(it) }; navigateTo(2) },
                                                                    contentAlignment = Alignment.Center) {
                                                                    WearOutlineIcon("check-circle", MaterialTheme.colorScheme.primary, Modifier.size(21.dp))
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                else -> LazyColumn(
                                                    state = wearListState,
                                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                                    contentPadding = scaffoldPadding,
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         WearPageTitle("BRANI WATCH") 
                                        }
                        }
                                                    item {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
                                                            horizontalArrangement = Arrangement.Center,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            WearOutlineIcon("hard-drive", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                                                            Text(formatSize(tracks.sumOf { it.size }), modifier = Modifier.padding(start = 7.dp),
                                                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                                        }
                                                    }
                                                    if (tracks.isEmpty()) {
                                                        item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                        
                                                            Card(modifier = Modifier.fillMaxWidth()) {
                                                                Column(Modifier.fillMaxWidth().padding(9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                                    WearOutlineIcon("music", MaterialTheme.colorScheme.primary, Modifier.size(25.dp))
                                                                    Text("Libreria vuota", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                                                    Text("Invia un MP3 dal telefono", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    } else {
                                                        items(tracks, key = { it.name }) {
                                            track ->
                                             
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                         
                                                            Card(onClick = { playTrack(track); navigateTo(1) }, modifier = Modifier.fillMaxWidth()) {
                                                                Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                                                                    WearOutlineIcon(if (playingName == track.name && isPlaying) "audio-lines" else "music", MaterialTheme.colorScheme.primary, Modifier.size(17.dp), animated = playingName == track.name && isPlaying)
                                                                    Column(Modifier.weight(1f).padding(start = 7.dp)) {
                                                                        Text(track.name, modifier = Modifier.fillMaxWidth().basicMarquee(iterations = 2), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Clip)
                                                                        Text(formatSize(track.size), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                                    }
                                                                    Box(Modifier.size(34.dp).clip(CircleShape)
                                                                        .clickable { selectedTrack = track; pendingDelete = track; navigateTo(13) },
                                                                        contentAlignment = Alignment.Center) {
                                                                        WearOutlineIcon("trash-2", MaterialTheme.colorScheme.error, Modifier.size(18.dp))
                                                                    }
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    }
                                                    offer?.let { incoming ->
                                                        item(key = "incoming-${incoming.id}") {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                        
                                                            Card(modifier = Modifier.fillMaxWidth()) {
                                                                Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                                    Text("MP3 IN ARRIVO", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                                                    Text(incoming.name, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                                        Button(onClick = { acceptOffer(incoming) }, modifier = Modifier.weight(1f)) { Text("Accetta", fontSize = 13.sp) }
                                                                        Button(onClick = { rejectOffer(incoming) }, modifier = Modifier.weight(1f)) { Text("Rifiuta", fontSize = 13.sp) }
                                                                    }
                                                                }
                                                            }
                                                        
                                        }
                        }
                                                    }
                                                    item {
                                            
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    
                                            ) {
                        
                                                        Text(status, modifier = Modifier.padding(6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                                    
                                        }
                        }
                                                }
                                            }
                                            if (showClearCacheConfirmation) {
                                                IconChoiceDialog(
                                                    title = "SVUOTARE LA CACHE?",
                                                    message = "I file temporanei verranno eliminati.",
                                                    onConfirm = ::clearTemporaryCache,
                                                    onDismiss = { showClearCacheConfirmation = false }
                                                )
                                            }
                                            pendingCacheActionFile?.let { file ->
                                                val displayName = temporaryCacheDisplayName(file)
                                                val saveAction = pendingCacheAction == "save"
                                                IconChoiceDialog(
                                                    title = if (saveAction) "SALVARE IL BRANO?" else "ELIMINARE IL FILE?",
                                                    message = displayName,
                                                    destructive = !saveAction,
                                                    onConfirm = {
                                                        if (saveAction) saveCacheFileToLibrary(file, displayName)
                                                        else deleteTemporaryCacheFile(file)
                                                        pendingCacheActionFile = null
                                                        pendingCacheAction = ""
                                                        selectedCacheFile = null
                                                    },
                                                    onDismiss = {
                                                        pendingCacheActionFile = null
                                                        pendingCacheAction = ""
                                                        selectedCacheFile = null
                                                    }
                                                )
                                            }
                                            pendingPlaylistDeleteId?.let { playlistId ->
                                                val playlist = savedPlaylists.firstOrNull { it.optString("id") == playlistId }
                                                if (playlist != null) {
                                                    IconChoiceDialog(
                                                        title = "ELIMINARE LA PLAYLIST?",
                                                        message = playlist.optString("name", "Playlist"),
                                                        onConfirm = {
                                                            deleteSavedPlaylist(playlist)
                                                            pendingPlaylistDeleteId = null
                                                        },
                                                        onDismiss = { pendingPlaylistDeleteId = null }
                                                    )
                                                } else {
                                                    pendingPlaylistDeleteId = null
                                                }
                                            }
                                                }
                                            }
                    }

                    NavDisplay(
                        backStack = watchBackStack,
                        onBack = { backNavigationDispatcher?.invoke() },
                        modifier = Modifier.fillMaxSize(),
                        sceneStrategies = listOf(swipeDismissableStrategy),
                        entryProvider = entryProvider<NavKey> {
                            entry<WatchDestination.PlayerAndMenu> {
                                Box(Modifier.fillMaxSize())
                            }
                            entry<WatchDestination.HomeMenu> { SecondaryScreenContent(WatchDestination.HomeMenu) }
                            entry<WatchDestination.WatchLibrary> { SecondaryScreenContent(WatchDestination.WatchLibrary) }
                            entry<WatchDestination.PhoneLibrary> { SecondaryScreenContent(WatchDestination.PhoneLibrary) }
                            entry<WatchDestination.WatchTrackPicker> { SecondaryScreenContent(WatchDestination.WatchTrackPicker) }
                            entry<WatchDestination.PhoneTrackPicker> { SecondaryScreenContent(WatchDestination.PhoneTrackPicker) }
                            entry<WatchDestination.DownloadBuffer> { SecondaryScreenContent(WatchDestination.DownloadBuffer) }
                            entry<WatchDestination.PlaylistEditor> { SecondaryScreenContent(WatchDestination.PlaylistEditor) }
                            entry<WatchDestination.Cache> { SecondaryScreenContent(WatchDestination.Cache) }
                            entry<WatchDestination.SavedPlaylists> { SecondaryScreenContent(WatchDestination.SavedPlaylists) }
                            entry<WatchDestination.PlaylistActions> { SecondaryScreenContent(WatchDestination.PlaylistActions) }
                            entry<WatchDestination.DeleteTrack> { SecondaryScreenContent(WatchDestination.DeleteTrack) }
                            entry<WatchDestination.OtherPage> { SecondaryScreenContent(it) }
                        }
                    )
                    }
                }
            }
        }
        // I dati locali vengono caricati da onResume tramite backgroundExecutor.
        scheduleTouchViewDiagnostics()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("app.wristpipe.watch.OPEN_READER", false)) {
            WristPipeDiagnosticLog.append(this, "ONGOING_ACTIVITY_TAPPED", "playing=$isPlaying pageBefore=$currentPage")
            navigateTo(1)
        }
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        if (isPlaying && currentPage != 1) navigateTo(1)
        WristPipeDiagnosticLog.append(this, "LIFECYCLE_RESUME", "page=$currentPage playing=$isPlaying pos=$playbackPositionMs")
        refreshPhoneConnection()
        if (currentPage == 1 && menuVisible) refreshMenuBatteryStatus()
        connectionHandler.removeCallbacks(connectionMonitor)
        connectionHandler.postDelayed(connectionMonitor, 3000L)
        // Scansione libreria, playlist e cache fuori dal thread UI.
        loadInitialLocalData()
        updateVolumeLabel()
    }

    override fun onPause() {
        WristPipeDiagnosticLog.append(this, "LIFECYCLE_PAUSE", "page=$currentPage playing=$isPlaying pos=$playbackPositionMs")
        activityResumed = false
        connectionHandler.removeCallbacks(connectionMonitor)
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        if (!listenerRegistered) {
            Wearable.getMessageClient(this).addListener(messageListener)
                .addOnSuccessListener {
                    listenerRegistered = true
                    if (activityResumed && currentPage == 1 && menuVisible) refreshMenuBatteryStatus()
                    if (activityResumed) requestRemoteLibrary(showStatus = false, force = false)
                }
                .addOnFailureListener { error -> status = "Listener messaggi non disponibile: ${error.localizedMessage}" }
        }
        if (!channelCallbackRegistered) {
            Wearable.getChannelClient(this).registerChannelCallback(channelCallback)
                .addOnSuccessListener { channelCallbackRegistered = true }
                .addOnFailureListener { error -> status = "Listener trasferimento non disponibile: ${error.localizedMessage}" }
        }
    }

    override fun onStop() {
        WristPipeDiagnosticLog.append(this, "LIFECYCLE_STOP", "page=$currentPage playing=$isPlaying pos=$playbackPositionMs")
        val keepWearableCallbacks = isPlaying || pendingRemoteRequestId != null
        if (listenerRegistered && !keepWearableCallbacks) {
            Wearable.getMessageClient(this).removeListener(messageListener)
            listenerRegistered = false
        }
        if (channelCallbackRegistered && !keepWearableCallbacks) {
            Wearable.getChannelClient(this).unregisterChannelCallback(channelCallback)
            channelCallbackRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        touchDiagnosticAttachListeners.forEach { (view, listener) -> view.removeOnAttachStateChangeListener(listener) }
        touchDiagnosticLayoutListeners.forEach { (view, listener) -> view.removeOnLayoutChangeListener(listener) }
        touchDiagnosticAttachListeners.clear()
        touchDiagnosticLayoutListeners.clear()
        WristPipeDiagnosticLog.append(this, "LIFECYCLE_DESTROY", "changingConfig=${isChangingConfigurations} finishing=$isFinishing page=$currentPage playing=$isPlaying pos=$playbackPositionMs")
        if (screenStateReceiverRegistered) {
            try { unregisterReceiver(screenStateReceiver) } catch (_: Exception) { }
            screenStateReceiverRegistered = false
        }
        activityResumed = false
        connectionHandler.removeCallbacks(connectionMonitor)
        clearRemoteRequestTimeout()
        releasePlayer()
        executor.shutdown()
        backgroundExecutor.shutdownNow()
        super.onDestroy()
    }


    private fun remoteCacheFile(track: RemoteMusicTrack): File {
        val key = MessageDigest.getInstance("SHA-256")
            .digest(track.id.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val extension = File(track.name).extension.lowercase().takeIf { it in setOf("mp3", "m4a") } ?: "audio"
        return File(cacheDir, "wristpipe_remote_" + key + "." + extension)
    }

    private fun temporaryCacheEntries(): List<Pair<File, Long>> {
        return cacheDir.listFiles()?.asSequence()
            ?.filter { file ->
                file.isFile &&
                    file.name.startsWith("wristpipe_remote_") &&
                    !file.name.endsWith(".part") &&
                    !file.name.endsWith(".meta") &&
                    !file.name.endsWith(".completed") &&
                    file.extension.lowercase() in setOf("mp3", "m4a", "audio")
            }
            ?.map { file -> file to temporaryCacheCompletedAt(file) }
            ?.sortedByDescending { it.second }
            ?.toList()
            ?: emptyList()
    }

    private fun temporaryCacheFiles(): List<File> =
        temporaryCacheEntries().map { it.first }

    private fun cacheMetadataFile(file: File): File = File(file.parentFile, file.name + ".meta")

    private fun cacheCompletionTimestampFile(file: File): File = File(file.parentFile, file.name + ".completed")

    private fun temporaryCacheCompletedAt(file: File): Long {
        val recorded = try { cacheCompletionTimestampFile(file).readText(Charsets.UTF_8).trim().toLong() }
            catch (_: Exception) { 0L }
        return recorded.takeIf { it > 0L } ?: file.lastModified()
    }

    private fun formatCacheRemaining(file: File, now: Long = System.currentTimeMillis()): String {
        val completedAt = temporaryCacheCompletionTimes[file.absolutePath] ?: 0L
        val remainingMs = (TEMP_CACHE_TTL_MS - (now - completedAt)).coerceAtLeast(0L)
        val remainingMinutes = (remainingMs + 59_999L) / 60_000L
        if (remainingMinutes < 1L) return "meno di 1 min"
        val hours = remainingMinutes / 60L
        val minutes = remainingMinutes % 60L
        return if (hours > 0L) "${hours} h ${minutes} min" else "${minutes} min"
    }

    private fun readTemporaryCacheDisplayName(file: File): String {
        val metadata = cacheMetadataFile(file)
        val storedName = try { if (metadata.exists()) metadata.readText(Charsets.UTF_8).trim() else "" }
            catch (_: Exception) { "" }
        return storedName.takeIf { it.isNotBlank() } ?: file.name
            .removePrefix("wristpipe_remote_").substringBeforeLast('.').take(12)
            .let { "Audio temporaneo ($it)" }
    }

    private fun temporaryCacheDisplayName(file: File): String =
        temporaryCacheDisplayNames[file.absolutePath]
            ?: file.name.removePrefix("wristpipe_remote_").substringBeforeLast('.').take(12)
                .let { "Audio temporaneo ($it)" }

    private fun saveCacheFileToLibrary(source: File, trackName: String) {
        if (!source.exists()) {
            status = "Il file temporaneo non è più disponibile."
            refreshTemporaryCacheInfo()
            return
        }
        // Copying a large audio file can take long enough to block Compose input.
        // Keep file I/O off the UI thread and publish the result only when complete.
        backgroundExecutor.execute {
            try {
                require(source.exists()) { "Il file temporaneo non è più disponibile." }
                val library = File(filesDir, "music").apply { mkdirs() }
                val safeName = File(trackName).name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
                    .ifBlank { "audio.mp3" }
                var destination = File(library, safeName)
                if (destination.exists()) {
                    destination = File(library, System.currentTimeMillis().toString() + "_" + safeName)
                }
                source.copyTo(destination, overwrite = false)
                // Once saved offline, remove its temporary cache copy and metadata.
                try { source.delete() } catch (_: Exception) { }
                try { cacheMetadataFile(source).delete() } catch (_: Exception) { }
                try { cacheCompletionTimestampFile(source).delete() } catch (_: Exception) { }
                runOnUiThread {
                    if (remoteTempFile == source) remoteTempFile = null
                    refreshLibraryAsync()
                    refreshTemporaryCacheInfo()
                    status = "Brano salvato nella libreria Watch: ${destination.name}"
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status = "Salvataggio sul Watch non riuscito: ${error.localizedMessage}"
                }
            }
        }
    }

    private fun deleteTemporaryCacheFile(file: File) {
        if (pendingRemoteRequestId != null && file == remoteTempFile) {
            status = "Attendi il completamento della ricezione prima di eliminare questo file."
            return
        }
        if (file == remoteTempFile && (isPlaying || playerPrepared)) {
            releasePlayer()
            remoteTempFile = null
        }
        status = "Eliminazione file temporaneo…"
        try {
            backgroundExecutor.execute {
                val deleted = try { file.delete() } catch (_: Exception) { false }
                try { cacheMetadataFile(file).delete() } catch (_: Exception) { }
                try { cacheCompletionTimestampFile(file).delete() } catch (_: Exception) { }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    refreshTemporaryCacheInfo()
                    status = if (deleted) "File temporaneo eliminato." else "Non è stato possibile eliminare il file."
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            status = "Impossibile eliminare il file: applicazione in chiusura."
        }
    }

    private fun pruneExpiredTemporaryCache() {
        val now = System.currentTimeMillis()
        temporaryCacheFiles().forEach { file ->
            if ((file != remoteTempFile || !isPlaying) && now - temporaryCacheCompletedAt(file) > TEMP_CACHE_TTL_MS) {
                try { file.delete() } catch (_: Exception) { }
                try { cacheMetadataFile(file).delete() } catch (_: Exception) { }
                try { cacheCompletionTimestampFile(file).delete() } catch (_: Exception) { }
            }
        }
        refreshTemporaryCacheInfo()
    }

    private fun refreshTemporaryCacheInfo() {
        val requestId = ++cacheInfoRequestId
        try {
            backgroundExecutor.execute {
                val entries = temporaryCacheEntries()
                val files = entries.map { it.first }
                val completionTimes = entries.associate { it.first.absolutePath to it.second }
                val displayNames = files.associate {
                    it.absolutePath to readTemporaryCacheDisplayName(it)
                }
                val totalSize = files.sumOf { it.length() }
                runOnUiThread {
                    if (requestId != cacheInfoRequestId || isFinishing || isDestroyed) return@runOnUiThread
                    temporaryCacheFilesState = files
                    temporaryCacheCompletionTimes = completionTimes
                    temporaryCacheDisplayNames = displayNames
                    temporaryCacheSize = totalSize
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // The Activity is shutting down; a cache refresh is no longer needed.
        }
    }

    private fun clearTemporaryCache() {
        showClearCacheConfirmation = false
        if (pendingRemoteRequestId != null) {
            status = "Attendi la fine del trasferimento prima di svuotare la cache."
            return
        }
        val files = temporaryCacheFiles()
        val bytes = files.sumOf { it.length() }
        if (remotePlayingName != null) {
            releasePlayer()
            remoteTempFile = null
            remotePlayingName = null
            remotePlayingId = null
            remoteExpectedSize = 0L
            remoteReceivedBytes = 0L
            remoteProgressBytes = 0L
        }
        val deleted = files.count { file ->
            val removed = try { file.delete() } catch (_: Exception) { false }
            try { cacheMetadataFile(file).delete() } catch (_: Exception) { }
            try { cacheCompletionTimestampFile(file).delete() } catch (_: Exception) { }
            removed
        }
        refreshTemporaryCacheInfo()
        status = if (deleted == files.size) {
            "Cache svuotata: ${formatSize(bytes)} liberati."
        } else {
            "Eliminati ${deleted} di ${files.size} file temporanei."
        }
    }

    private fun shuffleJsonArray(source: JSONArray): JSONArray {
        val values = (0 until source.length()).mapNotNull { source.optJSONObject(it) }
            .shuffled()
        return JSONArray().also { result -> values.forEach { result.put(it) } }
    }

    private fun refreshSavedPlaylists() {
        savedPlaylists = try {
            val raw = getSharedPreferences(PLAYLIST_PREFS, MODE_PRIVATE).getString(PLAYLIST_KEY, "[]") ?: "[]"
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        } catch (_: Exception) { emptyList() }
    }

    private fun sendWatchPlaylists(nodeId: String) {
        val raw = getSharedPreferences(PLAYLIST_PREFS, MODE_PRIVATE).getString(PLAYLIST_KEY, "[]") ?: "[]"
        val deleted = JSONArray(getSharedPreferences(PLAYLIST_PREFS, MODE_PRIVATE).getString(PLAYLIST_DELETED_KEY, "[]") ?: "[]")
        val payload = JSONObject().put("version", 2).put("playlists", JSONArray(raw)).put("deletedIds", deleted)
            .toString().toByteArray(Charsets.UTF_8)
        Wearable.getMessageClient(this).sendMessage(nodeId, PLAYLIST_SYNC_PATH, payload)
    }

    private fun playlistRevision(item: JSONObject): Long =
        item.optLong("updatedAt", item.optLong("createdAt", 0L))

    private fun receivePlaylistSync(data: ByteArray) {
        try {
            val root = JSONObject(String(data, Charsets.UTF_8))
            val incoming = root.optJSONArray("playlists") ?: JSONArray()
            val prefs = getSharedPreferences(PLAYLIST_PREFS, MODE_PRIVATE)
            val incomingDeleted = root.optJSONArray("deletedIds") ?: JSONArray()
            val deleted = LinkedHashSet<String>()
            val storedDeleted = JSONArray(prefs.getString(PLAYLIST_DELETED_KEY, "[]") ?: "[]")
            for (i in 0 until storedDeleted.length()) storedDeleted.optString(i).takeIf { it.isNotBlank() }?.let { deleted.add(it) }
            for (i in 0 until incomingDeleted.length()) incomingDeleted.optString(i).takeIf { it.isNotBlank() }?.let { deleted.add(it) }
            val existing = JSONArray(prefs.getString(PLAYLIST_KEY, "[]") ?: "[]")
            val merged = LinkedHashMap<String, JSONObject>()
            for (i in 0 until existing.length()) existing.optJSONObject(i)?.let { if (it.optString("id") !in deleted) merged[it.optString("id")] = it }
            for (i in 0 until incoming.length()) incoming.optJSONObject(i)?.let { item ->
                val id = item.optString("id")
                if (id.isNotBlank() && id !in deleted) {
                    val previous = merged[id]
                    if (previous == null || playlistRevision(item) > playlistRevision(previous)) merged[id] = item
                }
            }
            val combined = JSONArray()
            merged.values.forEach { combined.put(it) }
            prefs.edit().putString(PLAYLIST_KEY, combined.toString()).putString(PLAYLIST_DELETED_KEY, JSONArray(deleted).toString()).apply()
            refreshSavedPlaylists()
            val reply = JSONObject().put("version", 2).put("playlists", combined).put("deletedIds", JSONArray(deleted))
                .toString().toByteArray(Charsets.UTF_8)
            Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
                nodes.firstOrNull()?.let { Wearable.getMessageClient(this).sendMessage(it.id, PLAYLIST_SYNC_PATH, reply) }
            }
            status = "Playlist sincronizzate dal telefono: ${incoming.length()} ricevute."
        } catch (error: Exception) {
            status = "Sincronizzazione playlist non valida: ${error.localizedMessage}"
        }
    }

    private fun deleteSavedPlaylist(playlist: JSONObject) {
        try {
            val targetId = playlist.optString("id")
            val prefs = getSharedPreferences(PLAYLIST_PREFS, MODE_PRIVATE)
            val stored = JSONArray(prefs.getString(PLAYLIST_KEY, "[]") ?: "[]")
            val remaining = JSONArray()
            for (i in 0 until stored.length()) {
                val item = stored.optJSONObject(i) ?: continue
                if (item.optString("id") != targetId) remaining.put(item)
            }
            val deleted = JSONArray(prefs.getString(PLAYLIST_DELETED_KEY, "[]") ?: "[]")
            val ids = LinkedHashSet<String>()
            for (i in 0 until deleted.length()) deleted.optString(i).takeIf { it.isNotBlank() }?.let { ids.add(it) }
            ids.add(targetId)
            prefs.edit().putString(PLAYLIST_KEY, remaining.toString()).putString(PLAYLIST_DELETED_KEY, JSONArray(ids).toString()).apply()
            refreshSavedPlaylists()
            val payload = JSONObject().put("version", 2).put("playlists", remaining).put("deletedIds", JSONArray(ids))
                .toString().toByteArray(Charsets.UTF_8)
            Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
                nodes.forEach { node -> Wearable.getMessageClient(this).sendMessage(node.id, PLAYLIST_SYNC_PATH, payload) }
            }
            playlistStatus = "Playlist eliminata e tombstone sincronizzato."
        } catch (error: Exception) {
            playlistStatus = "Eliminazione playlist fallita: ${error.localizedMessage}"
        }
    }

    private fun playSavedPlaylist(playlist: JSONObject) {
        try {
            val array = playlist.optJSONArray("tracks") ?: JSONArray()
            var queue = (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { item ->
                    PlaylistItem(item.optString("source"), item.optString("id"), item.optString("name"), item.optLong("size"))
                }
            }
            if (queue.isEmpty()) { status = "Questa playlist non contiene brani."; return }
            if (playlist.optString("mode", "linear") == "shuffle") queue = queue.shuffled()
            activePlaylistQueue = queue
            activePlaylistIndex = 0
            playlistStatus = "Riproduzione: ${playlist.optString("name", "Playlist")}" 
            navigateTo(1)
            playPlaylistItem(0)
        } catch (error: Exception) {
            status = "Impossibile aprire la playlist: ${error.localizedMessage}"
        }
    }

    private fun playPlaylistItem(index: Int, startPaused: Boolean = false) {
        val item = activePlaylistQueue.getOrNull(index) ?: return
        pauseOnNextPreparedPlayback = startPaused
        activePlaylistIndex = index
        activePlaybackSource = "playlist"
        activePhoneTrackId = item.id.takeIf { item.source == "phone" }
        if (item.source == "watch") {
            val local = tracks.firstOrNull { it.name == item.id || it.name == item.name }
            if (local == null) {
                status = "Brano non trovato sul Watch: ${item.name}"
                advancePlaylist()
            } else playTrack(local, fromPlaylist = true)
        } else {
            playRemoteTrack(RemoteMusicTrack(item.id, item.name, item.size), fromPlaylist = true)
        }
    }

    private fun advancePlaylist(step: Int = 1) {
        if (activePlaylistQueue.isEmpty()) return
        val next = activePlaylistIndex + step
        if (next !in activePlaylistQueue.indices) {
            activePlaylistQueue = emptyList()
            activePlaylistIndex = -1
            releasePlayer()
            status = "Playlist terminata."
        } else playPlaylistItem(next)
    }

    private fun playSelectedTracks() {
        val selected = mutableListOf<PlaylistItem>()
        tracks.forEach { track ->
            if (playlistSelection.contains("watch:" + track.name)) {
                selected.add(PlaylistItem("watch", track.name, track.name, track.size))
            }
        }
        remoteTracks.forEach { track ->
            if (playlistSelection.contains("phone:" + track.id)) {
                selected.add(PlaylistItem("phone", track.id, track.name, track.size))
            }
        }
        if (selected.isEmpty()) {
            playlistStatus = "Seleziona almeno un brano."
            return
        }
        activePlaylistQueue = if (shuffleEnabled) selected.shuffled() else selected
        activePlaylistIndex = 0
        playlistStatus = "Riproduzione di \${selected.size} brani selezionati."
        playPlaylistItem(0)
        navigateTo(1)
    }

    private fun beginEditSavedPlaylist(playlist: JSONObject) {
        editingPlaylistId = playlist.optString("id")
        playlistParentPage = 11
        playlistNameInput = playlist.optString("name", "")
        playlistShuffle = playlist.optString("mode", "linear") == "shuffle"
        val savedTracks = playlist.optJSONArray("tracks") ?: JSONArray()
        val restoredSelection = (0 until savedTracks.length()).mapNotNull { index ->
            val item = savedTracks.optJSONObject(index) ?: return@mapNotNull null
            val source = item.optString("source")
            val id = item.optString("id")
            if (source !in setOf("watch", "phone") || id.isBlank()) return@mapNotNull null
            val name = item.optString("name", id)
            val key = playlistSelectionKey(source, id)
            PlaylistSelectionEntry(key, source, id, name, item.optLong("size"))
        }
        playlistSelectionEntries = restoredSelection.associateBy { it.key }
        requestRemoteLibrary()
        playlistStatus = "Playlist caricata: modifica nome, ordine e brani."
        navigateTo(9)
    }

    private fun cancelPlaylistDraft() {
        clearPlaylistSelection()
        playlistNameInput = ""
        playlistShuffle = false
        editingPlaylistId = null
        navigateTo(playlistParentPage)
    }

    private fun moveSavedPlaylistTrack(playlistId: String, from: Int, to: Int): Boolean {
        try {
            val prefs = getSharedPreferences(PLAYLIST_PREFS, MODE_PRIVATE)
            val stored = JSONArray(prefs.getString(PLAYLIST_KEY, "[]") ?: "[]")
            val result = JSONArray()
            var changed = false
            for (i in 0 until stored.length()) {
                val playlist = stored.optJSONObject(i) ?: continue
                if (playlist.optString("id") != playlistId) { result.put(playlist); continue }
                val source = playlist.optJSONArray("tracks") ?: JSONArray()
                if (from in 0 until source.length() && to in 0 until source.length() && from != to) {
                    val ordered = (0 until source.length()).mapNotNull { source.optJSONObject(it) }.toMutableList()
                    val moved = ordered.removeAt(from)
                    ordered.add(to, moved)
                    val reordered = JSONArray()
                    ordered.forEach { reordered.put(it) }
                    playlist.put("tracks", reordered)
                    playlist.put("updatedAt", System.currentTimeMillis())
                    changed = true
                }
                result.put(playlist)
            }
            if (!changed) return false
            prefs.edit().putString(PLAYLIST_KEY, result.toString()).apply()
            refreshSavedPlaylists()
            val payload = JSONObject().put("version", 2).put("playlists", result)
                .put("deletedIds", JSONArray(prefs.getString(PLAYLIST_DELETED_KEY, "[]") ?: "[]"))
                .toString().toByteArray(Charsets.UTF_8)
            Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
                nodes.forEach { node -> Wearable.getMessageClient(this).sendMessage(node.id, PLAYLIST_SYNC_PATH, payload) }
            }
            return true
        } catch (error: Exception) {
            playlistStatus = "Riordino non riuscito: ${error.localizedMessage}"
            return false
        }
    }

    // Match filenames using exactly the same canonicalization used for Watch-local copies.
    // Transfers sanitize unsupported characters to underscores on the Watch; applying
    // that rule to both library names prevents one physical file from appearing distinct
    // merely because one source still exposes the original Unicode/special characters.
    private fun normalizedPlaylistName(name: String): String = canonicalLibraryName(name)

    private fun playlistSelectionKey(source: String, id: String): String = "$source:$id"

    private fun selectedPlaylistNames(excludingKey: String? = null): Set<String> =
        playlistSelectionEntries.values.asSequence()
            .filter { it.key != excludingKey }
            .map { normalizedPlaylistName(it.name) }
            .filter { it.isNotBlank() }
            .toSet()

    private fun clearPlaylistSelection() {
        playlistSelectionEntries = emptyMap()
    }

    // All selection attempts pass through this method, which re-checks names at the moment of selection.
    private fun setPlaylistTrackSelected(source: String, id: String, name: String, size: Long, selected: Boolean) {
        val key = playlistSelectionKey(source, id)
        if (selected) {
            val normalizedName = normalizedPlaylistName(name)
            val alreadySelected = selectedPlaylistNames(excludingKey = key).contains(normalizedName)
            if (alreadySelected) {
                playlistStatus = "Brano non aggiunto: esiste già un file con lo stesso nome nella playlist."
                return
            }
            val entry = PlaylistSelectionEntry(key, source, id, name, size)
            playlistSelectionEntries = playlistSelectionEntries + (key to entry)
        } else {
            playlistSelectionEntries = playlistSelectionEntries - key
        }
    }

    private fun createPlaylist() {
        val selected = mutableListOf<PlaylistItem>()
        tracks.forEach { track ->
            if (playlistSelection.contains("watch:" + track.name)) selected.add(PlaylistItem("watch", track.name, track.name, track.size))
        }
        remoteTracks.forEach { track ->
            if (playlistSelection.contains("phone:" + track.id)) selected.add(PlaylistItem("phone", track.id, track.name, track.size))
        }
        if (selected.isEmpty()) { playlistStatus = "Seleziona almeno un brano."; return }
        val duplicateNames = selected.groupBy { normalizedPlaylistName(it.name) }
            .filterValues { it.size > 1 }.keys
        if (duplicateNames.isNotEmpty()) {
            playlistStatus = "Playlist non salvata: rimuovi i brani con nomi duplicati."
            return
        }
        try {
            val prefs = getSharedPreferences(PLAYLIST_PREFS, MODE_PRIVATE)
            val existing = JSONArray(prefs.getString(PLAYLIST_KEY, "[]") ?: "[]")
            val entries = JSONArray()
            selected.forEach { item ->
                entries.put(JSONObject().put("source", item.source).put("id", item.id).put("name", item.name).put("size", item.size))
            }
            val playlistName = playlistNameInput.trim().ifBlank { "Playlist " + (existing.length() + 1) }
            val targetId = editingPlaylistId ?: java.util.UUID.randomUUID().toString()
            val updated = JSONObject().put("id", targetId).put("name", playlistName)
                .put("createdAt", System.currentTimeMillis()).put("updatedAt", System.currentTimeMillis())
                .put("mode", if (playlistShuffle) "shuffle" else "linear").put("tracks", entries)
            val result = JSONArray()
            var replaced = false
            for (i in 0 until existing.length()) {
                val item = existing.optJSONObject(i) ?: continue
                if (item.optString("id") == targetId) { result.put(updated); replaced = true } else result.put(item)
            }
            if (!replaced) result.put(updated)
            val oldDeleted = JSONArray(prefs.getString(PLAYLIST_DELETED_KEY, "[]") ?: "[]")
            val deletedIds = LinkedHashSet<String>()
            for (i in 0 until oldDeleted.length()) oldDeleted.optString(i).takeIf { it.isNotBlank() && it != targetId }?.let { deletedIds.add(it) }
            val deletedArray = JSONArray(deletedIds)
            val payload = JSONObject().put("version", 2).put("playlists", result).put("deletedIds", deletedArray)
            prefs.edit().putString(PLAYLIST_KEY, result.toString()).putString(PLAYLIST_DELETED_KEY, deletedArray.toString()).apply()
            refreshSavedPlaylists()
            clearPlaylistSelection()
            playlistNameInput = ""
            playlistShuffle = false
            editingPlaylistId = null
            if (currentPage == 9 || currentPage == 12) {
                navigateTo(playlistParentPage)
            }
            Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
                if (nodes.isNotEmpty()) nodes.forEach { node ->
                    Wearable.getMessageClient(this).sendMessage(node.id, PLAYLIST_SYNC_PATH,
                        payload.toString().toByteArray(Charsets.UTF_8))
                        .addOnSuccessListener { playlistStatus = "$playlistName salvata e sincronizzata con il telefono." }
                        .addOnFailureListener { error -> playlistStatus = "$playlistName salvata sul Watch; sincronizzazione fallita: ${error.localizedMessage}" }
                } else playlistStatus = "$playlistName salvata sul Watch. Telefono non collegato."
            }.addOnFailureListener { error -> playlistStatus = "$playlistName salvata sul Watch; telefono non raggiungibile: ${error.localizedMessage}" }
        } catch (error: Exception) {
            playlistStatus = "Errore nel salvataggio playlist: ${error.localizedMessage}"
        }
    }

    private fun requestRemoteLibrary(showStatus: Boolean = true, force: Boolean = true) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRemoteLibraryRequestAt < 8000L) return
        if (showStatus) status = "Richiedo libreria musicale del telefono…"
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
            if (nodes.isEmpty()) {
                if (showStatus) status = "Telefono non collegato. Verifica Wear OS e Bluetooth."
                return@addOnSuccessListener
            }
            lastRemoteLibraryRequestAt = System.currentTimeMillis()
            Wearable.getMessageClient(this).sendMessage(nodes.first().id, REMOTE_LIBRARY_REQUEST, byteArrayOf(1))
                .addOnSuccessListener {
                    if (showStatus) status = "Richiesta libreria inviata al telefono."
                }
                .addOnFailureListener { error ->
                    if (showStatus) status = "Richiesta libreria fallita: " + error.localizedMessage
                }
        }.addOnFailureListener { error ->
            if (showStatus) status = "Telefono non raggiungibile: " + error.localizedMessage
        }
    }

    private fun receiveRemoteLibrary(data: ByteArray) {
        try {
            val root = JSONObject(String(data, Charsets.UTF_8))
            val array = root.optJSONArray("tracks") ?: org.json.JSONArray()
            val found = LinkedHashMap<String, RemoteMusicTrack>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                val name = item.optString("name").trim()
                if (id.isBlank() || name.isBlank()) continue
                if (!found.containsKey(id)) found[id] = RemoteMusicTrack(id, name, item.optLong("size"))
            }
            runOnUiThread {
                remoteTracks = found.values.toList()
                getSharedPreferences("wristpipe_remote_library", MODE_PRIVATE).edit()
                    .putString("tracks", JSONObject().put("tracks", JSONArray().apply {
                        found.values.forEach { track ->
                            put(JSONObject().put("id", track.id).put("name", track.name).put("size", track.size))
                        }
                    }).toString()).apply()
                if (playAllPhoneAfterLibrary) {
                    playAllPhoneAfterLibrary = false
                    val queue = remoteTracks.map { PlaylistItem("phone", it.id, it.name, it.size) }
                    if (queue.isEmpty()) status = "Nessun brano disponibile sul telefono."
                    else {
                        shuffleEnabled = false
                        activePlaylistQueue = queue
                        activePlaylistIndex = 0
                        status = "Riproduzione di tutti i brani Phone (" + queue.size + ")."
                        navigateTo(1)
                        playPlaylistItem(0)
                    }
                }
                // Il conteggio viene mostrato nella schermata Musica telefono, non nel messaggio globale.
                if (returnToPlaylistAfterLibrary) {
                    returnToPlaylistAfterLibrary = false
                    navigateTo(4)
                }
            }
        } catch (error: Exception) {
            runOnUiThread { status = "Risposta libreria telefono non valida: " + error.localizedMessage }
        }
    }

    private fun canonicalLibraryName(name: String): String =
        File(name).name.trim()
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .lowercase(java.util.Locale.ROOT)

    private fun playRemoteTrack(track: RemoteMusicTrack, fromPlaylist: Boolean = false) {
        if (!fromPlaylist) {
            pauseOnNextPreparedPlayback = false
            activePlaylistQueue = emptyList()
            activePlaylistIndex = -1
            activePlaybackSource = "phone"
            activePhoneTrackId = track.id
        }
        // Prefer the Watch's permanent offline copy before consulting temporary cache or requesting transfer.
        val offlineName = canonicalLibraryName(track.name)
        val offlineMatch = tracks.firstOrNull { canonicalLibraryName(it.name) == offlineName }
        if (offlineMatch != null) {
            status = "Brano già salvato offline sul Watch. Riproduzione locale…"
            playTrack(offlineMatch, fromPlaylist = fromPlaylist, source = "phone")
            return
        }
        releasePlayer()
        ensurePlaybackServiceRunning()
        if (!requestAudioFocus()) { stopPlaybackService(); status = "Impossibile ottenere il controllo audio."; return }
        val cached = remoteCacheFile(track)
        remoteReconnectInProgress = false
        if (cached.exists() && cached.length() == track.size && track.size > 0L) {
            remotePlayingName = track.name
            remotePlayingId = track.id
            remoteExpectedSize = track.size
            remoteReceivedBytes = track.size
            remoteProgressBytes = track.size
            selectedTrack = null
            playingName = null
            pendingRemoteRequestId = null
            clearRemoteRequestTimeout()
            status = "Brano già in cache. Avvio immediato…"
            remoteTempFile = cached
            startRemoteTempPlayback(cached)
            return
        }
        val requestId = java.util.UUID.randomUUID().toString()
        remoteRetryCount = 0
        remoteReconnectInProgress = false
        remoteTransferFinalized = false
        remoteReceivedBytes = 0L
        remoteProgressBytes = 0L
        pendingRemoteRequestId = requestId
        scheduleRemoteRequestTimeout(requestId)
        remotePlayingName = track.name
        remotePlayingId = track.id
        remoteExpectedSize = track.size
        remoteReceivedBytes = 0L
        remoteProgressBytes = 0L
        selectedTrack = null
        playingName = null
        playerPrepared = false
        isPlaying = false
        status = "Richiedo audio dal telefono: " + track.name + "…"
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { nodes ->
            if (nodes.isEmpty()) { status = "Telefono non collegato."; return@addOnSuccessListener }
            val payload = JSONObject().put("id", track.id).put("requestId", requestId).toString().toByteArray(Charsets.UTF_8)
            Wearable.getMessageClient(this).sendMessage(nodes.first().id, REMOTE_PLAY_REQUEST, payload)
                .addOnSuccessListener { status = "Avvio trasferimento audio temporaneo…" }
                .addOnFailureListener { error ->
                    clearRemoteRequestTimeout()
                    pendingRemoteRequestId = null
                    remoteReconnectInProgress = false
                    status = "Richiesta audio fallita: " + error.localizedMessage
                }
        }.addOnFailureListener { error ->
            clearRemoteRequestTimeout()
            pendingRemoteRequestId = null
            remoteReconnectInProgress = false
            status = "Telefono non raggiungibile: " + error.localizedMessage
        }
    }

    private fun receiveRemotePlayReady(data: ByteArray) {
        try {
            val response = JSONObject(String(data, Charsets.UTF_8))
            if (response.optString("requestId") != pendingRemoteRequestId) return
            pendingRemoteRequestId?.let { scheduleRemoteRequestTimeout(it) }
            remoteExpectedSize = response.optLong("size", remoteExpectedSize)
            remoteReceivedBytes = response.optLong("offset", remoteReceivedBytes).coerceAtLeast(0L)
            remoteProgressBytes = remoteReceivedBytes
            remoteTrackDurationMs = response.optLong("durationMs", 0L)
                .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            if (remoteTrackDurationMs > 0) {
                playbackDurationMs = remoteTrackDurationMs
                playbackPositionMs = 0
            }
            status = "Ricezione audio: " + (if (remoteExpectedSize > 0) (remoteReceivedBytes * 100 / remoteExpectedSize).toInt() else 0) + "% · " + response.optString("name")
        } catch (_: Exception) { }
    }

    private fun receiveRemotePlayFailure(data: ByteArray) {
        try {
            val response = JSONObject(String(data, Charsets.UTF_8))
            if (response.optString("requestId") != pendingRemoteRequestId) return
            val message = response.optString("message", "errore dal telefono")
            if (response.optBoolean("retryable", true)) {
                scheduleRemoteRetry(response.optString("requestId"), message)
            } else {
                clearRemoteRequestTimeout()
                remoteTransferFinalized = false
                pendingRemoteRequestId = null
                remoteReconnectInProgress = false
                remoteExpectedSize = 0L
                status = "Download temporaneo non avviato: " + message
            }
        } catch (_: Exception) {
            status = "Il telefono ha segnalato un errore durante la richiesta audio."
        }
    }

    private fun scheduleRemoteRequestTimeout(requestId: String) {
        clearRemoteRequestTimeout()
        val timeout = Runnable {
            if (pendingRemoteRequestId == requestId) {
                scheduleRemoteRetry(requestId, "Il canale non ha risposto in tempo.")
            }
        }
        remoteRequestTimeout = timeout
        remoteRequestHandler.postDelayed(timeout, 20_000L)
    }

    private fun clearRemoteRequestTimeout() {
        remoteRequestTimeout?.let { remoteRequestHandler.removeCallbacks(it) }
        remoteRequestTimeout = null
    }

    private fun cancelRemoteRetry() {
        remoteRetryRunnable?.let { remoteRequestHandler.removeCallbacks(it) }
        remoteRetryRunnable = null
    }

    private fun cancelRemoteChannelWatchdog() {
        remoteChannelWatchdog?.let { remoteRequestHandler.removeCallbacks(it) }
        remoteChannelWatchdog = null
    }

    private fun scheduleRemoteChannelWatchdog(requestId: String, observedBytes: Long) {
        cancelRemoteChannelWatchdog()
        val watchdog = Runnable {
            if (pendingRemoteRequestId != requestId || activeRemoteChannel == null) return@Runnable
            if (remoteReceivedBytes <= observedBytes) {
                WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_STALLED",
                    "request=$requestId bytes=$remoteReceivedBytes observed=$observedBytes")
                val stale = activeRemoteChannel
                activeRemoteChannel = null
                try { stale?.let { Wearable.getChannelClient(this).close(it) } } catch (_: Exception) { }
                scheduleRemoteRetry(requestId, "Nessun dato ricevuto dal canale per 15 secondi.")
            } else {
                scheduleRemoteChannelWatchdog(requestId, remoteReceivedBytes)
            }
        }
        remoteChannelWatchdog = watchdog
        remoteRequestHandler.postDelayed(watchdog, 15_000L)
    }

    private fun scheduleRemoteRetry(requestId: String, reason: String) {
        if (pendingRemoteRequestId != requestId) return
        if (remoteRetryRunnable != null) return
        remoteReconnectInProgress = true
        if (remoteRetryCount >= 6) {
            clearRemoteRequestTimeout()
            progressiveAudioSource?.fail(java.io.IOException(reason))
            status = "Collegamento instabile: impossibile riprendere dopo 6 tentativi. Ricevuti " +
                formatSize(remoteReceivedBytes) + " di " + formatSize(remoteExpectedSize) + "."
            remoteTransferFinalized = false
            pendingRemoteRequestId = null
            remoteReconnectInProgress = false
            return
        }
        remoteRetryCount++
        val attempt = remoteRetryCount
        status = "Collegamento interrotto. Riprendo dal " +
            (if (remoteExpectedSize > 0) (remoteReceivedBytes * 100 / remoteExpectedSize).toInt() else 0) +
            "% (tentativo " + attempt + "/6)…"
        clearRemoteRequestTimeout()
        cancelRemoteChannelWatchdog()
        val staleChannel = activeRemoteChannel
        activeRemoteChannel = null
        try { staleChannel?.let { Wearable.getChannelClient(this).close(it) } } catch (_: Exception) { }
        val retry = Runnable {
            remoteRetryRunnable = null
            if (pendingRemoteRequestId != requestId) return@Runnable
            Wearable.getNodeClient(this).connectedNodes
                .addOnSuccessListener { nodes ->
                    if (pendingRemoteRequestId != requestId) return@addOnSuccessListener
                    if (nodes.isEmpty()) {
                        scheduleRemoteRetry(requestId, "Telefono temporaneamente non collegato.")
                        return@addOnSuccessListener
                    }
                    val payload = JSONObject()
                        .put("id", remotePlayingId)
                        .put("requestId", requestId)
                        .put("offset", remoteReceivedBytes)
                        .put("name", remotePlayingName)
                        .toString().toByteArray(Charsets.UTF_8)
                    Wearable.getMessageClient(this).sendMessage(nodes.first().id, REMOTE_PLAY_REQUEST, payload)
                        .addOnSuccessListener {
                            if (pendingRemoteRequestId == requestId) {
                                status = "Ricollegamento in corso dal byte " + remoteReceivedBytes + "…"
                                scheduleRemoteRequestTimeout(requestId)
                            }
                        }
                        .addOnFailureListener { error ->
                            scheduleRemoteRetry(requestId, error.localizedMessage ?: "Invio richiesta di ripresa fallito.")
                        }
                }
                .addOnFailureListener { error ->
                    scheduleRemoteRetry(requestId, error.localizedMessage ?: "Telefono non raggiungibile.")
                }
        }
        remoteRetryRunnable = retry
        remoteRequestHandler.postDelayed(retry, 1500L)
    }

    private fun receiveRemoteAudioChannel(channel: ChannelClient.Channel, requestId: String) {
        WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_RECEIVE_BEGIN", "request=$requestId expected=$remoteExpectedSize")
        var source: ProgressiveAudioDataSource? = null
        var temp: File? = null
        try {
            val channelInput = Tasks.await(Wearable.getChannelClient(this).getInputStream(channel))
            WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_INPUT_OPEN", "request=$requestId")
            val safeExtension = File(remotePlayingName ?: "audio.mp3").extension.lowercase()
                .takeIf { it in setOf("mp3", "m4a") } ?: "audio"
            val cacheKey = MessageDigest.getInstance("SHA-256")
                .digest((remotePlayingId ?: requestId).toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            temp = File(cacheDir, "wristpipe_remote_" + cacheKey + "." + safeExtension + ".part")
            if (progressiveAudioSource == null) {
                if (temp.exists()) temp.delete()
                lateinit var createdSource: ProgressiveAudioDataSource
                createdSource = ProgressiveAudioDataSource(temp, remoteExpectedSize) { waitingForData ->
                    runOnUiThread {
                        if (progressiveAudioSource === createdSource) {
                            sourceWaitingForData = waitingForData
                            refreshBufferingState()
                        }
                    }
                }
                source = createdSource
                val activeSource = createdSource
                runOnUiThread {
                    if (requestId == pendingRemoteRequestId) {
                        progressiveAudioSource = activeSource
                        status = "Buffer iniziale in caricamento…"
                        startRemoteStreamPlayback(activeSource)
                    } else {
                        activeSource.close()
                    }
                }
            } else {
                source = progressiveAudioSource
            }
            val activeSource = source ?: throw java.io.IOException("Sorgente audio non disponibile.")
            val offsetAtStart = activeSource.availableBytes()
            remoteReceivedBytes = offsetAtStart
            runOnUiThread {
                if (requestId == pendingRemoteRequestId) remoteProgressBytes = offsetAtStart
            }

            BufferedInputStream(channelInput, BUFFER_SIZE).use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                var lastReportedBytes = offsetAtStart
                var lastReportAt = SystemClock.elapsedRealtime()
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (requestId != pendingRemoteRequestId) throw java.io.IOException("Riproduzione annullata.")
                    activeSource.append(buffer, 0, count)
                    remoteReceivedBytes = activeSource.availableBytes()
                    scheduleRemoteChannelWatchdog(requestId, remoteReceivedBytes)
                    val now = SystemClock.elapsedRealtime()
                    if (remoteReceivedBytes - lastReportedBytes >= PROGRESS_UPDATE_BYTES ||
                        now - lastReportAt >= PROGRESS_UPDATE_MS) {
                        if (remoteReceivedBytes - lastReportedBytes >= 4L * 1024L * 1024L ||
                            now - lastReportAt >= 5_000L) {
                            WristPipeDiagnosticLog.append(this, "AUDIO_BYTES_RECEIVED",
                                "request=$requestId received=$remoteReceivedBytes expected=$remoteExpectedSize")
                            lastReportedBytes = remoteReceivedBytes
                            lastReportAt = now
                        }
                        val progress = remoteReceivedBytes
                        val total = remoteExpectedSize
                        runOnUiThread {
                            if (requestId == pendingRemoteRequestId) {
                                remoteProgressBytes = progress
                                val percent = if (total > 0) (progress * 100 / total).toInt().coerceIn(0, 100) else 0
                                status = "Riproduzione + ricezione: " + percent + "% · " +
                                    formatSize(progress) + " / " + formatSize(total)
                            }
                        }
                        lastReportedBytes = remoteReceivedBytes
                        lastReportAt = now
                    }
                }
            }
            val totalReceived = activeSource.availableBytes()
            require(remoteExpectedSize <= 0L || totalReceived == remoteExpectedSize) {
                "Canale chiuso a " + totalReceived + " di " + remoteExpectedSize + " byte."
            }
            activeSource.finish()
            WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_RECEIVE_COMPLETE",
                "request=$requestId received=${activeSource.availableBytes()} expected=$remoteExpectedSize")
            val finalCache = File(cacheDir, "wristpipe_remote_" + cacheKey + "." + safeExtension)
            if (finalCache.exists()) finalCache.delete()
            val partial = temp!!
            if (!partial.renameTo(finalCache)) {
                partial.copyTo(finalCache, overwrite = true)
                partial.delete()
            }
            runOnUiThread {
                if (requestId == pendingRemoteRequestId) {
                    clearRemoteRequestTimeout()
                    cancelRemoteRetry()
                    cancelRemoteChannelWatchdog()
                    activeRemoteChannel = null
                    remoteTempFile = finalCache
                    remoteProgressBytes = totalReceived
                    try { cacheMetadataFile(finalCache).writeText(remotePlayingName ?: "Audio temporaneo", Charsets.UTF_8) }
                    catch (_: Exception) { }
                    try { cacheCompletionTimestampFile(finalCache).writeText(System.currentTimeMillis().toString(), Charsets.UTF_8) }
                    catch (_: Exception) { }
                    remoteTransferFinalized = true
                    pendingRemoteRequestId = null
                    remoteReconnectInProgress = false
                    status = "Trasferimento completato. File disponibile nella Cache (24 ore)."
                    refreshTemporaryCacheInfo()
                }
            }
        } catch (error: Exception) {
            WristPipeDiagnosticLog.append(this, "AUDIO_CHANNEL_RECEIVE_ERROR",
                "request=$requestId error=${error.javaClass.simpleName} message=${error.localizedMessage ?: "none"} received=$remoteReceivedBytes")
            if (requestId == pendingRemoteRequestId) {
                scheduleRemoteRetry(requestId, error.localizedMessage ?: "Canale audio interrotto.")
            } else {
                temp?.let { try { it.delete() } catch (_: Exception) { } }
            }
        } finally {
            if (activeRemoteChannel === channel) {
                activeRemoteChannel = null
                cancelRemoteChannelWatchdog()
            }
            try { Wearable.getChannelClient(this).close(channel) } catch (_: Exception) { }
        }
    }

    private fun startRemoteStreamPlayback(source: ProgressiveAudioDataSource) {
        try {
            val player = MediaPlayer()
            mediaPlayer = player
            resetBufferingState()
            installBufferingListener(player)
            player.setAudioAttributes(mediaAudioAttributes)
            player.setWakeMode(applicationContext, android.os.PowerManager.PARTIAL_WAKE_LOCK)
            player.setDataSource(source)
            player.setOnPreparedListener { ready ->
                if (mediaPlayer === ready) {
                    playerPrepared = true
                    val preparedDuration = try { ready.duration.coerceAtLeast(0) } catch (_: Exception) { 0 }
                    playbackDurationMs = preparedDuration.takeIf { it > 0 } ?: remoteTrackDurationMs
                    playbackProgressFraction = 0f
                    updatePlaybackProgress(ready)
                    WristPipeDiagnosticLog.append(this, "MEDIAPLAYER_PREPARED",
                        "remote=true duration=$playbackDurationMs")
                    startPreparedPlayback(
                        ready,
                        "Riproduzione dal telefono · buffer progressivo attivo.",
                        "Buffer pronto. Attendo disponibilità audio."
                    )
                    updateVolumeLabel()
                }
            }
            player.setOnCompletionListener {
                if (mediaPlayer === player) {
                    if (activePlaylistQueue.isNotEmpty()) {
                        if (shuffleEnabled) playNext() else advancePlaylist()
                    } else if (activePlaybackSource == "phone") {
                        playNextPhoneTrackOrFinish()
                    } else if (shuffleEnabled) {
                        playNext()
                    } else {
                        releasePlayer()
                        status = "Riproduzione remota terminata."
                    }
                }
            }
            player.setOnErrorListener { failedPlayer, what, extra ->
                if (mediaPlayer === failedPlayer) {
                    val resumePosition = try { failedPlayer.currentPosition.coerceAtLeast(0) } catch (_: Exception) { playbackPositionMs }
                    WristPipeDiagnosticLog.append(this, "MEDIAPLAYER_ERROR", "remote=true what=$what extra=$extra pos=$resumePosition bytes=$remoteReceivedBytes")
                    playbackPositionMs = resumePosition
                    try { failedPlayer.release() } catch (_: Exception) { }
                    mediaPlayer = null
                    playerPrepared = false
                    isPlaying = false
                    if (pendingRemoteRequestId != null && progressiveAudioSource != null) {
                        status = "Lettore in recupero. Mantengo il buffer e riprovo il collegamento…"
                        scheduleRemoteRetry(pendingRemoteRequestId!!, "Il lettore remoto ha interrotto la lettura.")
                    } else {
                        status = "Errore lettore remoto ($what/$extra)."
                        releasePlayer()
                    }
                }
                true
            }
            player.prepareAsync()
        } catch (error: Exception) {
            status = "Impossibile avviare il flusso audio: \${error.localizedMessage}"
            releasePlayer()
        }
    }

    private fun startRemoteTempPlayback(file: File) {
        try {
            val player = MediaPlayer()
            mediaPlayer = player
            resetBufferingState()
            installBufferingListener(player)
            player.setAudioAttributes(mediaAudioAttributes)
            player.setWakeMode(applicationContext, android.os.PowerManager.PARTIAL_WAKE_LOCK)
            player.setDataSource(file.absolutePath)
            player.setOnPreparedListener { ready ->
                if (mediaPlayer === ready) {
                    playerPrepared = true
                    updatePlaybackProgress(ready)
                    startPreparedPlayback(ready, "Riproduzione dalla cache.")
                    updateVolumeLabel()
                }
            }
            player.setOnCompletionListener {
                if (mediaPlayer === player) {
                    if (activePlaylistQueue.isNotEmpty()) {
                        if (shuffleEnabled) playNext() else advancePlaylist()
                    } else if (activePlaybackSource == "phone") {
                        playNextPhoneTrackOrFinish()
                    } else if (shuffleEnabled) {
                        playNext()
                    } else {
                        releasePlayer()
                        status = "Riproduzione remota terminata."
                    }
                }
            }
            player.setOnErrorListener { _, what, extra ->
                status = "Errore lettore remoto ($what/$extra)."
                releasePlayer()
                true
            }
            player.prepareAsync()
        } catch (error: Exception) {
            status = "Impossibile riprodurre la cache: ${error.localizedMessage}"
            releasePlayer()
        }
    }


    @Composable
    private fun PlayerPagerScreen(
        isActive: Boolean,
        menuListState: LazyListState,
        onOpenWatchLibrary: () -> Unit,
        onOpenPhoneLibrary: () -> Unit,
        onOpenPlaylists: () -> Unit,
        onOpenCache: () -> Unit
    ) {
        val pagerState = rememberPagerState(pageCount = { 2 })
        val playerMenuScope = rememberCoroutineScope()
        val menuRotaryBehavior = RotaryScrollableDefaults.behavior(scrollableState = menuListState)
        var lastSettledPage by remember(pagerState) {
            mutableIntStateOf(pagerState.settledPage)
        }

        BackHandler(enabled = isActive) {
            if (pagerState.currentPage == 1) {
                playerMenuScope.launch { pagerState.animateScrollToPage(0) }
            } else {
                goBack()
            }
        }

        DisposableEffect(Unit) {
            WristPipeDiagnosticLog.append(this@MainActivity, "PLAYER_PAGER_COMPOSE_ENTER", "currentPage=$currentPage")
            onDispose {
                WristPipeDiagnosticLog.append(this@MainActivity, "PLAYER_PAGER_COMPOSE_EXIT", "currentPage=$currentPage")
            }
        }

        LaunchedEffect(pagerState, isActive) {
            if (!isActive) {
                menuVisible = false
                WristPipeDiagnosticLog.append(
                    this@MainActivity, "PLAYER_TAB_INACTIVE",
                    "pagerPage=${pagerState.settledPage} currentPage=$currentPage"
                )
                return@LaunchedEffect
            }

            WristPipeDiagnosticLog.append(
                this@MainActivity, "PLAYER_TAB_ACTIVE",
                "pagerPage=${pagerState.settledPage} currentPage=$currentPage"
            )
            snapshotFlow { pagerState.settledPage }.collect { settledPage ->
                val menuWasVisible = menuVisible
                menuVisible = settledPage == 1
                if (settledPage == 1 && !menuWasVisible && activityResumed && listenerRegistered) {
                    refreshMenuBatteryStatus()
                }
                if (settledPage != lastSettledPage) {
                    lastSettledPage = settledPage
                    WristPipeDiagnosticLog.append(
                        this@MainActivity,
                        "PLAYER_PAGER_SETTLED",
                        "page=$settledPage currentPage=$currentPage offset=${pagerState.currentPageOffsetFraction}"
                    )
                }
            }
        }

        // Gli stati del playback vengono osservati nel flusso, non nelle chiavi di
        // LaunchedEffect: il Pager non deve ricomporsi ad ogni aggiornamento del progresso.
        LaunchedEffect(pagerState, isActive) {
            snapshotFlow {
                Triple(
                    isActive && pagerState.settledPage == 0 && activityResumed && playerPrepared && isPlaying,
                    mediaPlayer,
                    playerPrepared
                )
            }.collectLatest { (shouldPoll, activePlayer, prepared) ->
                if (shouldPoll && activePlayer != null) {
                    while (isActive && pagerState.settledPage == 0 && activityResumed &&
                        playerPrepared && isPlaying && mediaPlayer === activePlayer
                    ) {
                        updatePlaybackProgress(activePlayer)
                        delay(250)
                    }
                } else if (!prepared) {
                    playbackPositionMs = 0
                    playbackDurationMs = 0
                    playbackProgressFraction = 0f
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            // Chiave stabile: il cambio di Tab non deve cancellare/riavviare
            // la coroutine di input del Pager. L'overlay delle schermate
            // secondarie lo esclude dall'hit-testing quando non è attivo.
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(
                            pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial
                        )
                        event.changes.forEach { change ->
                            traceComposePointer("PAGER", change)
                        }
                    }
                }
            },
            beyondViewportPageCount = 1,
            userScrollEnabled = true,
            flingBehavior = PagerScaffoldDefaults.snapWithSpringFlingBehavior(state = pagerState),
            rotaryScrollableBehavior = null
        ) { pagerPage ->
            when (pagerPage) {
                0 -> PlayerMainPage()
                1 -> ScreenScaffold(
                    scrollState = menuListState,
                    scrollIndicator = { ScrollIndicator(state = menuListState) }
                ) { scaffoldPadding ->
                    Box(
                        Modifier.fillMaxSize()
                            .requestFocusOnHierarchyActive()
                            .rotaryScrollable(
                                behavior = menuRotaryBehavior,
                                focusRequester = listRotaryFocusRequester
                            )
                    ) {
                        WatchHomeMenu(
                            scaffoldPadding = scaffoldPadding,
                            listState = menuListState,
                            watchTrackCount = tracks.size,
                            phoneTrackCount = remoteTracks.size,
                            playlistCount = savedPlaylists.size,
                            phoneConnected = phoneConnected,
                            watchBatteryPercent = watchBatteryPercent,
                            phoneBatteryPercent = phoneBatteryPercent,
                            onOpenWatchLibrary = onOpenWatchLibrary,
                            onOpenPhoneLibrary = onOpenPhoneLibrary,
                            onOpenPlaylists = onOpenPlaylists,
                            onOpenCache = onOpenCache
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun PlayerMainPage() {
                                Box(
                                                            Modifier.fillMaxSize()
                                                                                                        .requestFocusOnHierarchyActive()
                                                                .onRotaryScrollEvent { event ->
                                                                    if (event.verticalScrollPixels == 0f) return@onRotaryScrollEvent false
                                                                    val direction = if (event.verticalScrollPixels > 0f) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                                                                    audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
                                                                    updateVolumeLabel()
                                                                    true
                                                                }
                                                                .focusable()
                                ) {
                                                            Box(Modifier.fillMaxSize().background(Color.Black))
                                                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                                                val compactPlayer = maxHeight < 250.dp
                                                                val playerAvailableWidth = maxWidth
                                                                val sideInset = if (maxWidth < 220.dp) 23.dp else 27.dp
                                                                Column(
                                                                    modifier = Modifier.fillMaxSize().padding(
                                                                        start = sideInset, end = sideInset,
                                                                        top = if (compactPlayer) 2.dp else 5.dp,
                                                                        bottom = if (compactPlayer) 2.dp else 5.dp
                                                                    ),
                                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                                    verticalArrangement = Arrangement.SpaceBetween
                                                                ) {
                                                                    // Intestazione compatta: resta nella zona centrale sicura del display circolare.
                                                                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                                                        Text("WRISTPIPE", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                                                            color = Color(0xFF72DFFF), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                                                        Spacer(Modifier.height(2.dp))
                                                                        Text(selectedTrack?.name ?: remotePlayingName ?: "Scegli un brano",
                                                                            modifier = Modifier.fillMaxWidth().height(16.dp).basicMarquee(iterations = 2),
                                                                            fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                                                            overflow = TextOverflow.Clip, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                                            color = Color.White)
                                                                        Text(artistName ?: if (selectedTrack != null) (albumName ?: "Artista non indicato")
                                                                            else if (remotePlayingName != null) "Dal telefono · cache"
                                                                            else "La tua musica, sempre con te",
                                                                            modifier = Modifier.fillMaxWidth().height(14.dp),
                                                                            fontSize = 9.sp, color = Color(0xFFC1D9EE), maxLines = 1,
                                                                            overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                                                        val remoteTransferPending =
                                                                            remotePlayingName != null && pendingRemoteRequestId != null
                                                                        val showBufferingWave =
                                                                            (remoteTransferPending && (isPlaying || !playerPrepared)) ||
                                                                                (isPlaying && isBuffering)
                                                                        Row(
                                                                            modifier = Modifier.clip(CircleShape).clickable {
                                                                                openCache()
                                                                            }.padding(horizontal = 7.dp, vertical = 1.dp),
                                                                            verticalAlignment = Alignment.CenterVertically,
                                                                            horizontalArrangement = Arrangement.Center
                                                                        ) {
                                                                            if (showBufferingWave) {
                                                                                WearBufferingWave(
                                                                                    tint = if (remoteReconnectInProgress) Color(0xFFFFB45C) else Color(0xFF72DFFF),
                                                                                    modifier = Modifier.size(16.dp)
                                                                                )
                                                                            } else {
                                                                                val statusGlyph = when {
                                                                                    isPlaying -> "play"
                                                                                    playerPrepared -> "pause"
                                                                                    else -> "play"
                                                                                }
                                                                                WearOutlineIcon(statusGlyph, Color(0xFF72DFFF), Modifier.size(10.dp))
                                                                            }
                                                                            Spacer(Modifier.size(3.dp))
                                                                            PlaybackPercentLabel()
                                                                        }
                                                                    }
                                
                                                                    // Scorciatoie compatte: Phone, shuffle, reset (tap/doppio tap),
                                                                    // playlist e Watch. Phone/Watch riprendono lo stile della lente.
                                                                    Row(
                                                                        Modifier.fillMaxWidth().height(40.dp),
                                                                        verticalAlignment = Alignment.CenterVertically
                                                                    ) {
                                                                        Box(
                                                                            Modifier.weight(1f).fillMaxHeight()
                                                                                .clickable {
                                                                                    val clickStartedAt = SystemClock.elapsedRealtime()
                                                                                    WristPipeDiagnosticLog.append(
                                                                                        this@MainActivity,
                                                                                        "PLAYER_PHONE_CLICK_BEGIN",
                                                                                        "page=$currentPage playing=$isPlaying "
                                                                                    )
                                                                                    openMainTab(3)
                                                                                    WristPipeDiagnosticLog.append(
                                                                                        this@MainActivity,
                                                                                        "PLAYER_PHONE_TAB_OPENED",
                                                                                        "page=$currentPage elapsedMs=${SystemClock.elapsedRealtime() - clickStartedAt}"
                                                                                    )
                                                                                    requestRemoteLibrary(showStatus = false)
                                                                                    WristPipeDiagnosticLog.append(
                                                                                        this@MainActivity,
                                                                                        "PLAYER_PHONE_CLICK_END",
                                                                                        "page=$currentPage elapsedMs=${SystemClock.elapsedRealtime() - clickStartedAt}"
                                                                                    )
                                                                                },
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            WearOutlineIcon("smartphone", Color(0xFF72DFFF), Modifier.size(14.dp))
                                                                        }
                                                                        Box(
                                                                            Modifier.weight(1f).fillMaxHeight(),
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            Box(
                                                                                Modifier.size(40.dp)
                                                                                    .clickable { tracePlayerControlClick("SHUFFLE") { shuffleEnabled = !shuffleEnabled } },
                                                                                contentAlignment = Alignment.Center
                                                                            ) {
                                                                                Box(
                                                                                    Modifier.size(30.dp).clip(CircleShape)
                                                                                        .background(if (shuffleEnabled) Color(0xFF087FAE) else Color(0x553B6E9D)),
                                                                                    contentAlignment = Alignment.Center
                                                                                ) {
                                                                                    WearOutlineIcon("shuffle", if (shuffleEnabled) Color(0xFF72F0FF) else Color(0xFFB8D7EA), Modifier.size(17.dp))
                                                                                }
                                                                            }
                                                                        }
                                                                        Box(
                                                                            Modifier.weight(1f).fillMaxHeight(),
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            Box(
                                                                                Modifier.size(40.dp)
                                                                                    .combinedClickable(
                                                                                        enabled = playerPrepared,
                                                                                        onClick = { tracePlayerControlClick("RESTART") { restartCurrentTrack() } },
                                                                                        onDoubleClick = { tracePlayerControlClick("RESTART_DOUBLE") { restartPlaybackFromBeginning() } }
                                                                                    ),
                                                                                contentAlignment = Alignment.Center
                                                                            ) {
                                                                                Box(
                                                                                    Modifier.size(30.dp).clip(CircleShape)
                                                                                        .background(Color(0x553B6E9D)),
                                                                                    contentAlignment = Alignment.Center
                                                                                ) {
                                                                                    WearOutlineIcon(
                                                                                        "rotate-ccw",
                                                                                        if (playerPrepared) Color(0xFFB8D7EA) else Color(0x557A8FA3),
                                                                                        Modifier.size(17.dp)
                                                                                    )
                                                                                }
                                                                            }
                                                                        }
                                                                        Box(
                                                                            Modifier.weight(1f).fillMaxHeight(),
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            Box(
                                                                                Modifier.size(40.dp)
                                                                                    .clickable { tracePlayerControlClick("PLAYLIST") { openSavedPlaylists(); refreshLibraryAsync(); requestRemoteLibrary() } },
                                                                                contentAlignment = Alignment.Center
                                                                            ) {
                                                                                Box(
                                                                                    Modifier.size(30.dp).clip(CircleShape)
                                                                                        .background(Color(0x553B6E9D)),
                                                                                    contentAlignment = Alignment.Center
                                                                                ) {
                                                                                    WearOutlineIcon("list-music", Color(0xFF72E5FF), Modifier.size(17.dp))
                                                                                }
                                                                            }
                                                                        }
                                                                        Box(
                                                                            Modifier.weight(1f).fillMaxHeight()
                                                                                .clickable {
                                                                                    val clickStartedAt = SystemClock.elapsedRealtime()
                                                                                    WristPipeDiagnosticLog.append(
                                                                                        this@MainActivity,
                                                                                        "PLAYER_WATCH_CLICK_BEGIN",
                                                                                        "page=$currentPage playing=$isPlaying "
                                                                                    )
                                                                                    openMainTab(2)
                                                                                    WristPipeDiagnosticLog.append(
                                                                                        this@MainActivity,
                                                                                        "PLAYER_WATCH_TAB_OPENED",
                                                                                        "page=$currentPage elapsedMs=${SystemClock.elapsedRealtime() - clickStartedAt}"
                                                                                    )
                                                                                    refreshLibraryAsync()
                                                                                    WristPipeDiagnosticLog.append(
                                                                                        this@MainActivity,
                                                                                        "PLAYER_WATCH_CLICK_END",
                                                                                        "page=$currentPage elapsedMs=${SystemClock.elapsedRealtime() - clickStartedAt}"
                                                                                    )
                                                                                },
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            WearOutlineIcon("watch", Color(0xFF72DFFF), Modifier.size(14.dp))
                                                                        }
                                                                    }
                                
                                                                    // Il Play è ancorato al centro geometrico del display; precedente e successivo sono laterali.
                                                                    Box(Modifier.fillMaxWidth().height(72.dp)) {
                                                                        Box(Modifier.align(Alignment.CenterStart).padding(start = 8.dp)
                                                                            .size(40.dp).clip(CircleShape).background(Color(0x663B6E9D))
                                                                            .clickable(enabled = playerPrepared) { playPrevious() },
                                                                            contentAlignment = Alignment.Center) {
                                                                            WearOutlineIcon("skip-back", Color.White, Modifier.size(17.dp))
                                                                        }
                                                                        Box(Modifier.size(72.dp).align(Alignment.Center), contentAlignment = Alignment.Center) {
                                                                            Canvas(Modifier.fillMaxSize()) {
                                                                                val stroke = 3.dp.toPx()
                                                                                val inset = stroke / 2f + 1.dp.toPx()
                                                                                val arcSize = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
                                                                                val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                                                                                drawArc(Color(0x5537CFFF), -90f, 360f, false, topLeft, arcSize,
                                                                                    style = Stroke(width = 6.dp.toPx()))
                                                                                drawArc(Color(0xFF173B67), -90f, 360f, false, topLeft, arcSize,
                                                                                    style = Stroke(width = stroke))
                                                                                val progress = playbackProgressFraction
                                                                                if (progress > 0f) {
                                                                                    drawArc(Color(0x8835DFFF), -90f, progress * 360f, false, topLeft, arcSize,
                                                                                        style = Stroke(width = 6.dp.toPx()))
                                                                                    drawArc(brush = Brush.sweepGradient(listOf(Color(0xFF28C9FF), Color(0xFF8BF4FF), Color(0xFF28C9FF))),
                                                                                        startAngle = -90f, sweepAngle = progress * 360f, useCenter = false,
                                                                                        topLeft = topLeft, size = arcSize, style = Stroke(width = stroke))
                                                                                }
                                                                            }
                                                                            Box(Modifier.size(60.dp).clip(CircleShape)
                                                                                .background(Brush.linearGradient(listOf(Color(0xFF28C8F4), Color(0xFF38A8E8), Color(0xFF5C9BEA))))
                                                                                .clickable(enabled = playerPrepared) { toggleCurrentPlayback() },
                                                                                contentAlignment = Alignment.Center) {
                                                                                WearOutlineIcon(if (isPlaying) "pause" else "play", Color(0xFF061426), Modifier.size(26.dp))
                                                                            }
                                                                        }
                                                                        Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)
                                                                            .size(40.dp).clip(CircleShape).background(Color(0x663B6E9D))
                                                                            .clickable(enabled = if (remotePlayingName != null) remoteTracks.isNotEmpty() else tracks.isNotEmpty()) { playNext() },
                                                                            contentAlignment = Alignment.Center) {
                                                                            WearOutlineIcon("skip-forward", Color.White, Modifier.size(17.dp))
                                                                        }
                                                                    }
                                
                                                                    // Volume con pulsanti più piccoli e icone ridisegnate entro i propri limiti.
                                                                    Row(Modifier.fillMaxWidth().height(28.dp), horizontalArrangement = Arrangement.Center,
                                                                        verticalAlignment = Alignment.CenterVertically) {
                                                                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0x553B6E9D))
                                                                            .clickable { adjustVolume(-1) }, contentAlignment = Alignment.Center) {
                                                                            SpeakerVolumeIcon(increase = false)
                                                                        }
                                                                        Text("$volumePercent%", modifier = Modifier.padding(horizontal = 12.dp),
                                                                            fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFD8E9F8))
                                                                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0x553B6E9D))
                                                                            .clickable { adjustVolume(1) }, contentAlignment = Alignment.Center) {
                                                                            SpeakerVolumeIcon(increase = true)
                                                                        }
                                                                    }
                                
                                                                    // Mantiene la fascia inferiore originale, sostituendo i due indicatori con la lente.
                                                                    Row(
                                                                        modifier = Modifier.fillMaxWidth().height(12.dp),
                                                                        horizontalArrangement = Arrangement.Center,
                                                                        verticalAlignment = Alignment.CenterVertically
                                                                    ) {
                                                                        WearOutlineIcon("search", Color(0xFF72DFFF), Modifier.size(14.dp))
                                                                    }
                                                                }
                                                            }
                                                        }
                                
    }

    @Composable
    private fun PlaybackPercentLabel() {
        val percent = if (playbackDurationMs > 0) {
            (playbackProgressFraction * 100f).toInt().coerceIn(0, 100)
        } else null
        Text(
            percent?.let { "$it%" } ?: "—",
            fontSize = 9.sp,
            color = Color(0xFFB8D7EA),
            fontWeight = FontWeight.SemiBold
        )
    }

    private fun updatePlaybackProgress(player: MediaPlayer) {
        if (mediaPlayer !== player || !playerPrepared) return
        val playerDuration = try { player.duration.coerceAtLeast(0) } catch (_: Exception) { 0 }
        val fallbackDuration = if (remotePlayingName != null) remoteTrackDurationMs else playbackDurationMs
        val duration = playerDuration.takeIf { it > 0 }
            ?: fallbackDuration.takeIf { it > 0 }
            ?: playbackDurationMs
        val position = try { player.currentPosition.coerceAtLeast(0) } catch (_: Exception) { playbackPositionMs }
        val boundedPosition = if (duration > 0) position.coerceIn(0, duration) else position
        playbackPositionMs = boundedPosition
        if (duration > 0 && playbackDurationMs != duration) playbackDurationMs = duration
        val progress = if (duration > 0) {
            (boundedPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        } else 0f
        if (playbackProgressFraction != progress) playbackProgressFraction = progress
    }

    private fun updateVolumeLabel() {
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        volumePercent = (current * 100) / maximum
    }

    private fun applyVolumePercent(percent: Int) {
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (maximum * percent.coerceIn(0, 100) / 100f).roundToInt().coerceIn(0, maximum)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        updateVolumeLabel()
    }

    private fun adjustVolume(delta: Int) {
        val maximum = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (current + delta).coerceIn(0, maximum), 0)
        updateVolumeLabel()
    }

    private fun loadTrackMetadata(track: MusicTrack) {
        // Ogni caricamento riceve un token: i metadati di un brano precedente
        // non possono sovrascrivere quelli del brano selezionato più di recente.
        val requestId = ++metadataLoadSequence
        artistName = null
        albumName = null
        backgroundExecutor.execute {
            var retriever: MediaMetadataRetriever? = null
            var loadedArtist: String? = null
            var loadedAlbum: String? = null
            try {
                retriever = MediaMetadataRetriever()
                retriever.setDataSource(track.file.absolutePath)
                loadedArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.takeIf { it.isNotBlank() }
                loadedAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                loadedArtist = null
                loadedAlbum = null
            } finally {
                try { retriever?.release() } catch (_: Exception) { }
            }
            runOnUiThread {
                if (requestId == metadataLoadSequence &&
                    selectedTrack?.file?.absolutePath == track.file.absolutePath &&
                    !isFinishing && !isDestroyed) {
                    artistName = loadedArtist
                    albumName = loadedAlbum
                }
            }
        }
    }

    private fun logAndRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            WristPipeDiagnosticLog.append(this, "NOTIFICATION_PERMISSION_STATE", "required=false api=${Build.VERSION.SDK_INT}")
            return
        }

        val granted = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        val notificationsEnabled = NotificationManagerCompat.from(this).areNotificationsEnabled()
        WristPipeDiagnosticLog.append(
            this,
            "NOTIFICATION_PERMISSION_STATE",
            "required=true granted=$granted notificationsEnabled=$notificationsEnabled api=${Build.VERSION.SDK_INT}"
        )

        if (!granted) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun ensurePlaybackServiceRunning() {
        val intent = android.content.Intent(this, WatchPlaybackService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
        else startService(intent)
    }

    private fun stopPlaybackService() {
        try { stopService(android.content.Intent(this, WatchPlaybackService::class.java)) } catch (_: Exception) { }
    }

    private fun startPreparedPlayback(
        player: MediaPlayer,
        playingMessage: String,
        waitingMessage: String = "Audio in attesa della disponibilità del sistema."
    ) {
        if (mediaPlayer !== player) return
        if (pauseOnNextPreparedPlayback) {
            // Il player appena preparato è già all'inizio: non chiamare pause()
            // prima di start(), perché MediaPlayer non è ancora nello stato Started.
            pauseOnNextPreparedPlayback = false
            playbackPositionMs = 0
            playbackProgressFraction = 0f
            isPlaying = false
            resumeAfterFocusGain = false
            status = "Playlist riportata all'inizio. In pausa."
            updateVolumeLabel()
            return
        }
        ensurePlaybackServiceRunning()
        if (focusHeld) {
            try {
                player.start()
                isPlaying = true
                resumeAfterFocusGain = false
                status = playingMessage
            } catch (error: Exception) {
                isPlaying = false
                resumeAfterFocusGain = false
                status = "Impossibile avviare la riproduzione: ${error.localizedMessage ?: "errore"}"
            }
        } else {
            // Il brano è pronto, ma una chiamata o un'altra app sta usando l'audio.
            // Verrà avviato soltanto dopo il successivo AUDIOFOCUS_GAIN.
            resumeAfterFocusGain = true
            isPlaying = false
            status = waitingMessage
        }
    }

    private fun handleAudioFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                focusHeld = true
                if (ducked) {
                    mediaPlayer?.setVolume(1f, 1f)
                    ducked = false
                }
                // Se il focus torna prima che MediaPlayer termini la preparazione,
                // il flag resta attivo e startPreparedPlayback avvierà il brano appena pronto.
                if (resumeAfterFocusGain && playerPrepared) {
                    mediaPlayer?.let { startPreparedPlayback(it, "Riproduzione ripresa.") }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                resumeAfterFocusGain = isPlaying || (mediaPlayer != null && !playerPrepared)
                focusHeld = false
                try {
                    if (isPlaying) mediaPlayer?.let { active ->
                        active.pause()
                        updatePlaybackProgress(active)
                    }
                } catch (_: Exception) { }
                isPlaying = false
                ducked = false
                status = "Riproduzione sospesa per una chiamata o un audio prioritario."
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeAfterFocusGain = false
                focusHeld = false
                try {
                    mediaPlayer?.let { active ->
                        active.pause()
                        updatePlaybackProgress(active)
                    }
                } catch (_: Exception) { }
                isPlaying = false
                ducked = false
                status = "Audio interrotto da un'altra app."
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val result = audioManager.requestAudioFocus(audioFocusRequest)
        focusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        audioFocusRequested = focusHeld
        return focusHeld
    }

    // Aggiorna la libreria fuori dal thread UI, così il cambio scheda resta immediato.
    private fun refreshLibraryAsync(onComplete: (() -> Unit)? = null) {
        backgroundExecutor.execute {
            val library = File(filesDir, "music")
            if (!library.exists()) library.mkdirs()
            val loadedTracks = library.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in setOf("mp3", "m4a") }
                ?.map { MusicTrack(it) }
                ?.sortedBy { it.name.lowercase() }
                ?: emptyList()
            runOnUiThread {
                tracks = loadedTracks
                selectedTrack?.let { selected ->
                    selectedTrack = loadedTracks.firstOrNull { it.name == selected.name }
                    if (selectedTrack == null) pendingDelete = null
                }
                onComplete?.invoke()
            }
        }
    }

    private fun toggleCurrentPlayback() {
        val current = mediaPlayer ?: return
        if (!playerPrepared) return
        if (isPlaying) {
            current.pause()
            updatePlaybackProgress(current)
            isPlaying = false
            resumeAfterFocusGain = false
            status = "Riproduzione in pausa."
        } else if (requestAudioFocus()) {
            current.start()
            isPlaying = true
            status = "Riproduzione ripresa."
        } else {
            status = "Audio occupato da un\u0027altra applicazione."
        }
    }

    private fun restartPlaybackFromBeginning() {
        // Se è attiva una playlist salvata/mista, ne conserva l'ordine e torna al primo elemento.
        val source = activePlaybackSource
        val queue = when {
            activePlaylistQueue.isNotEmpty() -> activePlaylistQueue
            source == "phone" -> remoteTracks.map {
                PlaylistItem("phone", it.id, it.name, it.size)
            }
            source == "watch" -> {
                tracks.map { PlaylistItem("watch", it.name, it.name, it.size) }
            }
            else -> {
                restartCurrentTrack()
                return
            }
        }

        if (queue.isEmpty()) {
            status = if (source == "phone") {
                requestRemoteLibrary(showStatus = false)
                "Libreria Phone non disponibile. Richiedo l'elenco aggiornato."
            } else {
                "Nessun brano disponibile sul Watch."
            }
            return
        }

        shuffleEnabled = false
        activePlaylistQueue = queue
        activePlaylistIndex = 0
        status = when (source) {
            "phone" -> "Playlist Phone riportata all'inizio. In pausa."
            "watch" -> "Playlist Watch riportata all'inizio. In pausa."
            else -> "Playlist riportata all'inizio. In pausa."
        }
        playPlaylistItem(0, startPaused = true)
    }

    private fun restartCurrentTrack() {
        val current = mediaPlayer ?: return
        if (!playerPrepared) return
        try {
            if (isPlaying) current.pause()
            isPlaying = false
            resumeAfterFocusGain = false
            current.seekTo(0)
            playbackPositionMs = 0
            playbackProgressFraction = 0f
            status = "Brano riportato all'inizio. In pausa."
        } catch (error: Exception) {
            status = "Impossibile riportare il brano all'inizio: ${error.localizedMessage}"
        }
    }

    private fun togglePlayback(track: MusicTrack) {
        if (playingName == track.name && playerPrepared) {
            if (isPlaying) {
                mediaPlayer?.let { active ->
                    active.pause()
                    updatePlaybackProgress(active)
                }
                isPlaying = false
                resumeAfterFocusGain = false
                status = "Riproduzione in pausa."
            } else if (requestAudioFocus()) {
                mediaPlayer?.start()
                isPlaying = true
                status = "Riproduzione avviata."
            } else {
                status = "Audio occupato da un'altra applicazione."
            }
            return
        }
        playTrack(track)
    }

    private fun playTrack(track: MusicTrack, fromPlaylist: Boolean = false, source: String = "watch") {
        if (!fromPlaylist) {
            pauseOnNextPreparedPlayback = false
            activePlaylistQueue = emptyList()
            activePlaylistIndex = -1
            activePlaybackSource = source
            if (source != "phone") activePhoneTrackId = null
        }
        releasePlayer()
        if (!requestAudioFocus()) {
            status = "Impossibile ottenere il controllo audio."
            return
        }
        status = "Apertura di ${track.name}…"
        selectedTrack = track
        playingName = track.name
        artistName = null
        albumName = null
        loadTrackMetadata(track)
        playerPrepared = false
        isPlaying = false
        try {
            val created = MediaPlayer()
            mediaPlayer = created
            resetBufferingState()
            installBufferingListener(created)
            created.setAudioAttributes(mediaAudioAttributes)
            created.setWakeMode(applicationContext, android.os.PowerManager.PARTIAL_WAKE_LOCK)
            created.setDataSource(track.file.absolutePath)
            created.setOnPreparedListener { ready ->
                if (mediaPlayer === ready) {
                    playerPrepared = true
                    updatePlaybackProgress(ready)
                    startPreparedPlayback(ready, "Riproduzione avviata.")
                    updateVolumeLabel()
                }
            }
            created.setOnCompletionListener {
                if (mediaPlayer === created) {
                    if (activePlaylistQueue.isNotEmpty()) { if (shuffleEnabled) playNext() else advancePlaylist(); return@setOnCompletionListener }
                    if (activePlaybackSource == "phone") { playNextPhoneTrackOrFinish(); return@setOnCompletionListener }
                    if (libraryPlaybackMode == LibraryPlaybackMode.SINGLE) {
                        releasePlayer()
                        status = "Brano terminato."
                        return@setOnCompletionListener
                    }
                    if (shuffleEnabled) { playNext(); return@setOnCompletionListener }
                    val currentIndex = tracks.indexOfFirst { it.name == track.name }
                    val next = tracks.getOrNull(currentIndex + 1)
                        ?: if (libraryPlaybackMode == LibraryPlaybackMode.LOOP) tracks.firstOrNull() else null
                    if (next != null) {
                        playTrack(next)
                    } else {
                        releasePlayer()
                        status = "Playlist terminata."
                    }
                }
            }
            created.setOnErrorListener { _, what, extra ->
                status = "Errore lettore audio ($what/$extra)."
                releasePlayer()
                true
            }
            created.prepareAsync()
        } catch (error: Exception) {
            releasePlayer()
            status = "Impossibile riprodurre il brano: ${error.localizedMessage ?: "errore"}"
        }
    }

    private fun playNextPhoneTrackOrFinish() {
        if (libraryPlaybackMode == LibraryPlaybackMode.SINGLE) {
            releasePlayer()
            status = "Brano Phone terminato."
            return
        }
        val currentPhoneId = remotePlayingId ?: activePhoneTrackId
        val index = remoteTracks.indexOfFirst { it.id == currentPhoneId }
        val next = if (shuffleEnabled) {
            remoteTracks.filter { it.id != currentPhoneId }.randomOrNull()
        } else {
            if (index < 0) remoteTracks.firstOrNull() else remoteTracks.getOrNull(index + 1)
                ?: if (libraryPlaybackMode == LibraryPlaybackMode.LOOP) remoteTracks.firstOrNull() else null
        }
        if (next == null) {
            releasePlayer()
            status = "Riproduzione Phone terminata."
        } else {
            playRemoteTrack(next)
        }
    }

    private fun playNext() {
        if (activePlaylistQueue.isNotEmpty()) {
            if (shuffleEnabled) {
                val choices = activePlaylistQueue.indices.filter { it != activePlaylistIndex }
                if (choices.isNotEmpty()) playPlaylistItem(choices.random()) else advancePlaylist()
            } else advancePlaylist()
            return
        }
        if (activePlaybackSource == "phone") {
            val currentPhoneId = remotePlayingId ?: activePhoneTrackId
            val index = remoteTracks.indexOfFirst { it.id == currentPhoneId }
            val next = if (shuffleEnabled) remoteTracks.filter { it.id != currentPhoneId }.randomOrNull()
                else if (index < 0) remoteTracks.firstOrNull() else remoteTracks.getOrNull(index + 1)
            if (next == null) status = "Fine della libreria remota." else playRemoteTrack(next)
            return
        }
        val currentIndex = tracks.indexOfFirst { it.name == playingName }
        val next = if (shuffleEnabled) tracks.filter { it.name != playingName }.randomOrNull()
            else if (currentIndex < 0) tracks.firstOrNull() else tracks.getOrNull(currentIndex + 1)
        if (next == null) status = "Non ci sono altri brani." else playTrack(next)
    }

    private fun playPrevious() {
        if (activePlaylistQueue.isNotEmpty()) { advancePlaylist(-1); return }
        val current = mediaPlayer
        if (current != null && playerPrepared && current.currentPosition > 3000) {
            current.seekTo(0)
            return
        }
        if (activePlaybackSource == "phone") {
            val currentPhoneId = remotePlayingId ?: activePhoneTrackId
            val index = remoteTracks.indexOfFirst { it.id == currentPhoneId }
            val previous = if (index > 0) remoteTracks[index - 1] else null
            if (previous != null) playRemoteTrack(previous) else current?.seekTo(0)
            return
        }
        val currentIndex = tracks.indexOfFirst { it.name == playingName }
        val previous = if (currentIndex > 0) tracks[currentIndex - 1] else null
        if (previous != null) playTrack(previous) else current?.seekTo(0)
    }

    private fun resetPlayerFromMenu() {
        // Interrompe anche una ricezione audio in corso dal telefono: chiudere il
        // canale Wearable interrompe il trasferimento lato sorgente; l'ID invalida
        // inoltre callback, timeout e tentativi di riconnessione ancora pendenti.
        val canceledRequestId = pendingRemoteRequestId
        clearRemoteRequestTimeout()
        cancelRemoteRetry()
        cancelRemoteChannelWatchdog()
        val channelToClose = activeRemoteChannel
        activeRemoteChannel = null
        try {
            channelToClose?.let { Wearable.getChannelClient(this).close(it) }
        } catch (_: Exception) { }
        if (canceledRequestId != null) {
            try { progressiveAudioSource?.fail(java.io.IOException("Reset del lettore.")) } catch (_: Exception) { }
            try { progressiveAudioSource?.close() } catch (_: Exception) { }
            progressiveAudioSource = null
            pendingRemoteRequestId = null
        }

        releasePlayer()
        selectedTrack = null
        remoteTempFile = null // La cache fisica resta conservata; si azzera solo il riferimento attivo.
        remoteTransferFinalized = false
        remoteReconnectInProgress = false
        remoteRetryCount = 0
        remoteExpectedSize = 0L
        remoteReceivedBytes = 0L
        remoteProgressBytes = 0L
        remoteTrackDurationMs = 0
        activePlaylistQueue = emptyList()
        activePlaylistIndex = -1
        activePlaybackSource = "watch"
        activePhoneTrackId = null
        shuffleEnabled = false
        resetBufferingState()
        playbackPositionMs = 0
        playbackDurationMs = 0
        playbackProgressFraction = 0f
        status = "Lettore resettato. Pronto per un nuovo brano."
    }

    private fun releasePlayer() {
        WristPipeDiagnosticLog.append(this, "PLAYER_RELEASE",
            "page=$currentPage playing=$isPlaying prepared=$playerPrepared pos=$playbackPositionMs bytes=$remoteReceivedBytes")
        try { mediaPlayer?.release() } catch (_: Exception) { }
        mediaPlayer = null
        try { progressiveAudioSource?.close() } catch (_: Exception) { }
        progressiveAudioSource = null
        resetBufferingState()
        if (audioFocusRequested) {
            try { audioManager.abandonAudioFocusRequest(audioFocusRequest) } catch (_: Exception) { }
        }
        stopPlaybackService()
        audioFocusRequested = false
        focusHeld = false
        resumeAfterFocusGain = false
        ducked = false
        playingName = null
        remotePlayingName = null
        remotePlayingId = null
        remoteExpectedSize = 0L
        remoteReceivedBytes = 0L
        remoteProgressBytes = 0L
        remoteReconnectInProgress = false
        remoteTrackDurationMs = 0
        playbackPositionMs = 0
        playbackDurationMs = 0
        playbackProgressFraction = 0f
        artistName = null
        albumName = null
        playerPrepared = false
        isPlaying = false
    }

    private fun deleteTrack(track: MusicTrack) {
        if (playingName == track.name) releasePlayer()
        pendingDelete = null
        selectedTrack = null
        status = "Eliminazione di ${track.name}…"
        try {
            backgroundExecutor.execute {
                val deleted = try { track.file.delete() } catch (_: Exception) { false }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    refreshLibraryAsync()
                    status = if (deleted) "${track.name} eliminato dalla libreria." else "Non è stato possibile eliminare il file."
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            status = "Impossibile eliminare il brano: applicazione in chiusura."
        }
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(java.util.Locale.ITALY, "%.1f KB", bytes / 1024.0)
        else -> String.format(java.util.Locale.ITALY, "%.2f MB", bytes / (1024.0 * 1024.0))
    }

    private fun receiveOffer(event: MessageEvent) {
        val json = try { JSONObject(String(event.data, Charsets.UTF_8)) } catch (_: Exception) {
            status = "Richiesta di trasferimento non valida."
            return
        }
        val id = json.optString("id")
        val name = json.optString("name")
        val size = json.optLong("size", -1)
        val sha = json.optString("sha256")
        val safeName = File(name).name
        if (json.optInt("version") != 1 || id.isBlank() || safeName != name ||
            !(name.lowercase().endsWith(".mp3") || name.lowercase().endsWith(".m4a")) ||
            (json.optString("mime") != "audio/mpeg" && json.optString("mime") != "audio/mp4") ||
            size <= 0 || !sha.matches(Regex("[a-fA-F0-9]{64}"))) {
            status = "Richiesta rifiutata: metadati MP3 non validi."
            return
        }
        offer = IncomingOffer(id, safeName, size, sha.lowercase(), event.sourceNodeId)
        status = "Audio in arrivo. Conferma per iniziare il trasferimento."
    }

    private fun acceptOffer(incoming: IncomingOffer) {
        status = "Invio accettazione…"
        val response = JSONObject().put("id", incoming.id).put("accepted", true)
        Wearable.getMessageClient(this).sendMessage(
            incoming.sourceNodeId, ACCEPT_PATH, response.toString().toByteArray(Charsets.UTF_8)
        ).addOnSuccessListener {
            offer = incoming
            status = "Audio accettato. Attendo il canale dal telefono…"
        }.addOnFailureListener { error ->
            offer = incoming
            status = "Accettazione non inviata: ${error.localizedMessage}"
        }
    }

    private fun rejectOffer(incoming: IncomingOffer) {
        offer = null
        val response = JSONObject().put("id", incoming.id).put("accepted", false)
        Wearable.getMessageClient(this).sendMessage(
            incoming.sourceNodeId, ACCEPT_PATH, response.toString().toByteArray(Charsets.UTF_8)
        ).addOnSuccessListener { status = "Trasferimento rifiutato." }
            .addOnFailureListener { error -> status = "Rifiuto non inviato: ${error.localizedMessage}" }
    }

    private fun receiveChannel(channel: ChannelClient.Channel, incoming: IncomingOffer) {
        val client = Wearable.getChannelClient(this)
        val tempDir = File(filesDir, "incoming").apply { mkdirs() }
        val tempFile = File(tempDir, "${incoming.id}.part")
        try {
            val input = Tasks.await(client.getInputStream(channel))
            FileOutputStream(tempFile).use { output ->
                input.use { source ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            require(tempFile.length() == incoming.size) {
                "Dimensione non corrispondente: ${tempFile.length()} / ${incoming.size} byte."
            }
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(tempFile).use { inputFile ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val count = inputFile.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            require(actualSha == incoming.sha256) { "SHA-256 non corrispondente." }

            val library = File(filesDir, "music").apply { mkdirs() }
            val safeName = incoming.name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
            var destination = File(library, safeName)
            if (destination.exists()) destination = File(library, "${incoming.id}_$safeName")
            check(tempFile.renameTo(destination)) { "Impossibile spostare il file verificato nella libreria." }
            runOnUiThread {
                offer = null
                refreshLibraryAsync()
                status = "Trasferimento verificato! Salvato in Libreria: ${destination.name}\nSHA-256: $actualSha"
            }
        } catch (error: Exception) {
            tempFile.delete()
            runOnUiThread {
                status = "Trasferimento non completato: ${error.cause?.localizedMessage ?: error.localizedMessage}"
            }
        } finally {
            try { client.close(channel) } catch (_: Exception) { }
        }
    }
}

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

