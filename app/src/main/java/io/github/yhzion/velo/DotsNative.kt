package io.github.yhzion.velo

import android.view.Surface

/**
 * JNI bridge to the core's drawing of the live caption's working dots (`native/src/sys/Dots.zig` through
 * libvelocore.so): three dots in the accent on the surface's backdrop, one lit after another, on a surface of their
 * own. The core owns the thread, the EGL context and the clock; the app hands a surface over and says when its two
 * colours change. Nothing of this goes through hwui, so the main thread and RenderThread are not woken for a step.
 * Use it through `ui/TabMarks.kt` (`CaptionDotsSurface`).
 */
object DotsNative {
    init {
        System.loadLibrary("velocore")
    }

    /**
     * Starts the dots on [surface], on a thread of its own: a frame at once, then one every [stepMs], the wave in
     * cycles of three [intervalMs], in [accentArgb] on [backdropArgb] (`Color.toArgb()` both). The core takes a
     * reference to the surface and gives it up when [stop] ends the drawing. Gives the handle [colours] and [stop]
     * take; 0 when the core could not start there, which leaves the surface alone.
     */
    @JvmStatic
    external fun start(surface: Surface, stepMs: Int, intervalMs: Int, accentArgb: Int, backdropArgb: Int): Long

    /** The dots in [accentArgb] on [backdropArgb] from the next step on. [handle] is [start]'s; nothing on 0. */
    @JvmStatic
    external fun colours(handle: Long, accentArgb: Int, backdropArgb: Int)

    /** Ends the drawing and gives the surface up before it returns; no frame is drawn on it after. Nothing on 0. */
    @JvmStatic
    external fun stop(handle: Long)
}
