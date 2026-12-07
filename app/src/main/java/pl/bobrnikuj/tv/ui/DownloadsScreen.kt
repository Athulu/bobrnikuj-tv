package pl.bobrnikuj.tv.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import pl.bobrnikuj.tv.BobrnikujApp
import pl.bobrnikuj.tv.R
import pl.bobrnikuj.tv.domain.DownloadItem
import pl.bobrnikuj.tv.domain.DownloadStatus
import pl.bobrnikuj.tv.ui.components.formatBytes
import pl.bobrnikuj.tv.ui.theme.BobrAccent
import pl.bobrnikuj.tv.ui.theme.BobrError
import pl.bobrnikuj.tv.ui.theme.BobrFocus
import pl.bobrnikuj.tv.ui.theme.BobrSurfaceHigh
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DownloadsScreen(
    onPlay: (Long, String) -> Unit,
    onEdgeLeft: () -> Unit,
    onEdgeRight: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as BobrnikujApp).container
    val items by container.downloadManager.items.collectAsState()
    val settings by container.settings.settings.collectAsState(initial = pl.bobrnikuj.tv.data.AppSettings())
    val scope = rememberCoroutineScope()

    val used = items.filter { it.status == DownloadStatus.DONE }.sumOf { it.sizeBytes }
    val total = pl.bobrnikuj.tv.download.StorageMath.freeBytes(container.downloadsDir) + used
    val focusRequesters = remember(items) { items.associate { it.fileId to FocusRequester() } }
    var initialFocusApplied by remember { mutableStateOf(false) }

    // Returning from the player lands on the exact row that was playing;
    // entering the tab otherwise starts on the first row.
    LaunchedEffect(items) {
        if (initialFocusApplied || items.isEmpty()) return@LaunchedEffect
        initialFocusApplied = true
        val pending = container.lastPlayedDownloadId
            ?.takeIf { id -> items.any { it.fileId == id } }
        val index = if (pending != null) items.indexOfFirst { it.fileId == pending } else 0
        if (index in items.indices) {
            delay(80)
            runCatching { focusRequesters[items[index].fileId]?.requestFocus() }
        }
        container.lastPlayedDownloadId = null
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 48.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.storage_used, formatBytes(used)),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.storage_free, formatBytes(pl.bobrnikuj.tv.download.StorageMath.freeBytes(container.downloadsDir))),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (total > 0) {
            LinearProgressIndicator(
                progress = { if (total > 0) used.toFloat() / total else 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .padding(horizontal = 48.dp),
                color = BobrAccent,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }
        Text(
            text = stringResource(R.string.download_expired_info, settings.retentionDays),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 48.dp, vertical = 4.dp),
        )
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.downloads_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { it.fileId }) { item ->
                    DownloadRow(
                        item = item,
                        onEdgeLeft = onEdgeLeft,
                        onEdgeRight = onEdgeRight,
                        modifier = Modifier
                            .focusRequester(focusRequesters.getValue(item.fileId)),
                        onOpen = {
                            when (item.status) {
                                DownloadStatus.DONE -> onPlay(item.fileId, item.name)
                                DownloadStatus.ERROR -> container.downloadManager.retry(item.fileId)
                                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED ->
                                    container.downloadManager.cancel(item.fileId)
                            }
                        },
                        onDelete = {
                            when (item.status) {
                                DownloadStatus.DONE, DownloadStatus.ERROR ->
                                    scope.launch { container.downloadManager.deleteLocal(item.fileId) }
                                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED ->
                                    container.downloadManager.cancel(item.fileId)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadItem,
    onEdgeLeft: () -> Unit,
    onEdgeRight: () -> Unit,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Card(
            onClick = onOpen,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        event.key == Key.DirectionLeft
                    ) {
                        onEdgeLeft()
                        true
                    } else false
                },
            shape = CardDefaults.shape(shape = RoundedCornerShape(12.dp)),
            scale = CardDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 0.98f),
            colors = CardDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = BobrSurfaceHigh,
            ),
            border = CardDefaults.border(
                focusedBorder = androidx.tv.material3.Border(
                    border = androidx.compose.foundation.BorderStroke(2.dp, BobrFocus),
                ),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = statusLine(item),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.status == DownloadStatus.DOWNLOADING ||
                    item.status == DownloadStatus.QUEUED
                ) {
                    LinearProgressIndicator(
                        progress = {
                            if (item.sizeBytes > 0) {
                                item.progressBytes.toFloat() / item.sizeBytes
                            } else 0f
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .height(4.dp),
                        color = BobrAccent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
        }
        Card(
            onClick = onDelete,
            modifier = Modifier
                .size(84.dp)
                .fillMaxHeight()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        event.key == Key.DirectionRight
                    ) {
                        onEdgeRight()
                        true
                    } else false
                },
            shape = CardDefaults.shape(shape = RoundedCornerShape(12.dp)),
            scale = CardDefaults.scale(scale = 1f, focusedScale = 1f, pressedScale = 0.98f),
            colors = CardDefaults.colors(
                containerColor = Color(0xFF7A2A22),
                contentColor = Color.White,
                focusedContainerColor = Color(0xFFE05A4B),
                focusedContentColor = Color.White,
                pressedContainerColor = Color(0xFFE05A4B),
                pressedContentColor = Color.White,
            ),
            border = CardDefaults.border(
                focusedBorder = androidx.tv.material3.Border(
                    border = androidx.compose.foundation.BorderStroke(2.dp, BobrFocus),
                ),
            ),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.download_delete),
                    modifier = Modifier.size(26.dp),
                    colorFilter = ColorFilter.tint(Color.White),
                )
            }
        }
    }
}

@Composable
private fun statusLine(item: pl.bobrnikuj.tv.domain.DownloadItem): String {
    val context = LocalContext.current
    return when (item.status) {
        DownloadStatus.DONE -> {
            val date = item.downloadedAt?.let {
                java.text.DateFormat.getDateInstance().format(java.util.Date(it))
            } ?: "—"
            "${context.getString(R.string.download_done)} · ${formatBytes(item.sizeBytes)} · $date"
        }
        DownloadStatus.DOWNLOADING ->
            "${context.getString(R.string.download_downloading)} · ${formatBytes(item.progressBytes)} / ${formatBytes(item.sizeBytes)}"
        DownloadStatus.QUEUED -> context.getString(R.string.download_queued)
        DownloadStatus.ERROR -> "${context.getString(R.string.download_error)} · ${item.error ?: ""}"
    }
}
