package io.github.yhzion.velo.ui.theme

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import io.github.yhzion.velo.ui.screenSafeDrawing

/** Paint at the two edges of a dialog, before compositing it over the windows below. */
private class DialogEdges(val scrim: State<Color>) {
    var top by mutableStateOf<Color?>(null)
    var bottom by mutableStateOf<Color?>(null)
}

private val LocalScreen = compositionLocalOf<Color?> { null }
private val LocalDialogs = staticCompositionLocalOf<MutableList<DialogEdges>?> { null }
private val LocalDialog = staticCompositionLocalOf<DialogEdges?> { null }

@Composable
internal fun SystemBarBackground(screen: Color, content: @Composable () -> Unit) {
    // One stack per screen. A menu is nested in Settings, but an SSH question is its sibling.
    val dialogs = remember { mutableStateListOf<DialogEdges>() }
    CompositionLocalProvider(LocalScreen provides screen, LocalDialogs provides dialogs, content = content)
}

/** Only a full-screen panel can cover the scrim, and only where OverlayScrim leaves no padding. */
@Composable
internal fun FullScreenBarBackground(color: Color) {
    val dialog = LocalDialog.current ?: return
    val safe = WindowInsets.screenSafeDrawing
    val density = LocalDensity.current
    val top = color.takeIf { safe.getTop(density) == 0 }
    val bottom = color.takeIf { safe.getBottom(density) == 0 }
    DisposableEffect(dialog, top, bottom) {
        dialog.top = top
        dialog.bottom = bottom
        onDispose {
            dialog.top = null
            dialog.bottom = null
        }
    }
}

private fun Color.prefersDarkIcons(): Boolean {
    // Compare black and white against the composite, including every intervening scrim.
    val value = luminance() + 0.05f
    return value / 0.05f > 1.05f / value
}

/** Register in window order, keeping that order when the insets, layout or palette change. */
@Composable
internal fun DialogBarBackground(scrim: Color, content: @Composable (status: Boolean?, navigation: Boolean?) -> Unit) {
    val screen = LocalScreen.current
    val dialogs = LocalDialogs.current
    if (screen == null || dialogs == null) {
        content(null, null)
        return
    }
    val paint = rememberUpdatedState(scrim)
    val current = remember { DialogEdges(paint) }
    DisposableEffect(dialogs, current) {
        dialogs.add(current)
        onDispose { dialogs.remove(current) }
    }
    var top: Color = screen
    var bottom: Color = screen
    for (dialog in dialogs) {
        if (dialog === current) break
        top = dialog.top ?: dialog.scrim.value.compositeOver(top)
        bottom = dialog.bottom ?: dialog.scrim.value.compositeOver(bottom)
    }
    val status = (current.top ?: scrim.compositeOver(top)).prefersDarkIcons()
    val navigation = (current.bottom ?: scrim.compositeOver(bottom)).prefersDarkIcons()
    CompositionLocalProvider(LocalDialog provides current) { content(status, navigation) }
}
