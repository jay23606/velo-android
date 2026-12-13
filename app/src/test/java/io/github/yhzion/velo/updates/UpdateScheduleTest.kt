package io.github.yhzion.velo.updates

import android.app.Application
import android.app.job.JobScheduler
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.ui.UpdatesStateTest.TestJobs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UpdateScheduleTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private val scheduler = requireNotNull(context.getSystemService(JobScheduler::class.java))
    private fun generation() = prefs.getLong(UpdateSettings.GENERATION, 0L)
    private fun pending() = scheduler.allPendingJobs.single().extras.getLong(UpdateSettings.GENERATION)

    @Test fun aMatchingJobIsReusedButAMissingJobAndANewChannelGetFreshGenerations() {
        assertEquals(UpdateSchedule.On, UpdateSettings.enable(context, true))
        val first = pending()
        assertEquals(first, generation())
        assertEquals(UpdateChannel.Stable, UpdateSettings.jobChannel(context, first))
        prefs.edit().putLong("lastCheck", 42L).putLong("lastNotice", 12L).apply()
        val before = prefs.all
        assertEquals(UpdateSchedule.On, UpdateSettings.enable(context, true))
        assertEquals(UpdateSchedule.Unchanged, UpdateSettings.select(context, UpdateChannel.Stable))
        assertEquals(before, prefs.all)
        assertEquals(first, pending())

        scheduler.cancelAll()
        assertEquals(UpdateSchedule.On, UpdateSettings.enable(context, true))
        val replacement = pending()
        assertEquals(first + 1, replacement)
        assertNull(UpdateSettings.jobChannel(context, first))
        assertEquals(UpdateChannel.Stable, UpdateSettings.jobChannel(context, replacement))
        assertEquals(UpdateSchedule.On, UpdateSettings.select(context, UpdateChannel.Edge))
        assertEquals(replacement + 1, pending())
        assertNull(UpdateSettings.jobChannel(context, replacement))
        assertEquals(UpdateChannel.Edge, UpdateSettings.jobChannel(context, pending()))
        assertEquals(0L, UpdateSettings.lastCheck(context))
        assertFalse(prefs.contains("lastNotice"))
    }

    @Test fun disablingCancelsTheJobAndNoticeButKeepsTheManualCheckUntilTheChannelChanges() {
        UpdateSettings.enable(context, true)
        val first = pending()
        prefs.edit().putLong("lastCheck", 42L).putLong("lastNotice", 12L).putLong("seen", 12L)
            .putString("availableTag", "v2.0").putLong("availableCode", 15L).apply()
        assertEquals(UpdateSchedule.Off, UpdateSettings.enable(context, false))
        assertFalse(UpdateSettings.enabled(context))
        assertTrue(scheduler.allPendingJobs.isEmpty())
        assertNull(UpdateSettings.jobChannel(context, first))
        assertFalse(prefs.contains("lastNotice"))
        assertEquals(42L, UpdateSettings.lastCheck(context))
        assertEquals(UpdateStatus("v2.0", 15L, 12L), UpdateSettings.status(context))
        assertEquals(UpdateSchedule.Off, UpdateSettings.select(context, UpdateChannel.Preview))
        assertEquals(UpdateChannel.Preview, UpdateSettings.channel(context))
        assertFalse(UpdateSettings.enabled(context))
        assertTrue(scheduler.allPendingJobs.isEmpty())
        assertEquals(0L, UpdateSettings.lastCheck(context))
        assertEquals(UpdateStatus(null, 0L, 0L), UpdateSettings.status(context))
    }

    @Test @Config(shadows = [TestJobs::class]) fun aRefusalStoresOffButOnlyAChannelChangeDropsTheManualCheck() {
        TestJobs.refuses = true
        prefs.edit().putLong("lastCheck", 42L).apply()
        assertEquals(UpdateSchedule.Refused, UpdateSettings.enable(context, true))
        assertFalse(prefs.getBoolean("enabled", true))
        assertEquals(42L, UpdateSettings.lastCheck(context))
        TestJobs.refuses = false
        assertEquals(UpdateSchedule.On, UpdateSettings.enable(context, true))
        val old = generation()
        prefs.edit().putLong("lastNotice", 12L).apply()
        TestJobs.refuses = true
        assertEquals(UpdateSchedule.Refused, UpdateSettings.select(context, UpdateChannel.Edge))
        assertFalse(UpdateSettings.enabled(context))
        assertEquals(UpdateChannel.Edge, UpdateSettings.channel(context))
        assertNull(UpdateSettings.jobChannel(context, old))
        assertEquals(old + 1, generation())
        assertFalse(prefs.contains("lastNotice"))
        assertEquals(0L, UpdateSettings.lastCheck(context))
    }
}
