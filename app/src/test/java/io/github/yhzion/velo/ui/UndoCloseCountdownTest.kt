package io.github.yhzion.velo.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.ceil

/** The hold a close's notice counts from when the close was sent (#879): in whole seconds, and as the share its ring draws (#997). */
class UndoCloseCountdownTest {
    @Test fun aNoticeWithoutATimeCountsNothing() {
        assertNull(remainingHoldSeconds(0L, 5_000L, 60))
    }

    @Test fun aHoldOfZeroOrLessCountsNothing() {
        assertNull(remainingHoldSeconds(1_000L, 2_000L, 0))
    }

    @Test fun theCountStartsAtTheWholeHold() {
        assertEquals(60, remainingHoldSeconds(1_000L, 1_000L, 60))
    }

    @Test fun theCountFallsWithTheElapsedSeconds() {
        assertEquals(42, remainingHoldSeconds(1_000L, 19_000L, 60))
    }

    @Test fun theCountStopsAtZeroAndNeverFallsBelow() {
        assertEquals(0, remainingHoldSeconds(1_000L, 61_000L, 60))
        assertEquals(0, remainingHoldSeconds(1_000L, 600_000L, 60))
    }

    @Test fun aClockBehindTheSentTimeClampsAtTheWholeHold() {
        assertEquals(60, remainingHoldSeconds(10_000L, 5_000L, 60))
    }

    @Test fun theOfferKeepsTheTimeTheCloseWasSent() {
        val offers = CloseOffers<Any>()
        assertEquals(5_000L, checkNotNull(offers.closed(Any(), 11, "A", 5_000L)).sentAtMillis)
        assertEquals(0L, checkNotNull(offers.closed(Any(), 12, "B")).sentAtMillis)
    }

    @Test fun theRingMovesWithTheClockNotByWholeSeconds() {
        assertEquals(1f, holdShare(1_000L, 1_000L, 60), 0f)
        assertEquals(59.99f / 60f, holdShare(1_000L, 1_010L, 60), 1e-6f)
        assertEquals(59.5f / 60f, holdShare(1_000L, 1_500L, 60), 1e-6f)
        assertEquals(0.5f, holdShare(1_000L, 31_000L, 60), 1e-6f)
        // A longer hold drains by the same clock: five minutes, a second and a half in.
        assertEquals((300f - 1.5f) / 300f, holdShare(1_000L, 2_500L, 300), 1e-6f)
    }

    @Test fun theRingShareStopsAtTheWholeHoldAndAtNothing() {
        assertEquals(1f, holdShare(10_000L, 5_000L, 60), 0f)
        assertEquals(0f, holdShare(1_000L, 61_000L, 60), 0f)
        assertEquals(0f, holdShare(1_000L, 600_000L, 60), 0f)
    }

    @Test fun theShareAndTheWholeSecondsSayTheSameHold() {
        for (gone in listOf(0L, 10L, 400L, 999L, 1_000L, 1_500L, 30_000L, 59_010L, 59_999L, 60_000L, 90_000L)) {
            val share = holdShare(1_000L, 1_000L + gone, 60)
            val seconds = checkNotNull(remainingHoldSeconds(1_000L, 1_000L + gone, 60))
            // The count rounds what is left up: with 58.5 s of the hold left it still says 59.
            assertEquals("after ${gone}ms", seconds.toFloat(), ceil(share * 60 - 1e-4f), 0f)
        }
    }
}
