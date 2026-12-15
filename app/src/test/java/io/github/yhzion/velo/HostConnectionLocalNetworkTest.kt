package io.github.yhzion.velo

import android.app.Application
import android.content.Context
import android.os.Looper
import io.github.yhzion.velo.core.SessionInfo
import io.github.yhzion.velo.core.UiState
import io.github.yhzion.velo.fidelity.publish
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.fidelity.CorePackage
import io.github.yhzion.velo.fidelity.ShadowVeloCore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A remote that waits for the leave to reach the phone's local network (#716). Android 17 would let its dial only
 * time out, so none goes out: the row says why, a Reconnect changes nothing, and the dial goes out once the leave is
 * given. The core is [ShadowVeloCore]; whether an address is local is [LocalNetworkGate]'s here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [ShadowVeloCore::class], instrumentedPackages = [CorePackage])
class HostConnectionLocalNetworkTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    /** Whether the gate lets the remote wait: the leave is not given, then it is. */
    private var waits = true
    /** Checks the gate holds, answered by the test, as the app's gate answers once it has read the phone (#995). */
    private var deferred = false
    private val pending = mutableListOf<(Boolean) -> Unit>()
    private val conn: HostConnection

    init {
        val prefs = context.getSharedPreferences("local", Context.MODE_PRIVATE)
        val env = CoreEnv(emptyArray(), 1f, context.resources.displayMetrics.density, GlyphRasterizer(context.assets), Settings(prefs), HostStore(prefs),
            localNetwork = LocalNetworkGate { _, answer -> if (deferred) pending += answer else answer(waits) })
        conn = HostConnection(TARGET, env, initiallyParked = false, onConnectivityChanged = {})
    }

    @After fun clear() = conn.destroy()

    @Test fun theRemoteSaysWhyItIsNotDialedUntilTheLeaveIsGiven() {
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("local_network", conn.state.status)
        assertEquals(0L, conn.dials)
        assertEquals(false, conn.connected)

        // A Reconnect, as the rail's popover offers nothing here: there is nothing to retry until the leave is given.
        conn.reconnect()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("local_network", conn.state.status)
        assertEquals(0L, conn.dials)

        waits = false
        conn.localNetworkAllowed()
        // The core dials, and its own status replaces the one of the wait.
        conn.publish(UiState(status = "connecting"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1L, conn.dials)
        assertEquals("connecting", conn.state.status)
    }

    /**
     * The core sends its state while the remote waits for the leave: it was never asked to dial, so it says "idle". The
     * wait stays what every surface reads, or the notice and its Allow button would give way to "Connecting…" (#995).
     */
    @Test fun aStateTheCoreSendsWhileTheRemoteWaitsKeepsTheWait() {
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("local_network", conn.state.status)
        conn.publish(UiState(status = "idle", sessions = listOf(SessionInfo("s1", "main"))))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("local_network", conn.state.status)
        assertEquals("local_network", conn.steady.status)
        // The rest of the core's state is taken as it comes.
        assertEquals(listOf("s1"), conn.state.sessions.map { it.id })
        assertEquals(0L, conn.dials)
    }

    /** The gate answers later: the dial goes out then, and only on the answer to the last dial asked for (#995). */
    @Test fun aLaterAnswerDialsAndOnlyTheLastCheckCounts() {
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("local_network", conn.state.status)
        deferred = true
        conn.reconnect()
        conn.reconnect()
        assertEquals(2, pending.size)
        // The first check's answer comes after the second was asked: it changes nothing.
        pending[0](false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0L, conn.dials)
        assertEquals("local_network", conn.state.status)
        pending[1](false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1L, conn.dials)
        conn.publish(UiState(status = "connecting"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("connecting", conn.state.status)
    }

    /** An answer that comes after the connection is gone changes nothing: no status, no dial. */
    @Test fun anAnswerAfterTheConnectionIsGoneChangesNothing() {
        shadowOf(Looper.getMainLooper()).idle()
        deferred = true
        conn.reconnect()
        conn.destroy()
        val status = conn.state.status
        pending.single()(true)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(status, conn.state.status)
        assertEquals(0L, conn.dials)
    }

    /**
     * The gate answers the dial the connection makes as it is made only later, as the app's does on Android 17 without
     * the leave (#995): that answer still dials.
     */
    @Test fun theFirstDialDialsOnALaterAnswer() {
        val prefs = context.getSharedPreferences("local-later", Context.MODE_PRIVATE)
        val later = mutableListOf<(Boolean) -> Unit>()
        val env = CoreEnv(emptyArray(), 1f, context.resources.displayMetrics.density, GlyphRasterizer(context.assets), Settings(prefs), HostStore(prefs),
            localNetwork = LocalNetworkGate { _, answer -> later += answer })
        val made = HostConnection(TARGET, env, initiallyParked = false, onConnectivityChanged = {})
        try {
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0L, made.dials)
            later.single()(false)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1L, made.dials)
        } finally {
            made.destroy()
        }
    }

    /** A link the core still holds from before the wait is shown as it is, and ends the wait. */
    @Test fun aLinkTheCoreHoldsEndsTheWait() {
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("local_network", conn.state.status)
        conn.publish(UiState(status = "connected"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("connected", conn.state.status)
        // The wait is over: a later state of the core is its own.
        conn.publish(UiState(status = "reconnecting"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("reconnecting", conn.state.status)
    }

    private companion object {
        const val TARGET = "http://192.168.1.20:8080"
    }
}
