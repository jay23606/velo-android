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
    fun askingForMicAccessDoesNotCutOffPlaybackButLeavingStopsItEvenDuringThePrompt() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }
        var asking = false
        val mic = rules()
        val speaker = rules()
        owner.lifecycle.addObserver(rexActionLifetime({ false }, mic::close))
        owner.lifecycle.addObserver(rexActionLifetime({ asking }, speaker::close))
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        asking = true
        owner.lifecycle.currentState = Lifecycle.State.STARTED
        assertFalse(mic.running)
        assertTrue(speaker.running)
        owner.lifecycle.currentState = Lifecycle.State.CREATED
        assertFalse(speaker.running)
        asking = false
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        assertFalse(mic.running || speaker.running)
        val next = rules()
        owner.lifecycle.addObserver(rexActionLifetime({ asking }, next::close))
        owner.lifecycle.currentState = Lifecycle.State.STARTED
        assertFalse(next.running)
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

    // --- audio focus: loss stops, gain never revives ---

    @Test
    fun everyFocusLossEndsPlaybackAndAGainNeverRevivesIt() {
        for (loss in listOf(-1, -2, -3)) { // LOSS, LOSS_TRANSIENT, LOSS_TRANSIENT_CAN_DUCK
            val d = rules()
            d.started(2)
            assertTrue(d.focus(loss))
            assertFalse(d.focus(1)) // AUDIOFOCUS_GAIN: a stopped stream never revives
            assertFalse(d.running)
        }
        assertEquals(3, stops.size)
        assertTrue(stops.all { it == "Another app needs audio. Playback stopped." })
    }

    @Test
    fun aFocusGainWhileRunningChangesNothing() {
        val d = rules()
        d.started(2)
        assertFalse(d.focus(1))
        assertTrue(d.running)
        assertTrue(stops.isEmpty())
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
