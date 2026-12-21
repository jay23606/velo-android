package io.github.yhzion.velo.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Drives RexAudioRules — the production audio decisions — with plain events: no device is
 * opened, no audio is recorded or played, no hardware is touched. */
class RexAudioTest {
    private val stops = CopyOnWriteArrayList<String>()
    private fun rules() = RexAudioRules(stops::add)

    @Test
    fun aDialogActionsLifetimeEndsOnPauseAndStaysEnded() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        val first = rules()
        val second = rules()
        owner.lifecycle.addObserver(rexActionLifetime(first::close))
        owner.lifecycle.addObserver(rexActionLifetime(second::close))
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        // A dialog over the page ends the page's actions on its pause, and coming back does not reopen them.
        owner.lifecycle.currentState = Lifecycle.State.STARTED
        assertFalse(first.running)
        assertFalse(second.running)
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        assertFalse(first.running || second.running)
    }

    // --- consent: denial, revocation, late consent ---

    @Test
    fun permissionDeniedBeforeTheDeviceOpensStopsTheStreamOnce() {
        val d = rules()
        assertFalse(d.consent(false))
        assertEquals(listOf("Allow microphone access first."), stops)
        assertFalse(d.running) // a denied stream can no longer read or deliver PCM
    }

    @Test
    fun consentArrivingLateCannotResumeADeniedStream() {
        val d = rules()
        d.consent(false)
        assertFalse(d.consent(true))
        assertEquals(1, stops.size)
        assertFalse(d.running)
        // Only an explicit tap builds a new stream; that one is alive again.
        assertTrue(rules().running)
    }

    @Test
    fun permissionRevokedMidStreamIsReportedOnceAndEndsIt() {
        val d = rules()
        d.started(7)
        assertTrue(d.consent(true))
        assertFalse(d.consent(false))
        assertEquals(listOf("Microphone access was revoked."), stops)
        assertFalse(d.running)
        assertFalse(d.consent(true)) // no revival, no second message
        assertEquals(1, stops.size)
    }

    @Test
    fun anOwnerStopIsSilentAndEveryLaterDecisionIsInert() {
        val d = rules()
        d.started(1)
        d.close()
        assertFalse(d.running)
        assertTrue(stops.isEmpty())
        d.fail("a late failure")
        d.consent(false)
        d.rerouted(2)
        d.focus(-1)
        assertTrue(stops.isEmpty()) // stopped: no PCM, no message, no auto-resume
    }

    // --- routing: initial selection vs later change, startup interleaving ---

    @Test
    fun theFirstRouteAfterStartupIsSelectionAndReReportsAreBenign() {
        val d = rules()
        d.started(null) // e.g. an output with no route selected until play()
        assertFalse(d.rerouted(5)) // initial selection, not a migration
        assertFalse(d.rerouted(5)) // the same route reported again
        assertTrue(d.running)
        assertTrue(stops.isEmpty())
    }

    @Test
    fun aRouteMigrationAfterTheBaselineEndsTheStream() {
        val d = rules()
        d.started(5)
        assertFalse(d.rerouted(5))
        assertTrue(d.rerouted(6))
        assertEquals(listOf("The audio output or input changed. Start again to use the new device."), stops)
        assertFalse(d.running)
        assertFalse(d.rerouted(7)) // inert: no second stop
        assertEquals(1, stops.size)
    }

    @Test
    fun aLateBaselineCannotHideARealRouteMigration() {
        val d = rules()
        // Startup interleaving: the routing callback delivers the initial selection before
        // the worker thread captures its baseline. The baseline must not overwrite it…
        assertFalse(d.rerouted(7))
        d.started(8)
        // …and a stream started on a device that selection contradicts ends at once: no later
        // callback is waited for, and none can end it a second time.
        assertEquals(listOf("The audio output or input changed. Start again to use the new device."), stops)
        assertFalse(d.running)
        assertFalse(d.rerouted(8))
        assertEquals(1, stops.size)
    }

    @Test
    fun aLateBaselineThatMatchesTheFirstSelectionEndsNothing() {
        val d = rules()
        assertFalse(d.rerouted(7))
        d.started(7)
        // The same device, read after the callback named it: nothing moved, and the stream is still watched.
        assertTrue(d.running)
        assertTrue(stops.isEmpty())
        assertTrue(d.rerouted(8))
        assertEquals(1, stops.size)
    }

    @Test
    fun routeLossEndsTheStream() {
        val d = rules()
        d.started(4)
        assertTrue(d.rerouted(null))
        assertEquals(1, stops.size)
        assertFalse(d.running)
    }

    // --- audio focus: a permanent loss stops, a transient one holds ---

    @Test
    fun aPermanentFocusLossEndsPlaybackAndAGainNeverRevivesIt() {
        val d = rules()
        d.started(2)
        assertTrue(d.focus(-1)) // AUDIOFOCUS_LOSS
        assertFalse(d.focus(1)) // AUDIOFOCUS_GAIN: a stopped stream never revives
        assertFalse(d.running)
        assertEquals(listOf("Another app needs audio. Playback stopped."), stops)
    }

    @Test
    fun aTransientFocusLossHoldsPlaybackUntilTheFocusReturns() {
        val holds = CopyOnWriteArrayList<Boolean>()
        val d = RexAudioRules(stops::add, holds::add)
        d.started(2)
        for (loss in listOf(-2, -3)) { // LOSS_TRANSIENT, LOSS_TRANSIENT_CAN_DUCK
            assertFalse(d.focus(loss))
            assertTrue(d.running and d.held)
            assertFalse(d.focus(1))
            assertFalse(d.held)
        }
        assertTrue(stops.isEmpty())
        assertEquals(listOf(true, false, true, false), holds)
        // A permanent loss while held ends the stream, as at any other time, and nothing more is said after it.
        d.focus(-2)
        assertTrue(d.focus(-1))
        assertFalse(d.running)
        assertFalse(d.focus(-2))
        assertEquals(listOf(true, false, true, false, true), holds)
    }

    @Test
    fun aFocusGainWhileRunningChangesNothing() {
        val holds = CopyOnWriteArrayList<Boolean>()
        val d = RexAudioRules(stops::add, holds::add)
        d.started(2)
        assertFalse(d.focus(1))
        assertTrue(d.running)
        assertTrue(stops.isEmpty())
        assertTrue(holds.isEmpty())
    }

    // --- the screen: leaving it ends the streams, a dialog over the page does not ---

    @Test
    fun rexAudioEndsWhenVeloLeavesTheScreenAndNotWhenADialogComesOverThePage() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        var ended = 0
        owner.lifecycle.addObserver(rexAudioLifetime { ended++ })
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        // A system dialog over the page pauses it: the streams go on, as they must while the microphone's permission is asked.
        owner.lifecycle.currentState = Lifecycle.State.STARTED
        assertEquals(0, ended)
        // Velo leaves the screen: both streams end, and coming back starts none.
        owner.lifecycle.currentState = Lifecycle.State.CREATED
        assertEquals(1, ended)
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        assertEquals(1, ended)
    }

    // --- thread safety: the baseline is one-shot across the worker and main threads ---

    @Test
    fun aBaselineAndAConcurrentCallbackAgreeOnOneRoute() {
        val d = rules()
        val both = CyclicBarrier(2)
        val worker = thread {
            both.await(5, TimeUnit.SECONDS)
            d.started(1)
        }
        both.await(5, TimeUnit.SECONDS)
        d.rerouted(1)
        worker.join()
        // Whichever thread wrote first, the route is 1 and nothing stopped…
        assertTrue(d.running)
        assertTrue(stops.isEmpty())
        // …and a migration is still caught afterwards.
        assertTrue(d.rerouted(2))
        assertEquals(1, stops.size)
    }

    @Test
    fun concurrentFailuresNotifyTheOwnerExactlyOnce() {
        val d = rules()
        val both = CyclicBarrier(2)
        val a = thread { both.await(5, TimeUnit.SECONDS); d.fail("one") }
        val b = thread { both.await(5, TimeUnit.SECONDS); d.fail("two") }
        a.join()
        b.join()
        assertEquals(1, stops.size)
        assertFalse(d.running)
    }
}
