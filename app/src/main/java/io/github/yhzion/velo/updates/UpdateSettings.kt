package io.github.yhzion.velo.updates

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.os.PersistableBundle
import android.util.Log
import io.github.yhzion.velo.NotificationAccess
import java.util.concurrent.TimeUnit

internal enum class UpdateSchedule { On, Off, Blocked, Failed, Unchanged }

internal object UpdateSettings {
    private const val JOB_ID = 0x525855
    internal const val GENERATION = "generation"
    private const val CHANNEL = "channel"
    private const val ENABLED = "enabled"
    private const val LAST_CHECK = "lastCheck"
    private const val LAST_NOTICE = "lastNotice"
    private const val AUTOMATIC = "automatic"
    // The newest eligible release a check found, the start time of that check, and the code the Updates page showed.
    private const val AVAILABLE_TAG = "availableTag"
    private const val AVAILABLE_CODE = "availableCode"
    private const val CHECK_STARTED = "checkStarted"
    private const val SEEN = "seen"
    // Until when GitHub's API limit for this network is used up; it is shared by every channel.
    private const val API_BLOCKED_UNTIL = "apiBlockedUntil"
    // The start time of the check whose answer from the API set that, or 0 (#274).
    private const val API_SEEN_BY = "apiSeenBy"

    /** The time update checks start and store by: the system's, a fake in tests (#289). */
    @Volatile internal var clock: () -> Long = System::currentTimeMillis

    private fun prefs(context: Context) = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)

    fun channel(context: Context): UpdateChannel {
        val selected = prefs(context).getString(CHANNEL, null)
        return UpdateChannel.entries.firstOrNull { it.name == selected } ?: UpdateChannel.Stable
    }

    @Synchronized fun select(context: Context, channel: UpdateChannel): UpdateSchedule {
        if (channel(context) == channel) return UpdateSchedule.Unchanged
        val prefs = prefs(context)
        val generation = prefs.getLong(GENERATION, 0L) + 1
        prefs.edit().putString(CHANNEL, channel.name)
            .putLong(GENERATION, generation).remove(LAST_CHECK).remove(LAST_NOTICE)
            // What another channel found, or was seen there, says nothing about this one.
            .remove(AVAILABLE_TAG).remove(AVAILABLE_CODE).remove(CHECK_STARTED).remove(SEEN).apply()
        UpdateNotice.cancel(context)
        return reconcile(context, replacing = true)
    }

    /** The user's choice, regardless of Android's notification permissions or schedule. */
    fun enabled(context: Context): Boolean = prefs(context).getBoolean(ENABLED, false)

    /** "Check for updates automatically": a check when Velo comes to the foreground ([AutoUpdateCheck]). */
    fun automatic(context: Context): Boolean = prefs(context).getBoolean(AUTOMATIC, true)

    fun setAutomatic(context: Context, automatic: Boolean) {
        prefs(context).edit().putBoolean(AUTOMATIC, automatic).apply()
    }

    fun status(context: Context): UpdateStatus {
        val prefs = prefs(context)
        return UpdateStatus(prefs.getString(AVAILABLE_TAG, null), prefs.getLong(AVAILABLE_CODE, 0L), prefs.getLong(SEEN, 0L))
    }

    /** Calls [onChange] on the main thread whenever a setting here changes, until the returned function is called. */
    fun observe(context: Context, onChange: () -> Unit): () -> Unit {
        val prefs = prefs(context)
        // The preferences hold their listeners weakly: the returned function keeps this one alive.
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    @Synchronized fun enable(context: Context, enabled: Boolean): UpdateSchedule {
        val prefs = prefs(context)
        if (enabled) {
            prefs.edit().putBoolean(ENABLED, true).apply()
            return reconcile(context)
        }
        prefs.edit().putBoolean(ENABLED, false).putLong(GENERATION, prefs.getLong(GENERATION, 0L) + 1)
            .remove(LAST_NOTICE).apply()
        cancelJob(context)
        UpdateNotice.cancel(context)
        return UpdateSchedule.Off
    }

    /** Restores a missing job without changing the user's choice or replacing a current job. */
    @Synchronized fun reconcile(context: Context): UpdateSchedule = reconcile(context, replacing = false)

    private fun reconcile(context: Context, replacing: Boolean): UpdateSchedule {
        if (!enabled(context)) return UpdateSchedule.Off
        if (UpdateNotice.access(context) != NotificationAccess.Allowed) {
            if (replacing) cancelJob(context)
            return UpdateSchedule.Blocked
        }
        val prefs = prefs(context)
        val current = prefs.getLong(GENERATION, 0L)
        val result = try {
            val scheduler = requireNotNull(context.getSystemService(JobScheduler::class.java))
            if (!replacing && scheduler.getPendingJob(JOB_ID)?.extras?.getLong(GENERATION, -1L) == current) {
                return UpdateSchedule.On
            }
            val generation = if (replacing) current else current + 1
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateCheckJobService::class.java))
                .setExtras(PersistableBundle().apply { putLong(GENERATION, generation) })
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(TimeUnit.HOURS.toMillis(12))
                .setPersisted(true)
                .build()
            prefs.edit().putLong(GENERATION, generation).apply()
            if (scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS) UpdateSchedule.On else UpdateSchedule.Failed
        } catch (failure: RuntimeException) {
            Log.w("UpdateCheck", "Couldn't schedule the background update check", failure)
            UpdateSchedule.Failed
        }
        if (replacing && result == UpdateSchedule.Failed) cancelJob(context)
        return result
    }

    private fun cancelJob(context: Context) {
        try {
            context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
        } catch (failure: RuntimeException) {
            Log.w("UpdateCheck", "Couldn't cancel the background update check", failure)
        }
    }

    fun lastCheck(context: Context): Long = prefs(context).getLong(LAST_CHECK, 0L)

    /** Until when automatic checks leave the API alone ([ReleaseFeed.update]); 0 when no limit was reported. */
    fun apiBlockedUntil(context: Context): Long = prefs(context).getLong(API_BLOCKED_UNTIL, 0L)

    /** Where the check that started at [startedAt] tells what the API said of its limit ([ReleaseFeed.check]). */
    fun apiLimit(context: Context, startedAt: Long) = ApiLimit { blockedUntil -> apiSeen(context, startedAt, blockedUntil) }

    /**
     * The check that started at [startedAt] had an answer from the API: its limit is used up until [blockedUntil]
     * (a refusal, or a 200 with no request left), or 0 when it is not (#264). The latest check's word stands (#274):
     * a slow check that started before it, perhaps on another network, neither stores a limit over its clearing
     * nor clears its limit.
     */
    @Synchronized fun apiSeen(context: Context, startedAt: Long, blockedUntil: Long) {
        val prefs = prefs(context)
        if (!replacesStoredCheck(startedAt, prefs.getLong(API_SEEN_BY, 0L), clock())) return
        val edit = prefs.edit().putLong(API_SEEN_BY, startedAt)
        if (blockedUntil > 0) edit.putLong(API_BLOCKED_UNTIL, blockedUntil) else edit.remove(API_BLOCKED_UNTIL)
        edit.apply()
    }

    /**
     * Store a successful check of [channel] that started at [startedAt] and found [release] (null:
     * none). A check of a channel no longer selected stores nothing.
     */
    @Synchronized fun record(context: Context, channel: UpdateChannel, startedAt: Long, release: AppRelease?) {
        if (channel(context) != channel) return
        val prefs = prefs(context)
        val edit = prefs.edit().putLong(LAST_CHECK, clock())
        remember(prefs, edit, startedAt, release)
        edit.apply()
    }

    private fun remember(prefs: SharedPreferences, edit: SharedPreferences.Editor, startedAt: Long, release: AppRelease?) {
        if (!replacesStoredCheck(startedAt, prefs.getLong(CHECK_STARTED, 0L), clock())) return
        edit.putLong(CHECK_STARTED, startedAt)
        if (release == null) edit.remove(AVAILABLE_TAG).remove(AVAILABLE_CODE)
        else edit.putString(AVAILABLE_TAG, release.tag).putLong(AVAILABLE_CODE, release.versionCode)
    }

    /** The Updates page showed [code] for [channel]: the dot on Settings goes out until a newer build is found. */
    @Synchronized fun seen(context: Context, channel: UpdateChannel, code: Long) {
        if (channel(context) == channel) prefs(context).edit().putLong(SEEN, code).apply()
    }

    private fun activeGeneration(context: Context): Long? =
        if (enabled(context)) prefs(context).getLong(GENERATION, 0L) else null

    @Synchronized internal fun jobChannel(context: Context, generation: Long): UpdateChannel? =
        if (generation == activeGeneration(context)) channel(context) else null

    /** Commit a successful poll that started at [startedAt] only if it still belongs to the same subscription. */
    @Synchronized internal fun finish(context: Context, generation: Long, startedAt: Long, release: AppRelease?) {
        val prefs = prefs(context)
        val edit = prefs.edit().putLong(LAST_CHECK, clock())
        // Applied only past the stale check below: the same generation means the same channel.
        remember(prefs, edit, startedAt, release)
        // A stable build can be found through any subscription. Remember its release stream,
        // not the subscription that found it; switching channels must not re-announce it.
        val announcedKey = release?.let { "announced.${it.channel.name}" }
        val announced = if (announcedKey == null) 0L else prefs.getLong(announcedKey, 0L)
        val action = noticeAction(generation, activeGeneration(context), release?.versionCode, announced,
            prefs.getLong(LAST_NOTICE, 0L))
        when (action) {
            NoticeAction.IgnoreStaleCheck -> return
            NoticeAction.Keep -> Unit
            NoticeAction.Cancel -> {
                UpdateNotice.cancel(context)
                edit.remove(LAST_NOTICE)
            }
            NoticeAction.Post -> {
                requireNotNull(release)
                if (UpdateNotice.post(context, release)) {
                    edit.putLong(requireNotNull(announcedKey), release.versionCode).putLong(LAST_NOTICE, release.versionCode)
                } else {
                    UpdateNotice.cancel(context)
                    edit.remove(LAST_NOTICE)
                }
            }
        }
        edit.apply()
    }
}
