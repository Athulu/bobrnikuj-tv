package pl.bobrnikuj.tv

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import pl.bobrnikuj.tv.data.CryptoStore
import pl.bobrnikuj.tv.data.ImageCache
import pl.bobrnikuj.tv.data.LibraryRepository
import pl.bobrnikuj.tv.data.MetadataRepository
import pl.bobrnikuj.tv.data.SettingsRepository
import pl.bobrnikuj.tv.data.chomikuj.ChomikujClient
import pl.bobrnikuj.tv.data.chomikuj.ChomikujApiException
import pl.bobrnikuj.tv.data.db.AppDatabase
import pl.bobrnikuj.tv.data.tmdb.TmdbClient
import pl.bobrnikuj.tv.download.CleanupWorker
import pl.bobrnikuj.tv.download.DownloadManager
import java.io.File
import java.util.concurrent.TimeUnit

class BobrnikujApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        pl.bobrnikuj.tv.ui.BobrnikujAppHolder.app = this
        CleanupWorker.schedulePeriodic(this)
        CleanupWorker.runNow(this)
    }
}

/**
 * Wraps the chomikuj client and transparently re-logs-in once with stored
 * credentials when the session expires.
 */
class ChomikujSession(
    val client: ChomikujClient,
    private val settings: SettingsRepository,
    private val onSessionLost: () -> Unit,
) {
    // Concurrent requests must not trigger parallel re-logins.
    private val reloginMutex = Mutex()

    suspend fun <T> call(block: suspend (ChomikujClient) -> T): T {
        try {
            return block(client)
        } catch (e: ChomikujApiException) {
            if (!e.isAuth || client.account == null) throw e
            return reloginMutex.withLock {
                val creds = settings.loadCredentials()
                val password = creds.encryptedPassword.takeIf { it.isNotBlank() }
                    ?.let { settings.decryptPassword(it) }
                if (creds.username.isBlank() || password == null) {
                    onSessionLost()
                    throw e
                }
                try {
                    client.login(creds.username, password)
                    settings.saveApiKey(client.apiKey ?: "")
                    block(client)
                } catch (retry: ChomikujApiException) {
                    if (retry.isAuth) onSessionLost()
                    throw retry
                }
            }
        }
    }
}

sealed interface SessionState {
    data object SignedOut : SessionState
    data class SignedIn(val accountName: String) : SessionState
}

class SessionManager(
    private val settings: SettingsRepository,
    private val client: ChomikujClient,
    private val session: ChomikujSession,
    private val config: AppConfig,
    private val libraryCache: pl.bobrnikuj.tv.data.LibraryCacheStore,
    private val onLogout: () -> Unit,
    private val reconnectScope: CoroutineScope,
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.SignedOut)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    suspend fun tryAutoLogin(): Boolean {
        if (_state.value is SessionState.SignedIn) return true
        return doAutoLogin()
    }

    private suspend fun doAutoLogin(): Boolean {
        // 1) Credentials saved on the device (e.g. after a manual sign-in with
        //    a different account) win over build-time defaults.
        val creds = settings.loadCredentials()
        if (creds.username.isNotBlank()) {
            if (creds.apiKey.isNotBlank()) {
                client.restoreSession(creds.apiKey, creds.username, creds.accountId)
                val ok = runCatching { session.call { it.listFolder(0) } }.isSuccess
                if (ok) {
                    _state.value = SessionState.SignedIn(creds.username)
                    return true
                }
            }
            val password = creds.encryptedPassword.takeIf { it.isNotBlank() }
                ?.let { settings.decryptPassword(it) }
            if (password != null && login(creds.username, password).isSuccess) return true
        }
        // 2) Build-time credentials from bobrnikuj.properties: first run /
        //    fresh install with nothing saved yet.
        if (config.hasCredentials) return login(config.username, config.password).isSuccess
        return false
    }

    /**
     * Called when the chomikuj session expired. Keeps the SignedIn state while
     * a re-login with stored/build-time credentials is attempted, so the login
     * screen never flashes for a remembered user.
     */
    fun onAuthFailure() {
        client.clearSession()
        reconnectScope.launch {
            if (!doAutoLogin()) {
                _state.value = SessionState.SignedOut
            }
        }
    }

    suspend fun login(username: String, password: String): Result<String> = runCatching {
        val account = client.login(username, password)
        settings.saveCredentials(username, password, client.apiKey, account.accountId)
        _state.value = SessionState.SignedIn(account.name)
        account.name
    }

    suspend fun logout() {
        client.clearSession()
        settings.clearCredentials()
        libraryCache.clear()
        onLogout()
        _state.value = SessionState.SignedOut
    }
}

class AppContainer(context: BobrnikujApp) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val config: AppConfig = AppConfig.load(context)

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val cryptoStore = CryptoStore()
    val settings = SettingsRepository(context, cryptoStore)
    val db = AppDatabase.build(context)
    val imageCache = ImageCache(context, http)
    val chomikujClient = ChomikujClient(http)
    val libraryCache = pl.bobrnikuj.tv.data.LibraryCacheStore(context)

    @Volatile
    var currentSettings = pl.bobrnikuj.tv.data.AppSettings()
        private set

    val session: ChomikujSession = ChomikujSession(chomikujClient, settings, onSessionLost = {
        sessionManager.onAuthFailure()
    })

    val sessionManager: SessionManager =
        SessionManager(
            settings = settings,
            client = chomikujClient,
            session = session,
            config = config,
            libraryCache = libraryCache,
            onLogout = { librarySyncedThisProcess = false },
            reconnectScope = appScope,
        )

    val tmdb = TmdbClient(http) {
        currentSettings.tmdbApiKey.ifBlank { config.tmdbApiKey }
    }
    val metadata = MetadataRepository(db, tmdb)
    val library = LibraryRepository(session)
    val librarySyncMutex = Mutex()

    @Volatile
    var librarySyncedThisProcess = false

    /** Image URLs already queued for prefetch; survives Home recompositions. */
    val prefetchedImageUrls: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    // UI selection state that must survive player open/close even when the
    // composition is recreated (used for Back focus restoration).
    @Volatile
    var lastSelectedMovieId: Long? = null

    @Volatile
    var lastPlayedDownloadId: Long? = null

    @Volatile
    var lastSelectedEpisode: Pair<Long, Long>? = null

    @Volatile
    var lastHomeTabName: String? = null

    val downloadsDir: File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads")

    val downloadManager = DownloadManager(
        scope = appScope,
        chomikuj = session,
        db = db,
        http = http,
        downloadsDir = downloadsDir,
        retentionDaysProvider = { currentSettings.retentionDays },
    )

    init {
        appScope.launch {
            settings.settings.collect { s -> currentSettings = s }
        }
    }
}
