package io.github.yhzion.velo

import android.app.Application
import android.app.UiModeManager
import android.content.res.Resources
import android.os.Build
import androidx.compose.runtime.compositionLocalOf

/** The saved choice and its current result for app chrome. */
internal data class AppAppearance(val scheme: AppColorScheme, val isDark: Boolean)

/** MainActivity publishes this above the existing theme without replacing the screen tree. */
internal val LocalAppAppearance = compositionLocalOf { AppAppearance(AppColorScheme.Dark, isDark = true) }

internal fun AppColorScheme.resolveAppearance() =
    AppAppearance(this, isDark(Resources.getSystem().configuration.uiMode))

/** Reconcile at every process start, even when the visible colors already match. Android
 * persists the package override separately and the last process may have died after saving. */
internal fun Application.applyAppColorScheme(scheme: AppColorScheme): AppAppearance {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mode = when (scheme.darkOverride) {
            true -> UiModeManager.MODE_NIGHT_YES
            false -> UiModeManager.MODE_NIGHT_NO
            null -> UiModeManager.MODE_NIGHT_AUTO // Clear the package override, including M1's forced Dark.
        }
        getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode)
    }
    return scheme.resolveAppearance()
}
