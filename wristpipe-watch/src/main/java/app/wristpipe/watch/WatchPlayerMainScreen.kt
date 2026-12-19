package app.wristpipe.watch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text

@Composable
internal fun WatchPlayerMainScreen(
 selectedTrackName: String?, remotePlayingName: String?, artistName: String?, albumName: String?,
 isPlaying: Boolean, playerPrepared: Boolean, pendingRemoteRequestId: String?, isBuffering: Boolean,
 remoteReconnectInProgress: Boolean, playbackProgressFraction: Float, playbackDurationMs: Int,
 hasRemoteTracks: Boolean, hasWatchTracks: Boolean, shuffleEnabled: Boolean, volumePercent: Int,
 onOpenCache: () -> Unit, onOpenPhoneLibrary: () -> Unit, onToggleShuffle: () -> Unit,
 onRestartCurrent: () -> Unit, onRestartFromBeginning: () -> Unit, onOpenPlaylists: () -> Unit,
 onOpenWatchLibrary: () -> Unit, onPrevious: () -> Unit, onTogglePlayback: () -> Unit,
 onNext: () -> Unit, onAdjustVolume: (Int) -> Unit
) {
                                Box(
                                                            Modifier.fillMaxSize()
                                                                                                        .requestFocusOnHierarchyActive()
                                                                .onRotaryScrollEvent { event ->
                                                                    if (event.verticalScrollPixels == 0f) return@onRotaryScrollEvent false
                                                                    val direction = if (event.verticalScrollPixels > 0f) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                                                                    onAdjustVolume(if (event.verticalScrollPixels > 0f) 1 else -1)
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
                                                                        Text(selectedTrackName ?: remotePlayingName ?: "Scegli un brano",
                                                                            modifier = Modifier.fillMaxWidth().height(16.dp).basicMarquee(iterations = 2),
                                                                            fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                                                            overflow = TextOverflow.Clip, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                                            color = Color.White)
                                                                        Text(artistName ?: if (selectedTrackName != null) (albumName ?: "Artista non indicato")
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
                                                                                onOpenCache()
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
                                                                            PlayerProgressPercentLabel(playbackDurationMs, playbackProgressFraction)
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
                                                                                .clickable(onClick = onOpenPhoneLibrary),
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
                                                                                    .clickable(onClick = onToggleShuffle),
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
                                                                                        onClick = onRestartCurrent,
                                                                                        onDoubleClick = onRestartFromBeginning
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
                                                                                    .clickable(onClick = onOpenPlaylists),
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
                                                                                .clickable(onClick = onOpenWatchLibrary),
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            WearOutlineIcon("watch", Color(0xFF72DFFF), Modifier.size(14.dp))
                                                                        }
                                                                    }
                                
                                                                    // Il Play è ancorato al centro geometrico del display; precedente e successivo sono laterali.
                                                                    Box(Modifier.fillMaxWidth().height(72.dp)) {
                                                                        Box(Modifier.align(Alignment.CenterStart).padding(start = 8.dp)
                                                                            .size(40.dp).clip(CircleShape).background(Color(0x663B6E9D))
                                                                            .clickable(enabled = playerPrepared) { onPrevious() },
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
                                                                                .clickable(enabled = playerPrepared) { onTogglePlayback() },
                                                                                contentAlignment = Alignment.Center) {
                                                                                WearOutlineIcon(if (isPlaying) "pause" else "play", Color(0xFF061426), Modifier.size(26.dp))
                                                                            }
                                                                        }
                                                                        Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)
                                                                            .size(40.dp).clip(CircleShape).background(Color(0x663B6E9D))
                                                                            .clickable(enabled = if (remotePlayingName != null) hasRemoteTracks else hasWatchTracks) { onNext() },
                                                                            contentAlignment = Alignment.Center) {
                                                                            WearOutlineIcon("skip-forward", Color.White, Modifier.size(17.dp))
                                                                        }
                                                                    }
                                
                                                                    // Volume con pulsanti più piccoli e icone ridisegnate entro i propri limiti.
                                                                    Row(Modifier.fillMaxWidth().height(28.dp), horizontalArrangement = Arrangement.Center,
                                                                        verticalAlignment = Alignment.CenterVertically) {
                                                                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0x553B6E9D))
                                                                            .clickable { onAdjustVolume(-1) }, contentAlignment = Alignment.Center) {
                                                                            SpeakerVolumeIcon(increase = false)
                                                                        }
                                                                        Text("$volumePercent%", modifier = Modifier.padding(horizontal = 12.dp),
                                                                            fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFD8E9F8))
                                                                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0x553B6E9D))
                                                                            .clickable { onAdjustVolume(1) }, contentAlignment = Alignment.Center) {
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
private fun PlayerProgressPercentLabel(durationMs: Int, progressFraction: Float) {
 val percent = if (durationMs > 0) (progressFraction * 100f).toInt().coerceIn(0, 100) else null
 Text(percent?.let { "$it%" } ?: "—", fontSize = 9.sp, color = Color(0xFFB8D7EA), fontWeight = FontWeight.SemiBold)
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
