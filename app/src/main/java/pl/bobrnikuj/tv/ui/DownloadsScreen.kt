package pl.bobrnikuj.tv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import pl.bobrnikuj.tv.BobrnikujApp
import pl.bobrnikuj.tv.R
import pl.bobrnikuj.tv.domain.DownloadStatus
import pl.bobrnikuj.tv.ui.components.formatBytes
import pl.bobrnikuj.tv.ui.theme.BobrAccent
import pl.bobrnikuj.tv.ui.theme.BobrError
import pl.bobrnikuj.tv.ui.theme.BobrFocus
import kotlinx.coroutines.launch

@Composable
fun DownloadsScreen(
    onPlay: (Long, String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as BobrnikujApp).container
    val items by container.downloadManager.items.collectAsState()
    val settings by container.settings.settings.collectAsState(initial = pl.bobrnikuj.tv.data.AppSettings())
    val scope = rememberCoroutineScope()

    val used = items.filter { it.status == DownloadStatus.DONE }.sumOf { it.sizeBytes }
    val total = pl.bobrnikuj.tv.download.StorageMath.freeBytes(container.downloadsDir) + used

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
                contentPadding = PaddingValues(horizontal = 48.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { it.fileId }) { item ->
                    Card(
                        onClick = {
                            when (item.status) {
                                DownloadStatus.DONE -> onPlay(item.fileId, item.name)
                                DownloadStatus.ERROR -> container.downloadManager.retry(item.fileId)
                                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED ->
                                    container.downloadManager.cancel(item.fileId)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(96.dp),
                        colors = CardDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                        border = CardDefaults.border(
                            focusedBorder = androidx.tv.material3.Border(
                                border = androidx.compose.foundation.BorderStroke(3.dp, BobrFocus),
                            ),
                        ),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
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
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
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
                                        .width(240.dp)
                                        .height(6.dp),
                                    color = BobrAccent,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }
                            Button(
                                onClick = {
                                    scope.launch { container.downloadManager.deleteLocal(item.fileId) }
                                },
                                modifier = Modifier.padding(start = 24.dp),
                            ) {
                                Text(stringResource(R.string.download_delete))
                            }
                        }
                    }
                }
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
