package app.wristpipe.watch

import java.io.File
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * Cache UI only. File operations, expiration metadata and confirmation state
 * remain owned by the activity layer and are passed in as values/callbacks.
 */
@Composable
internal fun CacheScreen(
    listState: LazyListState,
    contentPadding: PaddingValues,
    files: List<File>,
    totalSizeLabel: String,
    transferName: String?,
    transferFinalized: Boolean,
    expectedBytes: Long,
    receivedBytes: Long,
    selectedFile: File?,
    displayName: (File) -> String,
    remainingTime: (File) -> String,
    sizeLabel: (Long) -> String,
    onToggleFile: (File) -> Unit,
    onSaveFile: (File) -> Unit,
    onDeleteFile: (File) -> Unit,
    onClearCache: () -> Unit
) {
    val transferInProgress = transferName != null && !transferFinalized && expectedBytes > 0L
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        item(key = "cache-header", contentType = "header") {
            Box(Modifier.fillMaxWidth()) {
                WearPageTitle("CACHE", "Scadenza automatica: 24 ore")
            }
        }
        if (transferInProgress) {
            item(key = "cache-transfer", contentType = "transfer") {
                val received = receivedBytes.coerceIn(0L, expectedBytes)
                val progress = (received.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 1f)
                val percent = (progress * 100f).toInt().coerceIn(0, 100)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WearOutlineIcon("download", MaterialTheme.colorScheme.primary, Modifier.size(16.dp))
                            Text(
                                "TRASFERIMENTO IN CORSO",
                                modifier = Modifier.padding(start = 6.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            transferName ?: "Audio dal Phone",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("$percent%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${sizeLabel(received)} / ${sizeLabel(expectedBytes)}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Color(0x553B6E9D))) {
                            Box(
                                Modifier.fillMaxWidth(progress).height(7.dp).clip(CircleShape)
                                    .background(Color(0xFF38C8F4))
                            )
                        }
                    }
                }
            }
        }
        item(key = "cache-total-size", contentType = "summary") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WearOutlineIcon("hard-drive", MaterialTheme.colorScheme.primary, Modifier.size(17.dp))
                Text(
                    totalSizeLabel,
                    modifier = Modifier.padding(start = 7.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        if (files.isEmpty() && !transferInProgress) {
            item(key = "cache-empty", contentType = "empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        WearOutlineIcon("clock", MaterialTheme.colorScheme.primary, Modifier.size(26.dp))
                        Text("Cache vuota", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "I brani riprodotti dal telefono compariranno qui.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(files, key = { it.name }, contentType = { "cache-file" }) { file ->
                val selected = selectedFile == file
                Card(onClick = { onToggleFile(file) }, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(7.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(displayName(file), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${sizeLabel(file.length())} · scadenza tra ${remainingTime(file)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (selected) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF176B58))
                                        .clickable { onSaveFile(file) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("↓", fontSize = 21.sp, color = Color.White)
                                }
                                Spacer(Modifier.size(10.dp))
                                Box(
                                    Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF9D3548))
                                        .clickable { onDeleteFile(file) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("♲", fontSize = 19.sp, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
        item(key = "cache-clear", contentType = "action") {
            Card(onClick = onClearCache, modifier = Modifier.fillMaxWidth()) {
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
}
