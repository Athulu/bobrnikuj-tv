package pl.bobrnikuj.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import pl.bobrnikuj.tv.BobrnikujApp
import pl.bobrnikuj.tv.R
import pl.bobrnikuj.tv.domain.DownloadRequest
import pl.bobrnikuj.tv.domain.DownloadStatus
import pl.bobrnikuj.tv.ui.components.formatBytes
import pl.bobrnikuj.tv.ui.theme.BobrAccent
import pl.bobrnikuj.tv.ui.theme.BobrError
import pl.bobrnikuj.tv.ui.theme.BobrFocus
import pl.bobrnikuj.tv.ui.theme.BobrSurface
import pl.bobrnikuj.tv.ui.theme.BobrSurfaceHigh
import kotlinx.coroutines.launch

data class StorageDialogRequest(
    val request: DownloadRequest,
    val deficitBytes: Long,
)

object PendingStorageDialog {
    val value = mutableStateOf<StorageDialogRequest?>(null)
}

/**
 * Full-screen overlay shown when the free space is insufficient. Lets the user
 * pick downloaded files to delete; the pending download starts automatically
 * after enough space is freed.
 */
@Composable
fun StorageDialogHost() {
    val pending by PendingStorageDialog.value
    val container = (LocalContext.current.applicationContext as BobrnikujApp).container
    val downloads by container.downloadManager.items.collectAsState()
    val selected = remember { mutableStateMapOf<Long, Boolean>() }
    var confirmed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val request = pending ?: return

    val candidates = downloads.filter { it.status == DownloadStatus.DONE }
    val selectedBytes = candidates.filter { selected[it.fileId] == true }.sumOf { it.sizeBytes }
    val missing = (request.deficitBytes - selectedBytes).coerceAtLeast(0L)
    val needed = request.request.sizeBytes

    fun confirm() {
        if (confirmed) return
        confirmed = true
        scope.launch {
            candidates.filter { selected[it.fileId] == true }
                .forEach { container.downloadManager.deleteLocal(it.fileId) }
            container.downloadManager.enqueue(request.request)
            selected.clear()
            PendingStorageDialog.value.value = null
            confirmed = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE617110D)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(48.dp),
        ) {
            Text(
                text = stringResource(R.string.storage_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.storage_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(
                modifier = Modifier.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Text(
                    text = stringResource(R.string.storage_needed, formatBytes(needed)),
                    color = BobrFocus,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.storage_to_free, formatBytes(selectedBytes)),
                    color = BobrAccent,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.storage_missing, formatBytes(missing)),
                    color = if (missing > 0) BobrError else BobrAccent,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (candidates.isEmpty()) {
                Text(
                    text = stringResource(R.string.storage_nothing_to_free),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(candidates, key = { it.fileId }) { item ->
                    val isSelected = selected[item.fileId] == true
                    Card(
                        onClick = { selected[item.fileId] = !isSelected },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        colors = CardDefaults.colors(
                            containerColor = if (isSelected) BobrSurfaceHigh else BobrSurface,
                            focusedContainerColor = BobrSurfaceHigh,
                        ),
                        border = CardDefaults.border(
                            focusedBorder = androidx.tv.material3.Border(
                                border = androidx.compose.foundation.BorderStroke(3.dp, BobrFocus),
                            ),
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (isSelected) "▣" else "▢",
                                color = if (isSelected) BobrAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.storage_size_of_file,
                                        formatBytes(item.sizeBytes),
                                        item.downloadedAt?.let { java.text.DateFormat.getDateInstance().format(java.util.Date(it)) } ?: "—",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = formatBytes(item.sizeBytes),
                                color = BobrAccent,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Button(
                    onClick = { confirm() },
                    enabled = missing <= 0,
                    modifier = Modifier.width(320.dp),
                ) {
                    Text(stringResource(R.string.storage_confirm))
                }
                Button(
                    onClick = {
                        selected.clear()
                        PendingStorageDialog.value.value = null
                    },
                    modifier = Modifier.width(180.dp),
                ) {
                    Text(stringResource(R.string.storage_keep))
                }
            }
        }
    }
}
