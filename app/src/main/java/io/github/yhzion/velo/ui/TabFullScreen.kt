package io.github.yhzion.velo.ui

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.R
import io.github.yhzion.velo.core.WindowInfo
import io.github.yhzion.velo.ui.theme.Capsule
import io.github.yhzion.velo.ui.theme.GlassIconButton
import io.github.yhzion.velo.ui.theme.MenuDivider
import io.github.yhzion.velo.ui.theme.MenuItem
import io.github.yhzion.velo.ui.theme.MinTouch
import io.github.yhzion.velo.ui.theme.VeloButton
import io.github.yhzion.velo.ui.theme.VeloMenu
import io.github.yhzion.velo.ui.theme.VeloSurface
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.glass
import io.github.yhzion.velo.ui.theme.naturalLines

internal const val EnterTabFullScreen = "Enter Tab Full Screen"
internal const val ExitTabFullScreen = "Exit Tab Full Screen"
internal const val ShowTabOverview = "Show Tab Overview"
internal const val FourFingerSetting = "Four-finger full screen"
internal const val FourFingerHint = "Spread to enter. Pinch to exit. Buttons and menus still work when off."
internal const val FourFingerTag = "workspace-four-finger-full-screen"
internal const val FullScreenKeyboardSetting = "Show keyboard in tab full screen"
internal const val FullScreenKeyboardHint = "Allow the Android keyboard and Velo key bar in tab full screen."
internal const val FullScreenKeyboardTag = "keyboard-in-tab-full-screen"

internal val LocalFullScreenPaneTap = staticCompositionLocalOf<(() -> Unit)?> { null }
internal val LocalPaneSelectionChanged = staticCompositionLocalOf<((String, Boolean) -> Unit)?> { null }
internal const val FullScreenExitDelayMs = 3000
private val ExitInset = 16.dp

/** An IME shown before entering belongs to this visit to this input target, not to the next tab. */
internal data class FullScreenImeTarget(
    val connection: HostConnection, val session: String?, val window: String?, val block: String?,
    val link: Int, val visit: Long,
)

@Composable
internal fun rememberTouchExploration(): Boolean {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    var exploring by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { exploring = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        exploring = manager?.isTouchExplorationEnabled == true
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return exploring
}

@Composable
internal fun FullScreenTabMenu(
    expanded: Boolean, onExpanded: (Boolean) -> Unit, onExit: () -> Unit, onOverview: (() -> Unit)?,
    onPalette: () -> Unit, onSidebar: () -> Unit, keyboard: Boolean, onKeyboard: (() -> Unit)?,
) = VeloSurface(VeloTheme.colors.chrome) {
    Box {
        GlassIconButton(Icons.Default.MoreHoriz, "Tab controls", { onExpanded(true) },
            Modifier.size(VeloTheme.sizes.control.coerceAtLeast(MinTouch)).testTag("full-screen-tab-controls"))
        VeloMenu(expanded, onDismissRequest = { onExpanded(false) }, keepImeTarget = true) {
            fun action(run: () -> Unit): () -> Unit = { onExpanded(false); run() }
            MenuItem(ExitTabFullScreen, action(onExit), icon = Icons.Default.FullscreenExit, wrapLabel = true)
            MenuDivider()
            MenuItem("Command Palette", action(onPalette), icon = Icons.Default.Search)
            onOverview?.let { MenuItem(ShowTabOverview, action(it), icon = Icons.Default.GridView) }
            MenuItem("Show Sidebar", action(onSidebar), icon = ImageVector.vectorResource(R.drawable.ic_toolbar_sidebar))
            onKeyboard?.let { toggle ->
                MenuItem(if (keyboard) "Hide Keyboard" else "Show Keyboard", action(toggle),
                    icon = if (keyboard) Icons.Default.KeyboardHide else Icons.Default.Keyboard)
            }
        }
    }
}

internal val fullScreenOverviewRoom: Dp
    @Composable get() = maxOf(VeloTheme.medium(62.dp), VeloTheme.sizes.control.coerceAtLeast(MinTouch) + 8.dp)

@Composable
internal fun FullScreenOverviewHeader(overview: OverviewState, onExit: () -> Unit, modifier: Modifier = Modifier) {
    val room = fullScreenOverviewRoom
    val enabled by remember(overview) { derivedStateOf { overview.progress == 1f && overview.isOpen } }
    BoxWithConstraints(modifier.fillMaxWidth().height(room).graphicsLayer {
        alpha = overview.progress
        translationY = -size.height * .6f * (1f - alpha)
    }.background(VeloTheme.colors.backdrop.surface).pointerInput(Unit) {}) {
        val wide = maxWidth >= VeloTheme.medium(400.dp) && LocalDensity.current.fontScale < 1.3f
        VeloSurface(VeloTheme.colors.chrome) {
            Row(Modifier.fillMaxWidth().height(room).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back to tab", overview::close,
                    Modifier.size(VeloTheme.sizes.control.coerceAtLeast(MinTouch)).testTag("overview-full-screen-back"), enabled = enabled)
                Text("Tab Overview", Modifier.weight(1f).semantics { heading() }, color = VeloTheme.colors.backdrop.text,
                    style = VeloTheme.type.pageTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (wide) VeloButton(ExitTabFullScreen, onExit, enabled = enabled,
                    icon = rememberVectorPainter(Icons.Default.FullscreenExit), tag = "overview-full-screen-exit")
                else GlassIconButton(Icons.Default.FullscreenExit, ExitTabFullScreen, onExit,
                    Modifier.size(VeloTheme.sizes.control.coerceAtLeast(MinTouch)).testTag("overview-full-screen-exit"), enabled = enabled)
            }
        }
    }
}

/** Pick an upper corner only when its whole target fits away from dividers, pane handles and capsules. */
internal fun fullScreenExitCorner(
    width: Float, height: Float, edge: Float, inset: Float, dividerReach: Float, handleHalfWidth: Float, handleBottom: Float,
    panes: List<PaneRect>, floats: List<Rect>, capsules: CapsuleCorner?,
): CapsuleCorner? {
    fun fits(corner: CapsuleCorner, left: Float): Boolean {
        if (capsules == corner || width < edge + inset * 2 || height < edge + inset * 2) return false
        val target = Rect(left, inset, left + edge, inset + edge)
        if (floats.any { it.overlaps(target) }) return false
        return panes.any { pane ->
            val paneLeft = pane.left + if (pane.left > 0f) dividerReach else 0f
            val paneRight = pane.right - if (pane.right < width) dividerReach else 0f
            val paneBottom = pane.bottom - if (pane.bottom < height) dividerReach else 0f
            val middle = (pane.left + pane.right) / 2f
            pane.top <= 0f && paneLeft <= target.left && paneRight >= target.right && paneBottom >= target.bottom &&
                (handleHalfWidth == 0f || target.top >= handleBottom || target.right <= middle - handleHalfWidth || target.left >= middle + handleHalfWidth)
        }
    }
    return when {
        fits(CapsuleCorner.TopRight, width - inset - edge) -> CapsuleCorner.TopRight
        fits(CapsuleCorner.TopLeft, inset) -> CapsuleCorner.TopLeft
        else -> null
    }
}

@Composable
internal fun BoxScope.FullScreenPaneExit(
    visible: Boolean, window: WindowInfo, gap: Dp, handles: Boolean, capsules: CapsuleCorner?,
    onFocus: (Boolean) -> Unit, onExit: () -> Unit,
) {
    val rules = LocalPaneMoveRules.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val size = VeloTheme.sizes.control.coerceAtLeast(MinTouch)
    BoxWithConstraints(Modifier.matchParentSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        val corner = remember(window, w, h, density, rtl, capsules, size, gap, handles, rules) {
            with(density) {
                val floats = drawnFloating(window).map { f ->
                    val left = if (rtl) (1f - f.layerBox.x - f.layerBox.w) * w else f.layerBox.x * w
                    Rect(left, f.layerBox.y * h, left + f.layerBox.w * w, (f.layerBox.y + f.layerBox.h) * h)
                }
                val panes = if (window.layout == null && window.zoomed == null) listOf(PaneRect("", 0f, 0f, w, h))
                    else rules.paneRects(window, w, h, gap.toPx(), rtl)
                fullScreenExitCorner(w, h, size.toPx(), ExitInset.toPx(), 16.dp.toPx(),
                    if (handles) 24.dp.toPx() else 0f, PaneHandleStrip.toPx(), panes, floats, capsules)
            }
        }
        if (corner != null) AnimatedVisibility(visible, Modifier.align(corner.alignment()).padding(ExitInset),
            enter = fadeIn(tween(100)), exit = fadeOut(tween(180))) {
            VeloSurface(VeloTheme.colors.chrome) {
                if (visible) {
                    val reportFocus by rememberUpdatedState(onFocus)
                    DisposableEffect(Unit) { onDispose { reportFocus(false) } }
                    GlassIconButton(Icons.Default.FullscreenExit, ExitTabFullScreen, onExit,
                        Modifier.size(size).testTag("pane-full-screen-exit").onFocusChanged { reportFocus(it.isFocused) })
                } else Box(Modifier.size(size).glass(Capsule), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.FullscreenExit, null, Modifier.size(VeloTheme.sizes.icon), tint = VeloTheme.surface.onGlass)
                }
            }
        }
    }
}
