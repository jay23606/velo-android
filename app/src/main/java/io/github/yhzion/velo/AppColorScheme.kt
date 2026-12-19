package io.github.yhzion.velo

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration

/** App chrome only. A null [darkOverride] means release any app override, including M1's forced Dark. */
internal enum class AppColorScheme(private val saved: String, val darkOverride: Boolean?) {
    Auto("auto", null), Light("light", false), Dark("dark", true);

    /** Pass the system's current Configuration.uiMode, never the overridden app mode or a schedule. */
    fun isDark(systemUiMode: Int): Boolean =
        darkOverride ?: ((systemUiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO)

    companion object {
        private const val STORE = "velo"
        // The retired "colorScheme" can still be present on upgraded phones.
        private const val KEY = "appColorScheme"
        private const val PENDING_AUTO = "appColorSchemePendingInstall"
        private val otherStores = setOf("velo-ssh", "app_updates", "rex_servers", "notification_permission", "next-actions")

        /**
         * Run at startup before constructing Settings: even an untouched TailnetControlSettings
         * writes a migration key. Remember the initial choice so a later update cannot change it.
         */
        @Synchronized fun initialize(context: Context): AppColorScheme {
            val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            if (prefs.contains(KEY)) return read(prefs)
            val values = prefs.all
            val pending = values[PENDING_AUTO] as? Long
            var freshInstall: Long? = null
            if (values.isEmpty()) {
                // Android also returns an empty map for malformed XML. Never replace such a file
                // with just the initial choice. A transfer may have brought back other stores.
                val dir = context.dataDir.resolve("shared_prefs")
                val files = if (!dir.exists()) emptyArray() else dir.list() ?: return Dark
                val stores = files.map { it.substringBefore('.') }
                if (STORE in stores) return Dark
                if (stores.none { it in otherStores }) freshInstall = freshInstallTime(context)
            } else if (pending != null && pending > 0) {
                // Only retry this installation's own decision, even after an in-place update.
                // A migration key alone or a different install time is not enough.
                val info = packageInfo(context) ?: return Dark
                if (info.firstInstallTime <= 0 || info.lastUpdateTime <= 0) return Dark
                if (pending == info.firstInstallTime) freshInstall = pending
            }
            val initial = if (freshInstall == null) Dark else Auto
            return if (write(prefs, initial, freshInstall)) initial else Dark
        }

        private fun packageInfo(context: Context) = try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: SecurityException) {
            null
        }

        // firstInstallTime is per user. A new profile can install an existing package after
        // its last update. Missing times or a later update cannot prove a fresh install.
        private fun freshInstallTime(context: Context): Long? {
            val info = packageInfo(context) ?: return null
            if (info.lastUpdateTime <= 0 || info.firstInstallTime < info.lastUpdateTime) return null
            val files = context.filesDir
            if (listOf("terminal-fonts", "tailscale", "ssh").any { files.resolve(it).exists() }) return null
            return info.firstInstallTime
        }

        fun read(prefs: SharedPreferences): AppColorScheme = savedChoice(prefs) ?: Dark

        @Synchronized fun savedChoice(prefs: SharedPreferences): AppColorScheme? {
            val value = try {
                prefs.getString(KEY, null)
            } catch (_: ClassCastException) {
                null
            }
            return entries.firstOrNull { it.saved == value }
        }

        @Synchronized fun save(prefs: SharedPreferences, choice: AppColorScheme): Boolean =
            write(prefs, choice, freshInstall = null)

        private fun write(prefs: SharedPreferences, choice: AppColorScheme, freshInstall: Long?): Boolean {
            val values = prefs.all
            val before = values[KEY]
            val pending = values[PENDING_AUTO] as? Long
            val strings = if (before is Set<*>) prefs.getStringSet(KEY, null)?.toSet() else null
            val edit = prefs.edit().putString(KEY, choice.saved)
            // A fresh install starts with Tint with theme on (#1115). An upgrade writes nothing, so it stays off; a tint
            // the person already saved while this write was pending stands.
            if (freshInstall != null && values[TINT_WITH_THEME] == null) edit.putBoolean(TINT_WITH_THEME, true)
            if (pending != null) edit.remove(PENDING_AUTO)
            if (edit.commit()) return true

            // Even a rejected commit updates Android's in-memory map. Restore the raw value,
            // not the Dark fallback used for display.
            val undo = prefs.edit()
            when (before) {
                null -> undo.remove(KEY)
                is String -> undo.putString(KEY, before)
                is Boolean -> undo.putBoolean(KEY, before)
                is Int -> undo.putInt(KEY, before)
                is Long -> undo.putLong(KEY, before)
                is Float -> undo.putFloat(KEY, before)
                is Set<*> -> undo.putStringSet(KEY, strings)
            }
            // If even this commit fails, a later Settings migration can still flush the
            // retry marker with its own changes. Until then it only survives in memory.
            (freshInstall ?: pending)?.let { undo.putLong(PENDING_AUTO, it) }
            // The tint came with the choice that was not saved: an upgrade or a fallback keeps it off.
            if (freshInstall != null && values[TINT_WITH_THEME] == null) undo.remove(TINT_WITH_THEME)
            undo.commit()
            return false
        }
    }
}
