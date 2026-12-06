package pl.bobrnikuj.tv

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import pl.bobrnikuj.tv.ui.HomeScreen
import pl.bobrnikuj.tv.ui.LoginScreen
import pl.bobrnikuj.tv.ui.PlayerScreen
import pl.bobrnikuj.tv.ui.SeriesDetailScreen
import pl.bobrnikuj.tv.ui.StorageDialogHost
import pl.bobrnikuj.tv.ui.theme.BobrnikujTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences("bobrnikuj_ui", Context.MODE_PRIVATE)
        val lang = prefs.getString("ui_language", "en") ?: "en"
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BobrnikujTheme {
                AppRoot()
            }
        }
    }
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as BobrnikujApp
    val container = app.container
    val sessionState by container.sessionManager.state.collectAsState()

    LaunchedEffect(Unit) {
        container.sessionManager.tryAutoLogin()
    }

    when (sessionState) {
        is SessionState.SignedOut -> LoginScreen(onLoggedIn = {})
        is SessionState.SignedIn -> {
            val navController = rememberNavController()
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
                            navController.navigate("player/$fileId")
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
                            navController.navigate("player/$fileId")
                        },
                    )
                }
                composable(
                    route = "player/{fileId}",
                    arguments = listOf(navArgument("fileId") { type = NavType.LongType }),
                ) { entry ->
                    val fileId = entry.arguments?.getLong("fileId") ?: 0L
                    PlayerScreen(
                        fileId = fileId,
                        title = container.downloadManager.item(fileId)?.name.orEmpty(),
                        onClose = { navController.popBackStack() },
                    )
                }
            }
            StorageDialogHost()
        }
    }
}
