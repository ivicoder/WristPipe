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

@Composable
internal fun WearPageTitle(title: String, subtitle: String? = null) {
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
internal fun IconChoiceDialog(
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
internal fun WearOutlineIcon(name: String, tint: Color, modifier: Modifier = Modifier, animated: Boolean = false) {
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
internal fun WearIconBadge(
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
internal fun WearPhoneConnectionIcon(connected: Boolean) {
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

