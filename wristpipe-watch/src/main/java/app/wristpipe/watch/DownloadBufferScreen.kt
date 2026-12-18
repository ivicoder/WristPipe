package app.wristpipe.watch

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Alignment
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
internal fun DownloadBufferScreen(
    listState: LazyListState,
    contentPadding: PaddingValues,
    expectedBytes: Long,
    receivedBytes: Long,
    formatSize: (Long) -> String
) {
    val progress = if (expectedBytes > 0L)
        (receivedBytes.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 1f)
    else 0f
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        item(key = "download-buffer-title", contentType = "header") {
            WearPageTitle("DOWNLOAD E BUFFERING")
        }
        item(key = "download-buffer-status", contentType = "status") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text("STATO ATTUALE", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary)
                    Canvas(Modifier.fillMaxWidth().height(5.dp)) {
                        drawRoundRect(Color(0xFF27334B), cornerRadius = CornerRadius(size.height / 2))
                        if (progress > 0f) drawRoundRect(
                            Color(0xFF65D7F2),
                            size = Size(size.width * progress, size.height),
                            cornerRadius = CornerRadius(size.height / 2)
                        )
                    }
                    if (expectedBytes > 0L) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WearOutlineIcon("download", MaterialTheme.colorScheme.primary, Modifier.size(14.dp))
                            Spacer(Modifier.size(5.dp))
                            Text(
                                "${(progress * 100).toInt()}% · ${formatSize(receivedBytes)} / ${formatSize(expectedBytes)}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
