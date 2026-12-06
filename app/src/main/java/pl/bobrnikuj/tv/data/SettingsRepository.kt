package pl.bobrnikuj.tv.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "bobrnikuj_settings")

enum class AppLanguage(val code: String) { ENGLISH("en"), POLISH("pl") }

enum class AudioLanguage(val code: String) { POLISH("pol"), ENGLISH("eng"), ORIGINAL("original") }

data class AppSettings(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val retentionDays: Int = 7,
    val reserveBytes: Long = 500L * 1024L * 1024L,
    val tmdbApiKey: String = "",
    val audioLanguage: AudioLanguage = AudioLanguage.POLISH,
    val downloadSidecarSrt: Boolean = true,
)

data class StoredCredentials(
    val username: String = "",
    val encryptedPassword: String = "",
    val apiKey: String = "",
    val accountId: Long = 0,
)

class SettingsRepository(
    private val context: Context,
    private val cryptoStore: CryptoStore,
) {
    companion object {
        private val KEY_LANGUAGE = stringPreferencesKey("language")
        private val KEY_RETENTION = intPreferencesKey("retention_days")
        private val KEY_RESERVE = longPreferencesKey("reserve_bytes")
        private val KEY_TMDB = stringPreferencesKey("tmdb_api_key")
        private val KEY_AUDIO = stringPreferencesKey("audio_language")
        private val KEY_SRT = booleanPreferencesKey("download_sidecar_srt")
        private val KEY_USERNAME = stringPreferencesKey("username")
        private val KEY_PASSWORD_ENC = stringPreferencesKey("password_enc")
        private val KEY_APIKEY = stringPreferencesKey("chomik_api_key")
        private val KEY_ACCOUNT_ID = longPreferencesKey("account_id")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            language = prefs[KEY_LANGUAGE]?.let { lang ->
                AppLanguage.entries.firstOrNull { it.code == lang }
            } ?: AppLanguage.ENGLISH,
            retentionDays = (prefs[KEY_RETENTION] ?: 7).coerceIn(1, 90),
            reserveBytes = prefs[KEY_RESERVE] ?: (500L * 1024L * 1024L),
            tmdbApiKey = prefs[KEY_TMDB].orEmpty(),
            audioLanguage = prefs[KEY_AUDIO]?.let { lang ->
                AudioLanguage.entries.firstOrNull { it.code == lang }
            } ?: AudioLanguage.POLISH,
            downloadSidecarSrt = prefs[KEY_SRT] ?: true,
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.settingsDataStore.edit { it[KEY_LANGUAGE] = language.code }
        context.getSharedPreferences("bobrnikuj_ui", Context.MODE_PRIVATE)
            .edit()
            .putString("ui_language", language.code)
            .apply()
    }

    suspend fun setRetentionDays(days: Int) {
        context.settingsDataStore.edit { it[KEY_RETENTION] = days.coerceIn(1, 90) }
    }

    suspend fun setReserveBytes(bytes: Long) {
        context.settingsDataStore.edit { it[KEY_RESERVE] = bytes.coerceAtLeast(0L) }
    }

    suspend fun setTmdbApiKey(key: String) {
        context.settingsDataStore.edit { it[KEY_TMDB] = key.trim() }
    }

    suspend fun setAudioLanguage(language: AudioLanguage) {
        context.settingsDataStore.edit { it[KEY_AUDIO] = language.code }
    }

    suspend fun setDownloadSidecarSrt(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_SRT] = enabled }
    }

    suspend fun saveCredentials(username: String, password: String, apiKey: String?, accountId: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_USERNAME] = username
            prefs[KEY_PASSWORD_ENC] = cryptoStore.encrypt(password)
            apiKey?.let { prefs[KEY_APIKEY] = it }
            prefs[KEY_ACCOUNT_ID] = accountId
        }
    }

    suspend fun saveApiKey(apiKey: String) {
        context.settingsDataStore.edit { it[KEY_APIKEY] = apiKey }
    }

    suspend fun loadCredentials(): StoredCredentials {
        val prefs = context.settingsDataStore.data.first()
        return StoredCredentials(
            username = prefs[KEY_USERNAME].orEmpty(),
            encryptedPassword = prefs[KEY_PASSWORD_ENC].orEmpty(),
            apiKey = prefs[KEY_APIKEY].orEmpty(),
            accountId = prefs[KEY_ACCOUNT_ID] ?: 0,
        )
    }

    fun decryptPassword(encrypted: String): String? = cryptoStore.decrypt(encrypted)

    suspend fun clearCredentials() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(KEY_USERNAME)
            prefs.remove(KEY_PASSWORD_ENC)
            prefs.remove(KEY_APIKEY)
            prefs.remove(KEY_ACCOUNT_ID)
        }
    }
}
