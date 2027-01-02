package com.xanyme.app.data

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.preference.PreferenceManager
import android.provider.Settings

/**
 * 1.23.33 settings additions — the two rows that can be
 * wired honestly inside the Settings files alone:
 *
 * 1. Data saver. There is no separate player-side cap
 *    road, and inventing one here would leave a toggle
 *    nothing reads. Instead the toggle rides the road
 *    the player ALREADY reads on every resolve —
 *    [PlaybackSettings.preferredQuality] (the quality
 *    new episodes try first inside each server; a manual
 *    Quality pick in the player still wins). Turning
 *    data saver on remembers the viewer's preferred
 *    quality and lowers it to [CAP_QUALITY] (never
 *    raises a lower pick); turning it off restores the
 *    remembered quality — unless the viewer changed
 *    Preferred quality by hand meanwhile, in which case
 *    their newer pick stands. Persisted in the DEFAULT
 *    SharedPreferences, the same store Backup round-trips
 *    wholesale, so a restore carries the toggle too.
 *
 * 2. Notifications. The app posts no user notifications
 *    and holds no POST_NOTIFICATIONS permission (the
 *    external-player proxy's foreground notice is the
 *    only one, and Android may keep it out of the shade
 *    without the permission — see ExternalProxyService).
 *    A fake in-app toggle would control nothing, so the
 *    row reports Android's real per-app notification
 *    state and opens Android's own notification
 *    settings page for Xanyme, where the viewer can
 *    actually change it. If a device (some TVs) has no
 *    such page, [openNotificationSettings] returns
 *    false and the row says so instead of dying.
 */
object Additions12333 {

    const val KEY_DATA_SAVER = "data_saver"
    const val KEY_DATA_SAVER_PREV_QUALITY =
        "data_saver_prev_quality"

    /** Quality ceiling while data saver is on. One of
     *  [PlaybackSettings.QUALITY_CHOICES], so the capped
     *  value is always a legal preferred quality. */
    const val CAP_QUALITY = 480

    // ---- Data saver: pure quality maths (tested) ----

    /** The quality data saver allows for [preferred]:
     *  capped at [CAP_QUALITY] while on, untouched
     *  while off, never raised. Pure. */
    fun effectiveQuality(
        preferred: Int,
        dataSaverOn: Boolean
    ): Int =
        if (dataSaverOn) minOf(preferred, CAP_QUALITY)
        else preferred

    /** Quality to store when data saver turns ON, given
     *  the current preferred quality. Pure. */
    fun qualityOnEnable(current: Int): Int =
        effectiveQuality(current, dataSaverOn = true)

    /**
     * Quality to store when data saver turns OFF.
     * Restores [savedPrevious] only when the current
     * value is still exactly what enabling wrote
     * ([qualityOnEnable] of the saved value); if the
     * viewer picked a different Preferred quality while
     * data saver was on, that newer pick is kept. An
     * unknown/absent [savedPrevious] (<= 0 or not a
     * legal choice) also keeps the current value.
     * Pure.
     */
    fun qualityOnDisable(
        current: Int,
        savedPrevious: Int
    ): Int = when {
        savedPrevious !in PlaybackSettings.QUALITY_CHOICES ->
            current
        current == qualityOnEnable(savedPrevious) ->
            savedPrevious
        else -> current
    }

    // ---- Data saver: persisted toggle ----

    fun isDataSaverOn(context: Context): Boolean {
        @Suppress("DEPRECATION")
        val prefs =
            PreferenceManager.getDefaultSharedPreferences(context)
        return prefs.getBoolean(KEY_DATA_SAVER, false)
    }

    /**
     * Persist the toggle and move the preferred quality
     * with it (see the class doc). Returns the preferred
     * quality now in effect, so the Settings row can
     * show the truth without re-reading. Enabling twice
     * is a no-op for the remembered quality — the first
     * enable's value is the viewer's real pick, the
     * second would remember the cap itself.
     */
    fun setDataSaver(context: Context, on: Boolean): Int {
        @Suppress("DEPRECATION")
        val prefs =
            PreferenceManager.getDefaultSharedPreferences(context)
        val current = PlaybackSettings.preferredQuality(context)
        if (on == prefs.getBoolean(KEY_DATA_SAVER, false)) {
            return current
        }
        return if (on) {
            prefs.edit()
                .putBoolean(KEY_DATA_SAVER, true)
                .putInt(KEY_DATA_SAVER_PREV_QUALITY, current)
                .apply()
            val capped = qualityOnEnable(current)
            PlaybackSettings.setPreferredQuality(context, capped)
            capped
        } else {
            val saved = prefs.getInt(
                KEY_DATA_SAVER_PREV_QUALITY, 0
            )
            val restored = qualityOnDisable(current, saved)
            prefs.edit()
                .putBoolean(KEY_DATA_SAVER, false)
                .remove(KEY_DATA_SAVER_PREV_QUALITY)
                .apply()
            if (restored != current) {
                PlaybackSettings.setPreferredQuality(
                    context, restored
                )
            }
            restored
        }
    }

    // ---- Notifications: real Android state ----

    /** Android's per-app notification switch for Xanyme,
     *  as the system reports it right now. */
    fun notificationsEnabled(context: Context): Boolean {
        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as? NotificationManager
        return manager?.areNotificationsEnabled() ?: false
    }

    /**
     * Open Android's notification settings page for
     * Xanyme (minSdk 26, so ACTION_APP_NOTIFICATION_SETTINGS
     * always exists in the platform; some TV builds still
     * ship no activity for it). Falls back to the app
     * details page, and returns false when neither opens
     * so the caller can say so plainly.
     */
    fun openNotificationSettings(context: Context): Boolean {
        val notifications = Intent(
            Settings.ACTION_APP_NOTIFICATION_SETTINGS
        ).putExtra(
            Settings.EXTRA_APP_PACKAGE, context.packageName
        )
        if (tryStart(context, notifications)) return true
        val details = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        return tryStart(context, details)
    }

    private fun tryStart(
        context: Context,
        intent: Intent
    ): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
