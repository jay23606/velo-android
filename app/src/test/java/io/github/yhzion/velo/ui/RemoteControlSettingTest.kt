package io.github.yhzion.velo.ui

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.AppController
import io.github.yhzion.velo.FakeKeySoundCore
import io.github.yhzion.velo.HostStore
import io.github.yhzion.velo.Settings
import io.github.yhzion.velo.ShadowTailnetNative
import io.github.yhzion.velo.core.ConnectionEnds
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.FakeSettingsHost
import io.github.yhzion.velo.fidelity.HostActivityRule
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import io.github.yhzion.velo.ui.theme.OverlayLayer
import io.github.yhzion.velo.ui.theme.OverlayLayerBox
import io.github.yhzion.velo.ui.theme.UiSize
import io.github.yhzion.velo.ui.theme.VeloTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A saved remote's "Links and questions from Rex" (#557, where #546 had one switch for every remote): off until the
 * person turns it on in the remote's details, kept on this phone by the remote's id, and this remote's core alone
 * hears each change (`setting{remoteControl}`). The toggle happens in the details of a remote that is not the one
 * drawn, and a connection that starts later hears the saved value of its own remote alone, on or off: another saved
 * remote whose switch is off hears nothing of it, not even when this remote's is turned on. The three switches for
 * every remote on the Settings page are tested beside it: Programs may copy (#650), which every core hears
 * ([programsMayCopyIsOffUntilThePersonTurnsItOnAndEveryCoreHearsIt]), and sound and the microphone (#1289), which
 * stay on this phone ([soundAndTheMicrophoneAreOffUntilThePersonTurnsEachOnAndNoCoreHearsIt]).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h894dp-420dpi",
    shadows = [ShadowVeloCore::class, ShadowTailnetNative::class], instrumentedPackages = [CorePackage])
class RemoteControlSettingTest {
    private val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(HostActivityRule()).around(compose)
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var app: AppController
    private val url = "https://peer.example.ts.net"
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @After fun close() {
        if (::app.isInitialized) app.destroy()
        ConnectionEnds.forget(url)
        ConnectionEnds.forget("http://192.0.2.42")
        ConnectionEnds.forget("http://192.0.2.43")
    }

    private fun appPrefs() = context.getSharedPreferences("velo", Context.MODE_PRIVATE)

    @Test fun theSwitchIsOffUntilThePersonTurnsItOnAndThisRemotesCoreAloneHearsIt() {
        app = AppController(context, FakeRailRules(), FakeRailTapJudges()::make, FakeRailShake(), FakeKeySoundCore())
        app.addRemote("example-label", url)
        val remote = app.saved.single()
        val conn = checkNotNull(app.connectionOf(remote))
        val itsCore = ShadowVeloCore.starts.last()
        val panelFor = mutableStateOf(remote)
        compose.setContent { VeloTheme(UiSize.Medium) { RemoteDetailsPanel(app, panelFor.value) {} } }
        compose.onNodeWithTag("remote-details-open-links-label", useUnmergedTree = true).assertTextEquals(REMOTE_OPEN_LINKS)
        compose.onNodeWithTag("remote-details-open-links-caption", useUnmergedTree = true).assertTextEquals(REMOTE_OPEN_LINKS_LINE)
        compose.onNodeWithTag("remote-details-open-links-row").assertIsOff()
        // Off, the app answers a request of this remote itself even if its core let one through ([urlOpenStop]).
        assertFalse(app.store.openLinks(remote.id))
        assertFalse(conn.openLinks)
        ShadowVeloCore.commands.clear()
        conn.receiveUrlOpen(conn, UrlOpenRequest("call:1", "https://example.com/"))
        idle()
        assertTrue(ShadowVeloCore.commands.any { "\"op\":\"urlOpened\"" in it && "\"outcome\":\"off\"" in it })

        // A second saved remote, whose switch stays off, while the first stays the one drawn: the panel
        // toggled below is a remote that is not the active one.
        app.addRemote("another-example", "http://192.0.2.42")
        idle()
        val other = app.saved.last()
        val otherConn = checkNotNull(app.connectionOf(other))
        val otherCore = ShadowVeloCore.starts.last()
        assertTrue(otherCore != itsCore)
        assertEquals(remote.id, app.activeRemote?.id)
        // A connection hears its own remote's saved switch at its start: this one heard off, from the
        // store, before any panel was touched.
        val itsStart = checkNotNull(ShadowVeloCore.commandsByCore[otherCore]).first { "\"key\":\"remoteControl\"" in it }
        assertTrue("\"key\":\"remoteControl\",\"value\":false" in itsStart)

        // This remote's panel, then, while the first stays the one drawn.
        panelFor.value = other
        compose.waitForIdle()
        ShadowVeloCore.commands.clear()
        ShadowVeloCore.commandsByCore.clear()
        compose.onNodeWithTag("remote-details-open-links-row").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("remote-details-open-links-row").assertIsOn()
        assertTrue(app.store.openLinks(other.id))
        assertTrue(otherConn.openLinks)
        // This remote's core heard it: on, it declares the action. The drawn remote's core, and every
        // other connection, heard nothing of this remote's switch at all.
        assertTrue(ShadowVeloCore.commandsByCore[otherCore].orEmpty().any { "\"key\":\"remoteControl\",\"value\":true" in it })
        assertFalse(ShadowVeloCore.commandsByCore[itsCore].orEmpty().any { "\"key\":\"remoteControl\"" in it })

        // On, with the workspace on screen, the app hands a request of this remote to the workspace
        // and answers nothing itself.
        app.resumedActivities++
        val taken = mutableListOf<String>()
        app.urlOpenTaker = { _, request -> taken += request.call }
        ShadowVeloCore.commands.clear()
        otherConn.receiveUrlOpen(otherConn, UrlOpenRequest("call:2", "https://example.com/"))
        assertEquals(listOf("call:2"), taken)
        assertFalse(ShadowVeloCore.commands.any { "\"op\":\"urlOpened\"" in it })
        app.urlOpenTaker = null
        app.resumedActivities--

        // A connection that starts while another remote is on still hears its own remote's value, not
        // the on one's: a third remote, off, starts now and its core hears off.
        app.addRemote("third-example", "http://192.0.2.43")
        idle()
        val third = app.saved.last()
        assertFalse(app.store.openLinks(third.id))
        val thirdCore = ShadowVeloCore.starts.last()
        val thirdStart = checkNotNull(ShadowVeloCore.commandsByCore[thirdCore]).first { "\"key\":\"remoteControl\"" in it }
        assertTrue("\"key\":\"remoteControl\",\"value\":false" in thirdStart)
        // And the switched-on remote's own next connection hears on: disconnect it, connect it again.
        app.disconnectRemote(other.id)
        app.connectRemote(other.id)
        idle()
        val reconnected = checkNotNull(app.connectionOf(other))
        val reconnectedCore = ShadowVeloCore.starts.last()
        assertTrue(reconnectedCore != otherCore)
        val onStart = checkNotNull(ShadowVeloCore.commandsByCore[reconnectedCore]).first { "\"key\":\"remoteControl\"" in it }
        assertTrue("\"key\":\"remoteControl\",\"value\":true" in onStart)
        assertTrue(reconnected.openLinks)

        // Kept on this phone by the remote's id: a restarted app reads it back. The other remotes are
        // off, and their connections read that off.
        assertTrue(HostStore(appPrefs()).openLinks(other.id))
        assertFalse(app.store.openLinks(remote.id))
        assertFalse(app.store.openLinks(third.id))
        assertFalse(checkNotNull(app.connectionOf(remote)).openLinks)

        // Off again: this remote's core hears it alone, as it heard the turn on.
        ShadowVeloCore.commands.clear()
        ShadowVeloCore.commandsByCore.clear()
        compose.onNodeWithTag("remote-details-open-links-row").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("remote-details-open-links-row").assertIsOff()
        assertFalse(app.store.openLinks(other.id))
        assertFalse(reconnected.openLinks)
        assertTrue(checkNotNull(ShadowVeloCore.commandsByCore[reconnectedCore]).any { "\"key\":\"remoteControl\",\"value\":false" in it })
        assertFalse(ShadowVeloCore.commandsByCore[itsCore].orEmpty().any { "\"key\":\"remoteControl\"" in it })
        assertFalse(ShadowVeloCore.commandsByCore[thirdCore].orEmpty().any { "\"key\":\"remoteControl\"" in it })
    }

    @Test fun programsMayCopyIsOffUntilThePersonTurnsItOnAndEveryCoreHearsIt() = programCopy(savedOn = false)

    @Test fun programsMayCopyAlreadyEnabledOpensWithoutPushing() = programCopy(savedOn = true)

    private fun programCopy(savedOn: Boolean) {
        if (savedOn) {
            val context = ApplicationProvider.getApplicationContext<Application>()
            Settings(context.getSharedPreferences("fidelity-settings", Context.MODE_PRIVATE)).saveProgramCopy(true)
        }
        val pushed = mutableListOf<Pair<String, Any>>()
        val fake = showRemoteHosts(pushed)
        assertTrue(pushed.isEmpty())
        compose.onNodeWithTag("remotes-program-copy-note").performScrollTo().assertTextEquals(REMOTE_PROGRAM_COPY_NOTE)
        assertEquals(savedOn, fake.settings.programCopy)
        val copy = compose.onNodeWithTag("remotes-program-copy-row").performScrollTo()
        compose.onNodeWithTag("remotes-program-copy-label", useUnmergedTree = true).assertTextEquals(REMOTE_PROGRAM_COPY)
        compose.onNodeWithTag("remotes-program-copy-caption", useUnmergedTree = true).assertTextEquals(REMOTE_PROGRAM_COPY_LINE)
        if (savedOn) {
            copy.assertIsOn().performClick()
            compose.waitForIdle()
            copy.assertIsOff()
            assertEquals(listOf<Pair<String, Any>>("programCopy" to false), pushed)
            return
        }
        copy.assertIsOff().performClick()
        compose.waitForIdle()
        copy.assertIsOn()
        assertTrue(fake.settings.programCopy)
        // Every core hears it: the same one setting goes out of the app's own hand.
        assertEquals(listOf<Pair<String, Any>>("programCopy" to true), pushed)
        // Kept: the next start reads it back.
        assertTrue(Settings(fake.context.getSharedPreferences("fidelity-settings", android.content.Context.MODE_PRIVATE)).programCopy)

        copy.performClick()
        compose.waitForIdle()
        copy.assertIsOff()
        assertFalse(fake.settings.programCopy)
        assertFalse(Settings(fake.context.getSharedPreferences("fidelity-settings", android.content.Context.MODE_PRIVATE)).programCopy)
        assertEquals(listOf<Pair<String, Any>>("programCopy" to true, "programCopy" to false), pushed)
    }

    @Test fun soundAndTheMicrophoneAreOffUntilThePersonTurnsEachOnAndNoCoreHearsIt() {
        val pushed = mutableListOf<Pair<String, Any>>()
        val fake = showRemoteHosts(pushed)
        val sound = "remotes-program-sound"
        val microphone = "remotes-program-microphone"
        compose.onNodeWithTag("$sound-caption", useUnmergedTree = true).assertTextEquals(REMOTE_PROGRAM_SOUND_LINE)
        compose.onNodeWithTag("$microphone-caption", useUnmergedTree = true).assertTextEquals(REMOTE_PROGRAM_MICROPHONE_LINE)

        // The rows, the settings the app reads and what the next start reads back all say the same.
        fun assertSaved(step: String, speakerOn: Boolean, microphoneOn: Boolean) {
            for ((tag, on) in listOf(sound to speakerOn, microphone to microphoneOn)) {
                val row = compose.onNodeWithTag("$tag-row")
                if (on) row.assertIsOn() else row.assertIsOff()
            }
            val restarted = Settings(fake.context.getSharedPreferences("fidelity-settings", Context.MODE_PRIVATE))
            for (settings in listOf(fake.settings, restarted)) {
                assertEquals(step, speakerOn to microphoneOn, settings.offerSpeaker to settings.offerMicrophone)
            }
        }
        fun tap(tag: String) {
            compose.onNodeWithTag("$tag-row").performScrollTo().performClick()
            compose.waitForIdle()
        }
        assertSaved("a fresh install", speakerOn = false, microphoneOn = false)
        tap(sound)
        assertSaved("sound on", speakerOn = true, microphoneOn = false)
        tap(microphone)
        assertSaved("both on", speakerOn = true, microphoneOn = true)
        tap(sound)
        assertSaved("sound off again", speakerOn = false, microphoneOn = true)
        tap(microphone)
        assertSaved("both off again", speakerOn = false, microphoneOn = false)
        assertTrue("$pushed", pushed.isEmpty())
    }

    /** Settings open at Remote Hosts, over the fake host it returns; what the page sends every core is added to [pushed]. */
    private fun showRemoteHosts(pushed: MutableList<Pair<String, Any>>): FakeSettingsHost {
        lateinit var fake: FakeSettingsHost
        compose.setContent {
            val context = LocalContext.current
            val host = remember {
                fake = FakeSettingsHost(context)
                object : SettingsHost by fake {
                    override fun pushSetting(key: String, value: Any) { pushed += key to value }
                }
            }
            val layer = remember { OverlayLayer() }
            CompositionLocalProvider(LocalRemoteIconRules provides FakeRemoteIconRules.Plain) {
                VeloTheme(UiSize.Medium) {
                    OverlayLayerBox(layer, Modifier.fillMaxSize().background(Color.Black)) {
                        SettingsPanel(host, onClose = {}, start = SettingsRoute(SettingsCategory.Remotes))
                    }
                }
            }
        }
        compose.waitForIdle()
        return fake
    }

    /**
     * The switch's line is all the consent the person gives this remote, so it names every action the switch lets
     * through: a web link, a question, a session shown, the keyboard moved (#803), the tabs marked or muted, the
     * places stepped, the pane scrolled, a tab started with a saved shell, and a saved host disconnected (#804). A
     * line narrower than the actions would let one be allowed without the person ever reading of it.
     */
    @Test fun theSwitchesLineNamesEveryActionItLetsThrough() {
        for (allowed in listOf("web links", "questions", "sessions", "keyboard", "tabs", "places", "scroll", "shell", "disconnect")) {
            assertTrue("\"$allowed\" is not in \"$REMOTE_OPEN_LINKS_LINE\"", REMOTE_OPEN_LINKS_LINE.contains(allowed))
        }
    }
}
