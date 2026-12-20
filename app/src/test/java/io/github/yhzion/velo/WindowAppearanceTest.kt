package io.github.yhzion.velo

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.ui.theme.VeloPalettes
import io.github.yhzion.velo.ui.theme.allowsDarkNavigationIcons
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WindowAppearanceTest {
    @Test fun launchWindowTracksResourceModeWhileTheBrandedSplashStaysFixed() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        for (colors in listOf(VeloPalettes.dark, VeloPalettes.light)) {
            val config = Configuration().apply {
                uiMode = if (colors.dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val context = app.createConfigurationContext(config)
            context.setTheme(R.style.Theme_Velo)
            val attributes = context.obtainStyledAttributes(intArrayOf(
                android.R.attr.windowBackground, android.R.attr.statusBarColor, android.R.attr.navigationBarColor,
                android.R.attr.windowLightStatusBar, android.R.attr.windowLightNavigationBar,
                android.R.attr.windowSplashScreenBackground,
            ))
            try {
                for (i in 0..2) assertEquals(colors.chrome.surface.toArgb(), attributes.getColor(i, 0))
                for (i in 3..4) assertEquals(!colors.dark, attributes.getBoolean(i, colors.dark))
                assertEquals(VeloPalettes.dark.sidebar.surface.toArgb(), attributes.getColor(5, 0))
            } finally {
                attributes.recycle()
            }
        }
    }

    @Test fun android11ReservesDarkNavigationIconsForTheNormallyVisibleBar() {
        assertEquals(false, allowsDarkNavigationIcons(sdk = 30, navigationVisible = false))
        assertEquals(true, allowsDarkNavigationIcons(sdk = 30, navigationVisible = true))
        assertEquals(true, allowsDarkNavigationIcons(sdk = 31, navigationVisible = false))
    }
}
