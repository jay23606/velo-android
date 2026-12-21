package io.github.yhzion.velo.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.yhzion.velo.HostConnection
import io.github.yhzion.velo.ui.theme.VeloSurface
import io.github.yhzion.velo.ui.theme.VeloTheme
import io.github.yhzion.velo.ui.theme.SurfaceColors
import io.github.yhzion.velo.ui.theme.OverlayHost
import io.github.yhzion.velo.ui.theme.glass
import io.github.yhzion.velo.ui.theme.rounded
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What the viewer of a pane's images shows (#1274): the pane's images as the core lists them, which one is shown, and the
 * bitmaps read so far. The list is read once, as the viewer opens; the pixels are read from the terminal's storage as
 * each is shown, by [list] and [pixels], which block and so run on [io].
 */
@Stable
internal class TerminalImageViewerState(
    private val list: () -> TerminalImageList?,
    private val pixels: (TerminalImage, Int) -> ByteArray?,
    private val io: CoroutineDispatcher = Dispatchers.Default,
) {
    var entries by mutableStateOf<List<TerminalImageEntry>>(emptyList())
        private set

    /** The entry shown; -1 before the list was read. */
    var index by mutableStateOf(-1)
        private set

    /** True once the list was read and holds the image the viewer opened on. */
    var opened by mutableStateOf(false)
        private set

    /** The image shown, whole; null until its pixels come and while another loads. */
    var bitmap by mutableStateOf<Bitmap?>(null)
        private set

    /** The image [bitmap] holds, if any. */
    private var shown: TerminalImage? = null

    /** The filmstrip's thumbnails, by image. */
    val thumbs = mutableStateMapOf<TerminalImage, Bitmap>()

    val current: TerminalImageEntry? get() = entries.getOrNull(index)
    val hasPrevious: Boolean get() = index > 0
    val hasNext: Boolean get() = index < entries.lastIndex

    /**
     * Reads the list and stands on [image], with its pixels: false when the pane's images no longer hold it or its
     * pixels are gone, so there is nothing to show.
     */
    suspend fun open(image: TerminalImage): Boolean {
        val read = withContext(io) { list() } ?: return false
        val at = read.indexOf(image)
        if (at < 0) return false
        val first = withContext(io) { TerminalImagePixels.parse(pixels(image, ImageViewerMath.MAX_SIDE_PX))?.bitmap() }
            ?: return false
        entries = read.images
        index = at
        bitmap = first
        shown = image
        opened = true
        return true
    }

    /**
     * Shows the current entry's pixels, unless they are the ones shown. An image the terminal no longer holds leaves
     * the list and its neighbour shows; false when nothing is left to show.
     */
    suspend fun show(): Boolean {
        val entry = current ?: return false
        if (bitmap != null && shown == entry.image) return true
        bitmap = null
        val made =
            withContext(io) { TerminalImagePixels.parse(pixels(entry.image, ImageViewerMath.MAX_SIDE_PX))?.bitmap() }
        if (made != null) {
            bitmap = made
            shown = entry.image
            return true
        }
        entries = entries.filterIndexed { at, _ -> at != index }
        if (entries.isEmpty()) return false
        index = index.coerceAtMost(entries.lastIndex)
        return show()
    }

    /** Reads the thumbnails of the entries that have none. */
    suspend fun thumbnails() {
        for (entry in entries) {
            if (entry.image in thumbs) continue
            val thumb = withContext(io) {
                TerminalImagePixels.parse(pixels(entry.image, ImageViewerMath.THUMB_SIDE_PX))?.bitmap()
            } ?: continue
            thumbs[entry.image] = thumb
        }
    }

    fun moveTo(at: Int): Boolean {
        if (at !in entries.indices) return false
        index = at
        bitmap = null
        return true
    }

    fun moveToPrevious() = moveTo(index - 1)
    fun moveToNext() = moveTo(index + 1)

    /** Lets go of the bitmaps: the viewer closed. */
    fun clear() {
        thumbs.clear()
        bitmap = null
        shown = null
    }
}

/**
 * The viewer over a pane, for the [image] a tap opened ([PaneSurfaceView.onImage]): the image fitted to the screen, with
 * the pane's other images as a filmstrip under it (#1274, docs/superpowers/specs/2026-12-21-terminal-image-viewer-design.md).
 * A pinch, a double tap or the keyboard's + and - zoom to where one pixel of the image is one of the screen, and a
 * finger pans a zoomed image. At the fit size a sideways swipe shows the previous or the next image and a swipe down
 * closes, as do Back, Escape and the close button. The pane's terminal is left as it was. It is one of the app's
 * overlay windows ([OverlayHost]), black from edge to edge. Closes at once when the terminal no longer holds [image]
 * or its pixels.
 */
@Composable
internal fun TerminalImageViewer(conn: HostConnection, block: String, image: TerminalImage, onClose: () -> Unit) {
    val state = remember(conn, block, image) {
        TerminalImageViewerState(
            list = { TerminalImageList.parse(conn.imageList(block)) },
            pixels = { key, side -> conn.imagePixels(block, key.id, key.generation, side) },
        )
    }
    DisposableEffect(state) { onDispose { state.clear() } }
    LaunchedEffect(state) { if (!state.open(image)) onClose() }
    LaunchedEffect(state.opened, state.index) { if (state.opened && !state.show()) onClose() }
    LaunchedEffect(state.opened, state.entries) { if (state.opened) state.thumbnails() }
    OverlayHost(onDismissRequest = onClose, closesOnTapOutside = false, backdrop = Color.Black) {
        VeloSurface(VeloTheme.colors.overlay) { ImageViewerScreen(state, onClose) }
    }
}

@Composable
private fun ImageViewerScreen(state: TerminalImageViewerState, onClose: () -> Unit) {
    val overlay = VeloTheme.colors.overlay
    val density = LocalDensity.current.density
    val focus = remember { FocusRequester() }
    val entry = state.current
    // Each image starts fitted; zoom and pan are its own.
    var zoom by remember(entry) { mutableStateOf(1f) }
    var pan by remember(entry) { mutableStateOf(Offset.Zero) }
    // How far a finger dragged a fitted image, which springs back or changes the image.
    var pull by remember(entry) { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthDp = constraints.maxWidth / density
        val heightDp = constraints.maxHeight / density
        val viewportDp = heightDp - ImageViewerMath.TOP_BAR_DP - ImageViewerMath.FILMSTRIP_DP
        val fit = ImageViewerMath.fitScale(widthDp, viewportDp, entry?.w ?: 0, entry?.h ?: 0)
        val most = ImageViewerMath.maxZoom(fit, density)

        // Zoom and pan in px of the surface; at the fit size the image is centred and still. A zoom that comes back
        // within a hair of the fit size is the fit size: steps of a quarter do not land on it exactly.
        fun place(at: Float, x: Float, y: Float) {
            zoom = at.coerceIn(1f, most)
            if (zoom < ImageViewerMath.AT_FIT || entry == null) {
                zoom = 1f
                pan = Offset.Zero
                return
            }
            val limitX = ImageViewerMath.panLimit(entry.w * fit * zoom * density, widthDp * density)
            val limitY = ImageViewerMath.panLimit(entry.h * fit * zoom * density, viewportDp * density)
            val (cx, cy) = ImageViewerMath.clampPan(x, y, limitX, limitY)
            pan = Offset(cx, cy)
        }

        // A key zooms by a step about the middle of the viewport.
        fun zoomByKeys(closer: Boolean) {
            val step = if (closer) ImageViewerMath.KEY_ZOOM_STEP else 1f / ImageViewerMath.KEY_ZOOM_STEP
            place(zoom * step, pan.x * step, pan.y * step)
        }
        Box(
            Modifier.fillMaxSize().background(Color.Black).focusRequester(focus).focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || entry == null) false else when (event.key) {
                        Key.DirectionLeft -> state.moveToPrevious()
                        Key.DirectionRight -> state.moveToNext()
                        Key.Escape -> {
                            onClose(); true
                        }

                        Key.Plus, Key.Equals -> {
                            zoomByKeys(closer = true); true
                        }

                        Key.Minus -> {
                            zoomByKeys(closer = false); true
                        }

                        else -> false
                    }
                }.testTag("image-viewer")
        ) {

            // The top bar: where in the list the image is, how far it is zoomed, and the way out.
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().height(ImageViewerMath.TOP_BAR_DP.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val count = state.entries.size
                Text(
                    "${state.index + 1} / $count",
                    Modifier.padding(start = 12.dp).testTag("image-position")
                        .semantics { contentDescription = "Image ${state.index + 1} of $count" },
                    color = overlay.text,
                    style = VeloTheme.type.bodyStrong
                )
                ImageViewerMath.zoomLabel(zoom, most)?.let { label ->
                    Box(
                        Modifier.padding(start = 12.dp).height(26.dp).glass(overlay, CircleShape, VeloTheme.sizes.edge)
                            .padding(horizontal = 11.dp, vertical = 3.dp)
                            .testTag("image-zoom"), contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = overlay.text, style = VeloTheme.type.caption)
                    }
                }
                Spacer(Modifier.weight(1f))
                ViewerButton(overlay, "Close image viewer", "image-close", onClose) {
                    Icon(Icons.Default.Close, null, Modifier.size(VeloTheme.sizes.iconSmall), tint = overlay.text)
                }
            }

            // The image, between the top bar and the filmstrip; nothing of a zoomed image draws outside.
            Box(
                Modifier.align(Alignment.TopStart).fillMaxWidth()
                    .offset { IntOffset(0, (ImageViewerMath.TOP_BAR_DP * density).roundToInt()) }
                    .height(viewportDp.dp).clipToBounds()
                    .pointerInput(entry, fit, most) {
                        viewerGestures(
                            maxZoom = { most },
                            shown = { zoom to pan },
                            place = { at, x, y -> place(at, x, y) },
                            pull = { pull = it },
                            doubleTap = { fromCentre ->
                                if (zoom > 1f) place(1f, 0f, 0f)
                                else if (most > ImageViewerMath.AT_FIT) {
                                    val (x, y) = ImageViewerMath.zoomPan(fromCentre.x to fromCentre.y, most)
                                    place(most, x, y)
                                }
                            },
                            swipe = { dx, dy ->
                                when (ImageViewerMath.swipe(dx, dy)) {
                                    ImageViewerMath.Swipe.None -> Unit
                                    ImageViewerMath.Swipe.Previous -> state.moveToPrevious()
                                    ImageViewerMath.Swipe.Next -> state.moveToNext()
                                    ImageViewerMath.Swipe.Close -> onClose()
                                }
                            },
                        )
                    }.testTag("image-viewport")
            ) {
                val bitmap = state.bitmap
                if (bitmap != null && entry != null && fit > 0f) {
                    Image(
                        bitmap.asImageBitmap(),
                        null,
                        Modifier.align(Alignment.Center).size((entry.w * fit).dp, (entry.h * fit).dp)
                            .clip(rounded(10.dp))
                            .graphicsLayer {
                                scaleX = zoom; scaleY = zoom; translationX = pan.x + pull.x; translationY =
                                pan.y + pull.y
                            }.testTag("image-shown"),
                        contentScale = androidx.compose.ui.layout.ContentScale.FillBounds
                    )
                } else if (entry != null) {
                    CircularProgressIndicator(
                        Modifier.align(Alignment.Center).size(32.dp).testTag("image-loading"),
                        color = overlay.accent,
                        strokeWidth = 3.dp
                    )
                }
                ViewerButton(
                    overlay,
                    "Previous image",
                    "image-previous",
                    { state.moveToPrevious() },
                    Modifier.align(Alignment.CenterStart).padding(start = 4.dp),
                    enabled = state.hasPrevious
                ) {
                    Icon(Icons.Default.ChevronLeft, null, Modifier.size(VeloTheme.sizes.iconSmall), tint = overlay.text)
                }
                ViewerButton(
                    overlay,
                    "Next image",
                    "image-next",
                    { state.moveToNext() },
                    Modifier.align(Alignment.CenterEnd).padding(end = 4.dp),
                    enabled = state.hasNext
                ) {
                    Icon(
                        Icons.Default.ChevronRight,
                        null,
                        Modifier.size(VeloTheme.sizes.iconSmall),
                        tint = overlay.text
                    )
                }
            }

            // The filmstrip: every image of the list, the shown one ringed; it scrolls to keep that one in view.
            val strip = rememberLazyListState()
            LaunchedEffect(state.index, state.entries) { if (state.index >= 0) strip.animateScrollToItem(state.index) }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(ImageViewerMath.FILMSTRIP_DP.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black))),
                contentAlignment = Alignment.Center
            ) {
                LazyRow(
                    state = strip,
                    modifier = Modifier.fillMaxWidth().height(ImageViewerMath.FILMSTRIP_DP.dp)
                        .testTag("image-filmstrip"),
                    contentPadding = PaddingValues(
                        horizontal = ((widthDp - ImageViewerMath.THUMB_DP) / 2f).coerceAtLeast(
                            0f
                        ).dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(ImageViewerMath.THUMB_GAP_DP.dp)
                ) {
                    itemsIndexed(state.entries, key = { _, e -> "${e.id}:${e.generation}" }) { at, e ->
                        val shown = at == state.index
                        Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(ImageViewerMath.THUMB_DP.dp).clip(rounded(9.dp))
                                    .then(
                                        if (shown) Modifier.border(
                                            2.6.dp,
                                            overlay.accent,
                                            rounded(9.dp)
                                        ) else Modifier
                                    )
                                    .background(overlay.glass)
                                    .clickable(role = Role.Button) { state.moveTo(at) }.testTag("image-thumb-$at")
                                    .semantics {
                                        contentDescription = "Image ${at + 1}" + if (shown) ", shown" else ""
                                    }) {
                                state.thumbs[e.image]?.let {
                                    Image(
                                        it.asImageBitmap(),
                                        null,
                                        Modifier.fillMaxSize(),
                                        alpha = if (shown) 1f else 0.5f
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // The keys are the viewer's while it stands.
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** A round glass control of the viewer: [sizeDp] to look at, in a 48 dp square to touch. One that does nothing now is dimmed. */
@Composable
private fun ViewerButton(
    colors: SurfaceColors,
    description: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    sizeDp: Dp = 40.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag)
            .semantics { contentDescription = description }, contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(sizeDp).alpha(if (enabled) 1f else 0.32f).glass(colors, CircleShape, VeloTheme.sizes.edge),
            contentAlignment = Alignment.Center
        ) { content() }
    }
}

private fun centroidOf(pointers: List<androidx.compose.ui.input.pointer.PointerInputChange>): Offset {
    var x = 0f
    var y = 0f
    for (p in pointers) {
        x += p.position.x
        y += p.position.y
    }
    return Offset(x / pointers.size, y / pointers.size)
}

private fun spanOf(pointers: List<androidx.compose.ui.input.pointer.PointerInputChange>): Float {
    var span = 0f
    for (i in pointers.indices) for (j in i + 1 until pointers.size) span =
        maxOf(span, (pointers[i].position - pointers[j].position).getDistance())
    return span
}

/**
 * The viewer's gestures on its image. A finger that moves past the touch slop pans a zoomed image; at the fit size it
 * only pulls, and how it is let go says ([swipe], in dp) whether the image changes or the viewer closes. Two fingers
 * zoom between the fit size and [maxZoom], and pan with their centre. A tap that comes back within the double-tap time
 * and slop of the last one is a [doubleTap], at its place from the viewport's centre in px.
 */
private suspend fun PointerInputScope.viewerGestures(
    maxZoom: () -> Float,
    shown: () -> Pair<Float, Offset>,
    place: (zoom: Float, x: Float, y: Float) -> Unit,
    pull: (Offset) -> Unit,
    doubleTap: (fromCentre: Offset) -> Unit,
    swipe: (dx: Float, dy: Float) -> Unit,
) {
    // Two taps count as one double tap when the second lands about where the first did.
    val doubleTapSlop = viewConfiguration.touchSlop * 2f
    var lastTapAt = 0L
    var lastTap = Offset.Zero
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        var pastSlop = false
        var pinched = false
        var panned = false
        var startZoom = 1f
        var startPan = Offset.Zero
        var startCentre = down.position
        var startSpan = 1f
        var drag = Offset.Zero
        var upAt = down.uptimeMillis
        var up = down.position
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) {
                val last = event.changes.first()
                upAt = last.uptimeMillis
                up = last.position
                break
            }
            if (pressed.size > 1) {
                if (!pinched) {
                    pinched = true
                    val (z, p) = shown()
                    startZoom = z
                    startPan = p
                    startCentre = centroidOf(pressed)
                    startSpan = spanOf(pressed)
                }
                val shift = centroidOf(pressed) - startCentre
                place(startZoom * spanOf(pressed) / startSpan, startPan.x + shift.x, startPan.y + shift.y)
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            } else {
                val change = pressed.first()
                drag = change.position - down.position
                if (!pastSlop && (abs(drag.x) > slop || abs(drag.y) > slop)) {
                    pastSlop = true
                    val (z, p) = shown()
                    startPan = p
                    panned = z > ImageViewerMath.AT_FIT
                }
                if (pastSlop) {
                    if (panned) place(shown().first, startPan.x + drag.x, startPan.y + drag.y) else pull(drag)
                    change.consume()
                }
            }
        }
        pull(Offset.Zero)
        if (pinched) return@awaitEachGesture
        if (!pastSlop) {
            val twice =
                upAt - lastTapAt <= viewConfiguration.doubleTapTimeoutMillis && (up - lastTap).getDistance() <= doubleTapSlop
            if (twice) {
                lastTapAt = 0L
                doubleTap(up - Offset(size.width / 2f, size.height / 2f))
            } else {
                lastTapAt = upAt
                lastTap = up
            }
        } else if (!panned) {
            swipe(drag.x / density, drag.y / density)
        }
    }
}
