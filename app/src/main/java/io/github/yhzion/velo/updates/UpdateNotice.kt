package io.github.yhzion.velo.updates

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.github.yhzion.velo.NotificationAccess
import io.github.yhzion.velo.notificationAccess

internal enum class NoticeAction { IgnoreStaleCheck, Keep, Cancel, Post }

internal fun noticeAction(generation: Long, current: Long?, candidate: Long?, announced: Long, lastNotice: Long): NoticeAction = when {
    generation != current -> NoticeAction.IgnoreStaleCheck
    candidate == null -> NoticeAction.Cancel
    candidate > announced -> NoticeAction.Post
    candidate == lastNotice -> NoticeAction.Keep
    else -> NoticeAction.Cancel
}

internal object UpdateNotice {
    private const val CHANNEL = "app_updates"
    private const val ID = 0x555044

    fun access(context: Context): NotificationAccess {
        val manager = context.getSystemService(NotificationManager::class.java)
        return notificationAccess(
            api = Build.VERSION.SDK_INT,
            granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            appEnabled = manager?.areNotificationsEnabled() == true,
            channelEnabled = manager?.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE,
        )
    }

    fun settingsIntent(context: Context, access: NotificationAccess): Intent =
        if (access == NotificationAccess.ChannelSettings) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(ID)
    }

    fun post(context: Context, release: AppRelease): Boolean {
        if (access(context) != NotificationAccess.Allowed) return false
        val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        val channel = manager.getNotificationChannel(CHANNEL) ?: return false
        if (channel.importance == NotificationManager.IMPORTANCE_NONE) return false

        // The feed has verified the canonical, tag-specific GitHub URL. Never open an asset or /latest.
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(release.notesUrl)).addCategory(Intent.CATEGORY_BROWSABLE)
        val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        val label = context.applicationInfo.loadLabel(context.packageManager)
        val note = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle("$label ${release.tag.removePrefix("v")} is available")
            .setContentText("View release notes on GitHub")
            .setContentIntent(open).setAutoCancel(true).build()
        return try {
            manager.notify(ID, note)
            true
        } catch (_: SecurityException) {
            // Permission can be revoked between the check and the notify call.
            false
        }
    }
}
