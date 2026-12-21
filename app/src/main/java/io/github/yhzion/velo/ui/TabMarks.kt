package io.github.yhzion.velo.ui

import android.os.SystemClock
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import io.github.yhzion.velo.DotsNative
import io.github.yhzion.velo.ui.theme.VeloTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop

/**
 * The offline mark drawn at the end of a disconnected tab's row or caption. A screen reader hears
 * [description]; null is for a row whose second line says it.
 */
@Composable
internal fun OfflineMark(
    markHeight: Dp = VeloTheme.sizes.statusIcon,
    description: String? = TabIndicator.Offline.description,
    modifier: Modifier = Modifier,
) {
    Icon(Icons.Default.CloudOff, description, modifier.size(markHeight), tint = VeloTheme.surface.secondary)
}

/**
 * The activity mark at the end of a caption ([TabCaption]) or a minimized pane's capsule ([MinimizedPanes]): three
 * working dots, a waiting dot, or the offline mark ([RowMark]). [unit] is one board unit beside the text (scaled by
 * [scale] for larger captions). When [spoken] is true, each mark carries its own screen-reader description; false
 * leaves it silent for a container that says the status itself. [dotsBackdrop], when set, draws the working dots on
 * their own opaque surface.
 */
@Composable
internal fun CaptionActivityMark(
    mark: RowMark?,
    indicator: TabIndicator?,
    unit: Dp,
    tag: String,
    scale: Float = 1f,
    spoken: Boolean = true,
    dotsBackdrop: Color? = null,
) {
    when (mark) {
        RowMark.Working -> WorkingDots(
            unit * 4,
            unit * 3,
            Modifier.testTag("$tag-working"),
            description = if (spoken) indicator?.description ?: TabIndicator.Working.description else null,
            surfaceBackdrop = dotsBackdrop,
        )
        RowMark.Waiting -> Box(
            Modifier.testTag("$tag-attention").size(unit * 8).background(VeloTheme.surface.warning, CircleShape)
                .then(if (spoken) Modifier.semantics { contentDescription = indicator?.description.orEmpty() } else Modifier),
        )
        RowMark.Offline -> OfflineMark(
            VeloTheme.sizes.statusIcon * scale,
            description = if (spoken) TabIndicator.Offline.description else null,
            modifier = Modifier.testTag("$tag-offline"),
        )
        null -> Unit
    }
}

/** How often the working dots' phase is read, in ms: about fifteen times a second. The crossfade between two dots takes [DotIntervalMs], 220 ms, so it has about three steps. */
internal const val DotStepMs = 66

/** The working dots' phase at [uptimeMs] of the clock: 0 to 3 over a cycle of three [DotIntervalMs], the dot the wave is on. */
internal fun dotPhase(uptimeMs: Long): Float = (uptimeMs % (3L * DotIntervalMs)).toFloat() / DotIntervalMs

/**
 * The working mark as the Sidebar and Pane boards draw it: three dots [dot] across, [gap] apart, in
 * the accent, lit one after another. A screen reader hears [description] once for all three; null
 * is for a row whose second line says it.
 *
 * In the live caption [surfaceBackdrop] is the solid colour behind the mark: the core draws the dots there on a
 * surface of their own ([CaptionDotsSurface]), so only that surface takes a new buffer. Scrolling rows and
 * overview cards draw into the window's canvas, by the same places and the same alpha curve.
 */
@Composable
internal fun WorkingDots(
    dot: Dp, gap: Dp, modifier: Modifier = Modifier, description: String? = TabIndicator.Working.description,
    surfaceBackdrop: Color? = null,
) {
    val accent = VeloTheme.surface.accent
    val mark = modifier.size(dot * 3 + gap * 2, dot).clearAndSetSemantics { if (description != null) contentDescription = description }
    if (surfaceBackdrop != null) {
        // Keep the accessible mark on the row, not on the native view inside it.
        Box(mark) { CaptionDotsSurface(Modifier.matchParentSize(), accent, surfaceBackdrop) }
        return
    }
    val phase by produceState(0f) {
        while (true) {
            value = dotPhase(SystemClock.uptimeMillis())
            delay(DotStepMs.toLong())
        }
    }
    Canvas(mark) {
        // Each dot as high as the mark, the first at its left edge and the last at its right: where the core
        // puts them on the live caption's surface (`place` in native/src/sys/Dots.zig).
        val radius = size.height / 2
        val step = (size.width - size.height) / 2
        repeat(3) { index -> drawCircle(accent.copy(alpha = workingDotAlpha(phase, index)), radius, Offset(radius + index * step, radius)) }
    }
}

/**
 * A small opaque SurfaceView behind the window, which the core draws on a thread of its own ([DotsNative]): menus and
 * notices still draw over it. The drawing ends, and the core gives the surface up, when the onSurface coroutine is
 * cancelled, as it is when the surface is destroyed, including on backgrounding.
 */
@Composable
private fun CaptionDotsSurface(modifier: Modifier, accent: Color, backdrop: Color) {
    val accentArgb by rememberUpdatedState(accent.toArgb())
    val backdropArgb by rememberUpdatedState(backdrop.toArgb())
    AndroidExternalSurface(modifier) {
        onSurface { surface, _, _ ->
            // Each value goes by its parameter's name: the two times and the two colours share a type.
            val stepMs = DotStepMs
            val intervalMs = DotIntervalMs
            val handle = DotsNative.start(surface, stepMs, intervalMs, accentArgb, backdropArgb)
            if (handle == 0L) return@onSurface
            try {
                snapshotFlow { accentArgb to backdropArgb }.drop(1).collect { DotsNative.colours(handle, accentArgb, backdropArgb) }
            } finally {
                DotsNative.stop(handle)
            }
        }
    }
}
