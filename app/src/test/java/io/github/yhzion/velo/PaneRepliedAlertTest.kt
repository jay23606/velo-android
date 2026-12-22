package io.github.yhzion.velo

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * The notification of a pane reply that failed (`retry`, nothing was written): it alerts, so the failure is noticed
 * even when the phone is put away, and it keeps its buttons so the answer can be given again (#1301).
 */
@RunWith(RobolectricTestRunner::class)
class PaneRepliedAlertTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val rules = FakeReplyRules()
    private val notes = PaneNotifications(app, HostStore(app.getSharedPreferences("replied", Context.MODE_PRIVATE)), rules)

    @Before fun aPhoneThatAllowsNotices() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notes.createChannels()
    }

    private val target = ReplyTarget(
        remote = "r1", address = PaneAddress("s1", "w1", "p1"), record = "rec", reason = "permission",
        updatedAt = "2026-12-22T10:00:00Z", agent = "claude", choices = null,
        tag = "r1-tag", id = PaneAlertKind.Blocked.ordinal, title = "Approval requested: build",
    )

    @Test fun aFailedReplyAlertsAndKeepsItsButtons() {
        rules.buttonsAnswer = listOf(
            ReplyButton(ReplyAction.Approve, "Approve", authenticationRequired = false),
            ReplyButton(ReplyAction.Deny, "Deny", authenticationRequired = false),
        )
        notes.replied(target, "Not sent: the pane did not take the answer.", history = "yes", retry = true, dismiss = false)

        val note = shown()
        // Alerting on this update: the notification is not set to alert only once, as a silent one is.
        assertEquals("a failed reply alerts", 0, note.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        // The buttons of the prompt stay on the notification.
        assertEquals(listOf("Approve", "Deny"), note.actions.map { it.title.toString() })
        assertEquals("Approval requested: build", note.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("Not sent: the pane did not take the answer.", note.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(target.prompt, note.extras.getString("io.github.yhzion.velo.prompt"))
    }

    /** The notification posted for [target] last. */
    private fun shown(): Notification = checkNotNull(
        manager.activeNotifications.lastOrNull { it.tag == target.tag && it.id == target.id },
    ) { "the reply's notification is posted" }.notification
}
