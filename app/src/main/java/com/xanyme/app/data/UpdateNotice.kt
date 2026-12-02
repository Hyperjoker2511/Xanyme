package com.xanyme.app.data

import android.content.Context
import androidx.preference.PreferenceManager
import eu.kanade.tachiyomi.network.NetworkHelper
import java.util.concurrent.TimeUnit
import okhttp3.Request
import org.json.JSONObject

/**
 * New-version notice (1.3.0, owner addition): once a day at
 * most, ask GitHub for Xanyme's latest release tag; if it is
 * newer than the installed version, Home shows a dismissible
 * plain-words notice. INFORMATION ONLY — the box grants no
 * installer, so there is no install action. Dismissing silences
 * THAT version, never future ones. A failed check is silent:
 * no error surface, ever.
 */
object UpdateNotice {

    private const val KEY_LAST_CHECK = "update_notice_last_check_ms"
    private const val KEY_AVAILABLE = "update_notice_available"
    private const val KEY_DISMISSED = "update_notice_dismissed"
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val LATEST_URL =
        "https://api.github.com/repos/Hyperjoker2511/Xanyme/releases/latest"

    /** The installed version, from the package itself — the one
     *  source that can never go stale. */
    fun currentVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    /**
     * Dotted-version compare: "1.3.0" vs "1.10.0", an optional
     * leading "v" ignored, missing parts count as 0, non-numeric
     * suffixes are dropped per part. Pure — contract-tested.
     */
    internal fun isNewerVersion(latest: String, current: String): Boolean {
        fun parts(v: String): List<Int> =
            v.trim().removePrefix("v").removePrefix("V")
                .split('.')
                .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /**
     * The version to announce, or null. A previously found
     * update is re-read from prefs (no network); the network is
     * touched at most once a day; every failure returns null.
     */
    fun check(context: Context): String? {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val current = currentVersion(context)
        if (current.isEmpty()) return null
        val dismissed = prefs.getString(KEY_DISMISSED, null)
        val cached = prefs.getString(KEY_AVAILABLE, null)
        if (cached != null && cached != dismissed && isNewerVersion(cached, current)) {
            return cached
        }
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_LAST_CHECK, 0L) < DAY_MS) return null
        val latest = try {
            fetchLatestTag()
        } catch (e: Exception) {
            null
        }
        // The attempt itself is what the throttle counts, success
        // or not — a dead network must not be retried all day.
        prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
        if (latest == null) return null
        prefs.edit().putString(KEY_AVAILABLE, latest).apply()
        return if (latest != dismissed && isNewerVersion(latest, current)) latest else null
    }

    /** Silence [version] — and only that version. */
    fun dismiss(context: Context, version: String) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putString(KEY_DISMISSED, version).apply()
    }

    private fun fetchLatestTag(): String? {
        val client = NetworkHelper.get().client.newBuilder()
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            val tag = JSONObject(body).optString("tag_name", "")
            return tag.takeIf { it.isNotBlank() }
        }
    }
}
