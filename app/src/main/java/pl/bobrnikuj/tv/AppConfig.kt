package pl.bobrnikuj.tv

import android.content.Context
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Properties

/**
 * Build-time configuration read from `assets/bobrnikuj.properties`.
 *
 * All fields default to blank, so an empty (or missing) file is valid and the
 * app falls back to the normal login screen and manually entered TMDB key.
 */
data class AppConfig(
    val username: String = "",
    val password: String = "",
    val tmdbApiKey: String = "",
) {
    val hasCredentials: Boolean
        get() = username.isNotBlank() && password.isNotBlank()

    companion object {
        fun load(context: Context): AppConfig {
            return try {
                context.assets.open("bobrnikuj.properties").use { input ->
                    val props = Properties().apply {
                        InputStreamReader(input, StandardCharsets.UTF_8).use { reader ->
                            load(reader)
                        }
                    }
                    AppConfig(
                        username = props.getProperty("user").orEmpty().trim(),
                        password = props.getProperty("password").orEmpty(),
                        tmdbApiKey = props.getProperty("tmdb_api_key").orEmpty().trim(),
                    )
                }
            } catch (e: Exception) {
                AppConfig()
            }
        }
    }
}
