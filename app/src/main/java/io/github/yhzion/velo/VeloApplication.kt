package io.github.yhzion.velo

import android.app.Application
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.AndroidComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import java.util.Collections
import java.util.IdentityHashMap

/**
 * One [T] for the whole process, made on first use and handed to every owner (an activity
 * instance). It is destroyed when an owner leaves for good and no other owner holds it; the
 * next owner then gets a new one. An owner that leaves to be made again keeps it alive, so
 * the next instance finds it as it was. Main thread only.
 */
class PerProcess<T : Any>(private val create: () -> T, private val destroy: (T) -> Unit) {
    private var value: T? = null
    private val owners: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())

    /** The shared value, for [owner] to use until it calls [release]. */
    fun acquire(owner: Any): T {
        owners += owner
        return value ?: create().also { value = it }
    }

    /**
     * [owner] is gone. [forGood] is whether it will not come back (the activity is finishing),
     * as opposed to being recreated. A finishing activity may report this after its successor
     * has already acquired the value: then the successor keeps it.
     */
    fun release(owner: Any, forGood: Boolean) {
        if (!owners.remove(owner)) return
        if (forGood && owners.isEmpty()) {
            value?.let(destroy)
            value = null
        }
    }

    /** Runs [block] on the shared value while an owner holds it; nothing runs once [release] destroyed it. */
    fun ifHeld(block: (T) -> Unit) {
        value?.let(block)
    }
}

/**
 * The process. It owns the one [AppController], and with it the one connection per saved
 * remote: however often the activity is started or recreated, the servers see one client.
 */
class VeloApplication : Application() {
    val controller = PerProcess(create = { AppController(this, appIsDark = appearance.isDark) }, destroy = AppController::destroy)

    internal var appearance by mutableStateOf(DarkAppearance)
        private set

    override fun onCreate() {
        super.onCreate()
        // Compose UI 1.13.0, after each scroll with the screen not in touch mode (a keyboard in use), sends an
        // accessibility-focused event for the node with input focus. TalkBack takes it as focus the app moved, so it
        // leaves the item it was reading for that node, which may be far up the list (#199). Keep TalkBack's place.
        // The flag is meant to let a screen reader follow keyboard focus to an item a scroll brings into view, but on
        // 1.13.0 Tab to a control below the screen is silent with it on or off (#220), so turning it off loses nothing.
        // When a Compose update makes ScrollFocusEventTest's test of Compose's default fail, decide this line again.
        @OptIn(ExperimentalComposeUiApi::class)
        AndroidComposeUiFlags.isScrollAccessibilityFocusEventEnabled = false

        // Before any activity or service acquires the controller: Tailnet.controlSettings writes
        // to the same store, after which a fresh install looks like an upgrade.
        publish(applyAppColorScheme(AppColorScheme.initialize(this)))
    }

    /** Main thread. Only an explicit choice writes. A rejected commit leaves both modes alone. */
    internal fun selectAppColorScheme(settings: Settings, scheme: AppColorScheme): Boolean {
        // The displayed Dark fallback may have no saved choice yet.
        if (scheme == appearance.scheme) {
            return settings.savedAppColorScheme == scheme || settings.saveAppColorScheme(scheme)
        }
        if (!settings.saveAppColorScheme(scheme)) return false
        publish(applyAppColorScheme(scheme))
        return true
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshAppearance()
    }

    // Releasing a package override can itself deliver a later configuration. Never feed that
    // callback back into UiModeManager or infer the system mode from a still-overridden context.
    internal fun refreshAppearance() {
        val scheme = appearance.scheme
        if (scheme == AppColorScheme.Auto) publish(scheme.resolveAppearance())
    }

    /**
     * Sets [appearance] and has the controller, while an owner holds it, tell every core the palette of that
     * appearance's slot (#1116). A core that connects later is given it with its other settings.
     */
    private fun publish(value: AppAppearance) {
        appearance = value
        controller.ifHeld { it.appearanceChanged(value) }
    }
}
