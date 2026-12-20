package io.github.yhzion.velo.ui.theme

import android.os.Build
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.areNavigationBarsVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.tappableElementIgnoringVisibility
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import io.github.yhzion.velo.ui.screenSafeDrawing

private enum class NavigationEdge { Left, Right, Bottom }

/** Keep the physical edges separate. A window above this one may receive a rotation first. */
private class DialogEdges(val scrim: State<Color>, val navigation: State<NavigationEdge?>) {
    var top by mutableStateOf<Color?>(null)
    var left by mutableStateOf<Color?>(null)
    var right by mutableStateOf<Color?>(null)
    var bottom by mutableStateOf<Color?>(null)

    fun at(edge: NavigationEdge) = when (edge) {
        NavigationEdge.Left -> left
        NavigationEdge.Right -> right
        NavigationEdge.Bottom -> bottom
    }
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

/** The Settings panel reaches each edge where OverlayScrim leaves no padding. */
@Composable
internal fun FullScreenBarBackground(color: Color) {
    val dialog = LocalDialog.current ?: return
    BottomBarBackground(color)
    val safe = WindowInsets.screenSafeDrawing
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val top = color.takeIf { safe.getTop(density) == 0 }
    val left = color.takeIf { safe.getLeft(density, direction) == 0 }
    val right = color.takeIf { safe.getRight(density, direction) == 0 }
    DisposableEffect(dialog, top, left, right) {
        dialog.top = top
        dialog.left = left
        dialog.right = right
        onDispose {
            dialog.top = null
            dialog.left = null
            dialog.right = null
        }
    }
}

/** The bottom of the safe area can also be filled by a bar alone (Copy mode). */
@Composable
internal fun BottomBarBackground(color: Color) {
    val dialog = LocalDialog.current ?: return
    if (WindowInsets.screenSafeDrawing.getBottom(LocalDensity.current) != 0) return
    DisposableEffect(dialog, color) {
        dialog.bottom = color
        onDispose { dialog.bottom = null }
    }
}

@Composable
private fun navigationEdge(): NavigationEdge? {
    val bars = WindowInsets.navigationBars
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return when {
        bars.getLeft(density, direction) > 0 -> NavigationEdge.Left
        bars.getRight(density, direction) > 0 -> NavigationEdge.Right
        bars.getBottom(density) > 0 -> NavigationEdge.Bottom
        else -> null
    }
}

private fun Color.prefersDarkIcons(): Boolean {
    // Compare black and white against the composite, including every intervening scrim.
    val value = luminance() + 0.05f
    return value / 0.05f > 1.05f / value
}

// Android 11 can keep the previous dark button tint when it draws a dark scrim for transient
// navigation. The transient bar is still reported as hidden to the app. Request light buttons
// in that state; Android chooses the gesture handle's color itself.
internal fun allowsDarkNavigationIcons(sdk: Int, navigationVisible: Boolean): Boolean =
    sdk != Build.VERSION_CODES.R || navigationVisible

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun allowsDarkNavigationIcons(): Boolean {
    val sdk = Build.VERSION.SDK_INT
    val visible = sdk == Build.VERSION_CODES.R && WindowInsets.areNavigationBarsVisible
    return allowsDarkNavigationIcons(sdk, visible)
}

/**
 * On Android 11, the system's transient scrim leaves white buttons below 3:1 over a white card.
 * Give the hidden button bar's edge a little more shade. Android does not report a transient
 * reveal as visible to the app, so keep this paint in place without moving the dialog's content.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.android11ButtonBarContrast(): Modifier {
    if (Build.VERSION.SDK_INT != Build.VERSION_CODES.R || VeloTheme.colors.dark || WindowInsets.areNavigationBarsVisible) return this
    val bars = WindowInsets.navigationBarsIgnoringVisibility
    val buttons = WindowInsets.tappableElementIgnoringVisibility
    return drawWithContent {
        drawContent()
        // The tappable source includes the status bar; only the navigation edges can hold buttons.
        val shade = Color.Black.copy(alpha = 0.08f)
        val left = bars.getLeft(this, layoutDirection).toFloat()
        val right = bars.getRight(this, layoutDirection).toFloat()
        val bottom = bars.getBottom(this).toFloat()
        when {
            left > 0f && buttons.getLeft(this, layoutDirection) > 0 -> drawRect(shade, size = Size(left, size.height))
            right > 0f && buttons.getRight(this, layoutDirection) > 0 ->
                drawRect(shade, Offset(size.width - right, 0f), Size(right, size.height))
            bottom > 0f && buttons.getBottom(this) > 0 ->
                drawRect(shade, Offset(0f, size.height - bottom), Size(size.width, bottom))
        }
    }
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
    val bar = rememberUpdatedState(navigationEdge())
    val current = remember { DialogEdges(paint, bar) }
    DisposableEffect(dialogs, current) {
        dialogs.add(current)
        onDispose { dialogs.remove(current) }
    }
    // Use this window's bar position through the entire stack. While it reports none,
    // use the nearest reported position below it, or the bottom when all bars are hidden.
    var edge = NavigationEdge.Bottom
    for (dialog in dialogs) {
        if (dialog === current) break
        edge = dialog.navigation.value ?: edge
    }
    edge = bar.value ?: edge
    var top: Color = screen
    var behindBar: Color = screen
    for (dialog in dialogs) {
        if (dialog === current) break
        top = dialog.top ?: dialog.scrim.value.compositeOver(top)
        behindBar = dialog.at(edge) ?: dialog.scrim.value.compositeOver(behindBar)
    }
    val status = (current.top ?: scrim.compositeOver(top)).prefersDarkIcons()
    val navigation = (current.at(edge) ?: scrim.compositeOver(behindBar)).prefersDarkIcons()
    CompositionLocalProvider(LocalDialog provides current) { content(status, navigation) }
}
