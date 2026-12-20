package io.github.yhzion.velo.updates

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import io.github.yhzion.velo.NotificationAccess
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class UpdateNotificationAccessTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))

    @Test fun accessNamesWhatBlocksUpdateNotificationsAndWhereAndroidChangesIt() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(NotificationAccess.RequestPermission, UpdateNotice.access(context))
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS,
            UpdateNotice.settingsIntent(context, NotificationAccess.RequestPermission).action)

        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(NotificationAccess.Allowed, UpdateNotice.access(context))
        shadowOf(manager).setNotificationsEnabled(false)
        assertEquals(NotificationAccess.AppSettings, UpdateNotice.access(context))
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS,
            UpdateNotice.settingsIntent(context, NotificationAccess.AppSettings).action)

        shadowOf(manager).setNotificationsEnabled(true)
        manager.createNotificationChannel(NotificationChannel("app_updates", "App updates", NotificationManager.IMPORTANCE_NONE))
        assertEquals(NotificationAccess.ChannelSettings, UpdateNotice.access(context))
        val channelSettings = UpdateNotice.settingsIntent(context, NotificationAccess.ChannelSettings)
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, channelSettings.action)
        assertEquals("app_updates", channelSettings.getStringExtra(Settings.EXTRA_CHANNEL_ID))
        assertEquals(context.packageName, channelSettings.getStringExtra(Settings.EXTRA_APP_PACKAGE))
    }
}
