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
        private val otherStores = setOf("velo-ssh", "app_updates", "rex_servers", "notification_permission", "next-actions")

        /**
         * Run at startup before constructing Settings: even an untouched TailnetControlSettings
         * writes a migration key. Remember the initial choice so a later update cannot change it.
         */
        @Synchronized fun initialize(context: Context): AppColorScheme {
            val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            if (prefs.contains(KEY)) return read(prefs)
            var initial = Dark
            if (prefs.all.isEmpty()) {
                // Android also returns an empty map for malformed XML. Never replace such a file
                // with just the initial choice. A transfer may have brought back other stores.
                val dir = context.dataDir.resolve("shared_prefs")
                val files = if (!dir.exists()) emptyArray() else dir.list() ?: return Dark
                val stores = files.map { it.substringBefore('.') }
                if (STORE in stores) return Dark
                if (stores.none { it in otherStores } && looksFresh(context)) initial = Auto
            }
            return if (save(prefs, initial)) initial else Dark
        }

        // An untouched install can have no prefs even after an update. Matching positive times
        // are necessary but cannot, on their own, rule out a transfer of old user data.
        private fun looksFresh(context: Context): Boolean {
            val info = try {
                context.packageManager.getPackageInfo(context.packageName, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                return false
            } catch (_: SecurityException) {
                return false
            }
            if (info.firstInstallTime <= 0 || info.firstInstallTime != info.lastUpdateTime) return false

            val files = context.filesDir
            return listOf("terminal-fonts", "tailscale", "ssh").none { files.resolve(it).exists() }
        }

        private fun stored(prefs: SharedPreferences): String? = try {
            prefs.getString(KEY, null)
        } catch (_: ClassCastException) {
            Dark.saved
        }

        @Synchronized fun read(prefs: SharedPreferences): AppColorScheme {
            val value = stored(prefs)
            return entries.firstOrNull { it.saved == value } ?: Dark
        }

        @Synchronized fun save(prefs: SharedPreferences, choice: AppColorScheme): Boolean {
            val before = stored(prefs)
            if (prefs.edit().putString(KEY, choice.saved).commit()) return true
            // Even a rejected commit updates Android's in-memory map. Undo just this key.
            prefs.edit().putString(KEY, before).commit()
            return false
        }
    }
}
