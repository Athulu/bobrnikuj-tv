package pl.bobrnikuj.tv.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonColors
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import kotlinx.coroutines.launch
import pl.bobrnikuj.tv.BobrnikujApp
import pl.bobrnikuj.tv.R
import pl.bobrnikuj.tv.SessionState
import pl.bobrnikuj.tv.data.AppLanguage
import pl.bobrnikuj.tv.data.AppSettings
import pl.bobrnikuj.tv.data.AudioLanguage
import pl.bobrnikuj.tv.download.CleanupWorker
import pl.bobrnikuj.tv.ui.theme.BobrAccent
import pl.bobrnikuj.tv.ui.theme.BobrDarkText
import pl.bobrnikuj.tv.ui.theme.BobrFocus
import pl.bobrnikuj.tv.ui.theme.BobrSurface
import pl.bobrnikuj.tv.ui.theme.BobrSurfaceHigh
import pl.bobrnikuj.tv.ui.theme.BobrTextPrimary

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val container = (context.applicationContext as BobrnikujApp).container
    val settings by container.settings.settings.collectAsState(initial = AppSettings())
    val sessionState by container.sessionManager.state.collectAsState()
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current

    var tmdbKeyDraft by remember(settings.tmdbApiKey) { mutableStateOf(settings.tmdbApiKey) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "title") {
            Text(
                text = stringResource(R.string.tab_settings),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }

        item(key = "language") {
            SettingRow(label = stringResource(R.string.settings_language)) {
                ChoiceButton(
                    stringResource(R.string.settings_language_english),
                    settings.language == AppLanguage.ENGLISH,
                ) {
                    scope.launch {
                        container.settings.setLanguage(AppLanguage.ENGLISH)
                        activity?.recreate()
                    }
                }
                ChoiceButton(
                    stringResource(R.string.settings_language_polish),
                    settings.language == AppLanguage.POLISH,
                ) {
                    scope.launch {
                        container.settings.setLanguage(AppLanguage.POLISH)
                        activity?.recreate()
                    }
                }
            }
        }

        item(key = "retention") {
            SettingRow(label = stringResource(R.string.settings_retention)) {
                Stepper(
                    value = settings.retentionDays.toString(),
                    onMinus = {
                        scope.launch { container.settings.setRetentionDays(settings.retentionDays - 1) }
                    },
                    onPlus = {
                        scope.launch { container.settings.setRetentionDays(settings.retentionDays + 1) }
                    },
                    minusEnabled = settings.retentionDays > 1,
                    plusEnabled = settings.retentionDays < 90,
                )
            }
        }

        item(key = "reserve") {
            val reserveMb = (settings.reserveBytes / (1024L * 1024L)).toInt()
            SettingRow(label = stringResource(R.string.settings_reserve)) {
                Stepper(
                    value = reserveMb.toString(),
                    onMinus = {
                        scope.launch {
                            container.settings.setReserveBytes(
                                (reserveMb - 100).coerceAtLeast(0).toLong() * 1024L * 1024L
                            )
                        }
                    },
                    onPlus = {
                        scope.launch {
                            container.settings.setReserveBytes(
                                (reserveMb + 100).coerceAtMost(4096).toLong() * 1024L * 1024L
                            )
                        }
                    },
                    minusEnabled = reserveMb >= 100,
                    plusEnabled = reserveMb < 4096,
                )
            }
        }

        item(key = "audio") {
            SettingRow(label = stringResource(R.string.settings_audio_language)) {
                ChoiceButton(
                    stringResource(R.string.settings_audio_polish),
                    settings.audioLanguage == AudioLanguage.POLISH,
                ) {
                    scope.launch { container.settings.setAudioLanguage(AudioLanguage.POLISH) }
                }
                ChoiceButton(
                    stringResource(R.string.settings_audio_english),
                    settings.audioLanguage == AudioLanguage.ENGLISH,
                ) {
                    scope.launch { container.settings.setAudioLanguage(AudioLanguage.ENGLISH) }
                }
                ChoiceButton(
                    stringResource(R.string.settings_audio_original),
                    settings.audioLanguage == AudioLanguage.ORIGINAL,
                ) {
                    scope.launch { container.settings.setAudioLanguage(AudioLanguage.ORIGINAL) }
                }
            }
        }

        item(key = "srt") {
            SettingRow(label = stringResource(R.string.settings_srt)) {
                ActionButton(
                    label = if (settings.downloadSidecarSrt) "ON" else "OFF",
                    selected = settings.downloadSidecarSrt,
                ) {
                    scope.launch {
                        container.settings.setDownloadSidecarSrt(!settings.downloadSidecarSrt)
                    }
                }
            }
        }

        item(key = "tmdb") {
            SettingRow(
                label = stringResource(R.string.settings_tmdb_key),
                description = if (settings.tmdbApiKey.isBlank() &&
                    container.config.tmdbApiKey.isNotBlank()
                ) {
                    stringResource(R.string.settings_tmdb_from_config)
                } else null,
            ) {
                OutlinedTextField(
                    value = tmdbKeyDraft,
                    onValueChange = { tmdbKeyDraft = it },
                    placeholder = { Text(stringResource(R.string.settings_tmdb_key_hint)) },
                    singleLine = true,
                    modifier = Modifier.width(460.dp),
                )
                ActionButton(label = "OK", selected = false) {
                    scope.launch { container.settings.setTmdbApiKey(tmdbKeyDraft) }
                }
            }
        }

        item(key = "delete_all") {
            SettingRow(label = stringResource(R.string.settings_delete_all)) {
                DangerButton(stringResource(R.string.settings_delete_all)) {
                    confirmDeleteAll = true
                }
            }
        }

        item(key = "delete_expired") {
            SettingRow(label = stringResource(R.string.settings_delete_expired)) {
                ActionButton(label = stringResource(R.string.settings_delete_expired), selected = false) {
                    CleanupWorker.runNow(context)
                }
            }
        }

        item(key = "about") {
            Text(
                text = stringResource(R.string.settings_about),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }

        // Account / sign-out is deliberately the last option.
        item(key = "account") {
            SettingRow(
                label = stringResource(
                    R.string.settings_account,
                    (sessionState as? SessionState.SignedIn)?.accountName.orEmpty(),
                ),
            ) {
                DangerButton(stringResource(R.string.settings_logout)) {
                    scope.launch { container.sessionManager.logout() }
                }
            }
        }
    }

    if (confirmDeleteAll) {
        ConfirmDialog(
            title = stringResource(R.string.settings_confirm_delete_all_title),
            body = stringResource(R.string.settings_confirm_delete_all_body),
            onConfirm = {
                container.downloadManager.deleteAll()
                confirmDeleteAll = false
            },
            onDismiss = { confirmDeleteAll = false },
        )
    }
}

/**
 * Consistent two-column layout: label/description on the left, controls
 * right-aligned in a single place.
 */
@Composable
private fun SettingRow(
    label: String,
    description: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = SurfaceDefaults.colors(containerColor = BobrSurface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = BobrTextPrimary,
                )
                if (description != null) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = BobrAccent,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

@Composable
private fun ChoiceButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, colors = settingsColors(selected)) {
        Text(label, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun ActionButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, colors = settingsColors(selected)) {
        Text(label, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun DangerButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.colors(
            containerColor = Color(0xFF7A2A22),
            contentColor = Color.White,
            focusedContainerColor = Color(0xFFE05A4B),
            focusedContentColor = Color.White,
            pressedContainerColor = Color(0xFFE05A4B),
            pressedContentColor = Color.White,
        ),
    ) {
        Text(label, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Stepper(
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    minusEnabled: Boolean,
    plusEnabled: Boolean,
) {
    Button(onClick = onMinus, enabled = minusEnabled, colors = settingsColors(false)) {
        Text("−")
    }
    Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        color = BobrTextPrimary,
        modifier = Modifier.padding(horizontal = 8.dp),
    )
    Button(onClick = onPlus, enabled = plusEnabled, colors = settingsColors(false)) {
        Text("+")
    }
}

@Composable
private fun settingsColors(selected: Boolean): ButtonColors =
    if (selected) {
        ButtonDefaults.colors(
            containerColor = BobrAccent,
            contentColor = BobrDarkText,
            focusedContainerColor = BobrFocus,
            focusedContentColor = BobrDarkText,
            pressedContainerColor = BobrFocus,
            pressedContentColor = BobrDarkText,
            disabledContainerColor = BobrSurfaceHigh,
            disabledContentColor = BobrTextPrimary,
        )
    } else {
        ButtonDefaults.colors(
            containerColor = BobrSurfaceHigh,
            contentColor = BobrTextPrimary,
            focusedContainerColor = BobrAccent,
            focusedContentColor = BobrDarkText,
            pressedContainerColor = BobrFocus,
            pressedContentColor = BobrDarkText,
            disabledContainerColor = BobrSurfaceHigh,
            disabledContentColor = BobrTextPrimary,
        )
    }

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.width(560.dp),
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(containerColor = BobrSurface),
        ) {
            Column(Modifier.padding(24.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = BobrTextPrimary,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DangerButton(stringResource(R.string.confirm_delete_yes), onConfirm)
                    Button(
                        onClick = onDismiss,
                        colors = settingsColors(false),
                    ) {
                        Text(stringResource(R.string.confirm_delete_no))
                    }
                }
            }
        }
    }
}
