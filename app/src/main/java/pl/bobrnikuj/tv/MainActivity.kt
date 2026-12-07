package pl.bobrnikuj.tv

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import pl.bobrnikuj.tv.ui.HomeScreen
import pl.bobrnikuj.tv.ui.LoginScreen
import pl.bobrnikuj.tv.ui.PlayerKeyDispatch
import pl.bobrnikuj.tv.ui.PlayerScreen
import pl.bobrnikuj.tv.ui.SeriesDetailScreen
import pl.bobrnikuj.tv.ui.SplashScreen
import pl.bobrnikuj.tv.ui.StorageDialogHost
import pl.bobrnikuj.tv.ui.theme.BobrnikujTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    companion object {
        const val TAG = "BobrnikujKeys"

        @Volatile
        var ignoreBackUntilMillis: Long = 0L

        @Volatile
        var backPressActive: Boolean = false

        val BACK_KEY_CODES = setOf(
            KeyEvent.KEYCODE_BACK,       // standard Back
            KeyEvent.KEYCODE_ESCAPE,     // some OEM remotes
            KeyEvent.KEYCODE_BUTTON_B,   // some OEM remotes
        )
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var playerBackCallback: OnBackPressedCallback
    private lateinit var guardBackCallback: OnBackPressedCallback

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Dispatcher-layer safety nets (gesture / predictive back / OEM calls
        // to onBackPressed that bypass key events).
        playerBackCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                Log.d(TAG, "back via dispatcher callback")
                PlayerKeyDispatch.onBackPress?.invoke()
            }
        }
        guardBackCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                Log.d(TAG, "back swallowed by post-close guard")
            }
        }
        onBackPressedDispatcher.addCallback(this, playerBackCallback)
        onBackPressedDispatcher.addCallback(this, guardBackCallback)
        PlayerKeyDispatch.backAvailabilityListener = { available ->
            playerBackCallback.isEnabled = available
            if (available) {
                // A newly opened player always reacts to Back immediately.
                ignoreBackUntilMillis = 0
                guardBackCallback.isEnabled = false
                backPressActive = false
            }
        }

        setContent {
            BobrnikujTheme {
                AppRoot()
            }
        }
    }

    /** Consumes Back for [durationMillis] after the player closes. */
    fun armBackGuard(durationMillis: Long) {
        ignoreBackUntilMillis = System.currentTimeMillis() + durationMillis
        guardBackCallback.isEnabled = true
        mainHandler.postDelayed(
            {
                guardBackCallback.isEnabled =
                    System.currentTimeMillis() < ignoreBackUntilMillis
            },
            durationMillis + 100,
        )
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode in BACK_KEY_CODES) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    Log.d(
                        TAG,
                        "back down keyCode=${event.keyCode} repeat=${event.repeatCount} src=${event.source}"
                    )
                    val now = System.currentTimeMillis()
                    if (now < ignoreBackUntilMillis) {
                        backPressActive = true
                        return true
                    }
                    // Auto-repeat of an already-handled press = no further step.
                    if (backPressActive) return true
                    backPressActive = true
                    if (PlayerKeyDispatch.onBackPress != null) {
                        PlayerKeyDispatch.onBackPress?.invoke()
                        return true
                    }
                    backPressActive = false
                    // Android 13+ no longer routes the BACK key through
                    // onBackPressed (androidx.core.ComponentActivity.onKeyDown
                    // skips it and expects WindowOnBackInvokedDispatcher, which
                    // some TV boxes never wire up). Route it explicitly.
                    if (onBackPressedDispatcher.hasEnabledCallbacks()) {
                        onBackPressedDispatcher.onBackPressed()
                    } else {
                        // Nothing in the app handles Back (e.g. on Home):
                        // standard TV behavior is to leave the app.
                        finish()
                    }
                    return true
                }
                KeyEvent.ACTION_UP -> {
                    backPressActive = false
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (PlayerKeyDispatch.onKeyDown?.invoke(keyCode) == true) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onBackPressed() {
        Log.d(
            TAG,
            "onBackPressed playerOpen=${PlayerKeyDispatch.onBackPress != null}"
        )
        if (PlayerKeyDispatch.onBackPress != null) {
            PlayerKeyDispatch.onBackPress?.invoke()
            return
        }
        super.onBackPressed()
    }

    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences("bobrnikuj_ui", Context.MODE_PRIVATE)
        val lang = prefs.getString("ui_language", "en") ?: "en"
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as BobrnikujApp
    val container = app.container
    val sessionState by container.sessionManager.state.collectAsState()
    var authChecked by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        container.sessionManager.tryAutoLogin()
        authChecked = true
    }

    when {
        sessionState is SessionState.SignedIn -> {
            val navController = rememberNavController()
            var playerFileId by remember { mutableStateOf<Long?>(null) }
            if (playerFileId == null) {
                NavHost(
                    navController = navController,
                    startDestination = "home",
                    // Instant TV navigation: focus changes must not wait for fades.
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) {
                    composable("home") {
                        HomeScreen(
                            onOpenSeries = { folderId ->
                                navController.navigate("series/$folderId")
                            },
                            onPlay = { fileId, _ ->
                                playerFileId = fileId
                            },
                        )
                    }
                    composable(
                        route = "series/{folderId}",
                        arguments = listOf(navArgument("folderId") { type = NavType.LongType }),
                    ) { entry ->
                        val folderId = entry.arguments?.getLong("folderId") ?: 0L
                        SeriesDetailScreen(
                            seriesFolderId = folderId,
                            onPlay = { fileId, _ ->
                                playerFileId = fileId
                            },
                        )
                    }
                }
            } else {
                // The player lives OUTSIDE NavHost. Back is handled only here,
                // so nothing can double-pop the navigation stack; closing the
                // player restores the previous screen with its saved state and
                // focus target (last selected movie / episode).
                val fileId = playerFileId ?: 0L
                PlayerScreen(
                    fileId = fileId,
                    title = container.downloadManager.item(fileId)?.name.orEmpty(),
                    onClose = {
                        (context as? MainActivity)?.armBackGuard(1200)
                        playerFileId = null
                    },
                )
            }
            StorageDialogHost()
        }
        !authChecked -> SplashScreen()
        else -> LoginScreen(onLoggedIn = {})
    }
}
