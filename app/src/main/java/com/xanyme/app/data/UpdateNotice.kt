package com.xanyme.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.preference.PreferenceManager
import java.io.File
import eu.kanade.tachiyomi.network.NetworkHelper
import java.util.concurrent.TimeUnit
import okhttp3.Request
import org.json.JSONObject

/**
 * New-version notice + update sheet (1.23.0): once a day
 * at most, ask GitHub for Xanyme's latest release; if it
 * is newer than the installed version, the update sheet
 * offers Later (snoozed ~1 day) or Download & Install
 * (the release APK, handed to Android's installer).
 * Settings' manual Check always really checks and shows
 * the same sheet. A failed automatic check stays silent;
 * Settings reports failure as failure (audit D5).
 */
object UpdateNotice {

    private const val KEY_LAST_CHECK = "update_notice_last_check_ms"
    private const val KEY_AVAILABLE = "update_notice_available"
    private const val KEY_DISMISSED = "update_notice_dismissed"
    private const val KEY_NOTES = "update_notice_notes"
    private const val KEY_APK_URL = "update_notice_apk_url"
    private const val KEY_APK_NAME = "update_notice_apk_name"
    private const val KEY_APK_SIZE = "update_notice_apk_size"
    private const val KEY_HTML_URL = "update_notice_html_url"
    private const val KEY_SNOOZED_VERSION =
        "update_notice_snoozed_version"
    private const val KEY_SNOOZED_UNTIL =
        "update_notice_snoozed_until_ms"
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

    /** One GitHub release, cleaned for the sheet. */
    data class ReleaseInfo(
        val version: String,
        val notes: List<String>,
        val apkUrl: String?,
        val apkName: String?,
        val htmlUrl: String?,
        /** Expected APK byte size from the release
         *  asset (0/null = unknown, older cache). */
        val apkSize: Long? = null
    )

    data class ReleaseAsset(
        val name: String,
        val url: String,
        val size: Long
    )

    /** Only GitHub's own download hosts may hand us
     *  an APK (P1-5): the release asset URL is
     *  github.com/.../releases/download/... (redirects
     *  to *.githubusercontent.com, which OkHttp
     *  follows). Anything else — a tampered cache, a
     *  lookalike host — is not an install file. Pure. */
    internal fun isGitHubDownloadUrl(url: String): Boolean {
        val uri = try {
            java.net.URI(url)
        } catch (e: Exception) {
            return false
        }
        if (!uri.scheme.equals("https", true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "github.com" ||
            host.endsWith(".githubusercontent.com")
    }

    /** Pick the app APK from release assets (P1-5):
     *  the exact Xanyme-<version>.apk wins first;
     *  never a source/extension/pack/debug/proof/
     *  test/unsigned file, never a non-GitHub host;
     *  other Xanyme-named APKs next, largest wins
     *  ties. Pure. */
    internal fun pickApkAsset(
        assets: List<ReleaseAsset>,
        version: String? = null
    ): ReleaseAsset? {
        val exactName = version
            ?.trim()?.removePrefix("v")?.removePrefix("V")
            ?.takeIf { it.isNotBlank() }
            ?.let { "xanyme-${it.lowercase()}.apk" }
        val exactShape = Regex(
            "xanyme-\\d+(\\.\\d+)*\\.apk"
        )
        fun rank(asset: ReleaseAsset): Int {
            val n = asset.name.lowercase()
            return when {
                exactName != null && n == exactName -> 0
                exactShape.matches(n) -> 1
                "xanyme" in n -> 2
                else -> 3
            }
        }
        return assets
            .filter { it.name.endsWith(".apk", true) }
            .filter { isGitHubDownloadUrl(it.url) }
            .filterNot {
                val n = it.name.lowercase()
                "source" in n || "extension" in n ||
                    "pack" in n || "debug" in n ||
                    "proof" in n || "test" in n ||
                    "unsigned" in n
            }
            .sortedWith(
                compareBy<ReleaseAsset> { rank(it) }
                    .thenByDescending { it.size }
            )
            .firstOrNull()
    }

    /** Clean release notes for the sheet: short feature
     *  lines only — markdown, links, site names, file
     *  names and build/debug lines stripped, at most
     *  six. Pure. */
    internal fun cleanReleaseNotes(body: String): List<String> {
        val dropWords = listOf(
            "http", ".apk", "sha-256", "sha256", "debug",
            "proof", "skip-tests", "workflow", "github",
            "telegram", "download", "install", "signer",
            "zipalign", "artifact"
        )
        val lines = body.lines().map { raw ->
            raw.trim()
                // Strip ALL leading #'s (P0-2): "## What's
                // new" must reach the exclusion list as
                // "What's new", not "# What's new".
                .replace(Regex("^#{1,6}\\s*"), "")
                .trim()
                // Bold markers before bullet prefixes:
                // "- **Hero** …" must not lose one '*'
                // to the bullet strip and keep the other.
                .replace("**", "").replace("__", "")
                .removePrefix("-").trim()
                .removePrefix("*").trim()
                .removePrefix("•").trim()
                .replace(Regex("!\\[[^]]*]\\([^)]*\\)"), "")
                .replace(
                    Regex("\\[([^]]+)]\\([^)]*\\)"),
                    "$1"
                )
                .replace("`", "")
                .trim()
        }.filter { line ->
            // Heading test ignores emoji/symbols around
            // the words: "## ✨ What's new" (or a trailing
            // 🎉) is still just the heading, not a note.
            val heading = line.lowercase()
                .trim { !it.isLetterOrDigit() }
            line.length in 4..110 &&
                dropWords.none { it in line.lowercase() } &&
                !line.endsWith(":") &&
                heading !in listOf(
                    "what's new", "whats new", "changes",
                    "changelog", "features", "fixes"
                )
        }.distinct().take(6)
        return lines.ifEmpty {
            listOf("Improvements and fixes.")
        }
    }

    /** Later snooze: that version stays quiet for ~1
     *  day on automatic checks; a newer version or a
     *  manual Settings check still shows. Pure. */
    internal fun isSnoozed(
        snoozedVersion: String?,
        snoozedUntilMs: Long,
        version: String,
        nowMs: Long
    ): Boolean =
        snoozedVersion == version && nowMs < snoozedUntilMs

    /** The outcome of an update check, stated honestly
     *  (1.17.11, audit D5): before this round every failure
     *  collapsed into the same null as "no update", so the
     *  Settings row read "Up to date" after a check that never
     *  reached GitHub. */
    sealed interface CheckResult {
        data class Available(
            val version: String,
            val release: ReleaseInfo? = null
        ) : CheckResult
        data object UpToDate : CheckResult
        data object Failed : CheckResult
    }

    /**
     * The version to announce, or null. A previously found
     * update is re-read from prefs (no network); the network is
     * touched at most once a day; every failure returns null.
     * (Home's notice keeps this silent shape; Settings uses
     * [checkDetailed] so a failure can SAY it failed.)
     */
    fun check(context: Context): String? =
        (checkDetailed(context) as? CheckResult.Available)?.version

    /**
     * The full check. The daily throttle stamps SUCCESSFUL
     * checks only (1.17.11, audit D5): a failed attempt leaves
     * no stamp, so tapping "check again" after a failure makes
     * a real network call instead of returning the throttled
     * null. A throttled read (a successful check ran within
     * the day and found nothing newer) reports [CheckResult.UpToDate] —
     * that IS what the last successful check established.
     */
    fun checkDetailed(
        context: Context,
        manual: Boolean = false
    ): CheckResult {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val current = currentVersion(context)
        if (current.isEmpty()) return CheckResult.Failed
        val dismissed = prefs.getString(KEY_DISMISSED, null)
        val cached = prefs.getString(KEY_AVAILABLE, null)
        val now = System.currentTimeMillis()
        val snoozed = cached != null && isSnoozed(
            prefs.getString(KEY_SNOOZED_VERSION, null),
            prefs.getLong(KEY_SNOOZED_UNTIL, 0L),
            cached, now
        )
        if (!manual && cached != null &&
            cached != dismissed && !snoozed &&
            isNewerVersion(cached, current)
        ) {
            return CheckResult.Available(
                cached, cachedRelease(prefs, cached)
            )
        }
        if (!manual &&
            now - prefs.getLong(KEY_LAST_CHECK, 0L) < DAY_MS
        ) {
            return CheckResult.UpToDate
        }
        val release = try {
            fetchLatestRelease()
        } catch (e: Exception) {
            null
        } ?: run {
            // Manual check, network failed, but a newer
            // version is already known from an earlier
            // check: show that known update instead of
            // a bare failure (P2). Automatic checks
            // stay silent-failed exactly as before.
            if (manual && cached != null &&
                isNewerVersion(cached, current)
            ) {
                return CheckResult.Available(
                    cached, cachedRelease(prefs, cached)
                )
            }
            return CheckResult.Failed
        }
        // Only a check that actually reached GitHub earns the
        // day's stamp.
        prefs.edit()
            .putLong(KEY_LAST_CHECK, now)
            .putString(KEY_AVAILABLE, release.version)
            .putString(
                KEY_NOTES, release.notes.joinToString("\n")
            )
            .putString(KEY_APK_URL, release.apkUrl)
            .putString(KEY_APK_NAME, release.apkName)
            .putLong(KEY_APK_SIZE, release.apkSize ?: 0L)
            .putString(KEY_HTML_URL, release.htmlUrl)
            .apply()
        val quiet = !manual &&
            (release.version == dismissed || isSnoozed(
                prefs.getString(KEY_SNOOZED_VERSION, null),
                prefs.getLong(KEY_SNOOZED_UNTIL, 0L),
                release.version, now
            ))
        return if (!quiet &&
            isNewerVersion(release.version, current)
        ) {
            CheckResult.Available(release.version, release)
        } else {
            CheckResult.UpToDate
        }
    }

    private fun cachedRelease(
        prefs: android.content.SharedPreferences,
        version: String
    ): ReleaseInfo = ReleaseInfo(
        version = version,
        notes = prefs.getString(KEY_NOTES, null)
            ?.lines()?.filter { it.isNotBlank() }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf("Improvements and fixes."),
        apkUrl = prefs.getString(KEY_APK_URL, null),
        apkName = prefs.getString(KEY_APK_NAME, null),
        htmlUrl = prefs.getString(KEY_HTML_URL, null),
        apkSize = prefs.getLong(KEY_APK_SIZE, 0L)
            .takeIf { it > 0L }
    )

    /** Silence [version] — and only that version. */
    fun dismiss(context: Context, version: String) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putString(KEY_DISMISSED, version).apply()
    }

    /** Later: quiet this version for ~1 day. */
    fun snooze(context: Context, version: String) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(KEY_SNOOZED_VERSION, version)
            .putLong(
                KEY_SNOOZED_UNTIL,
                System.currentTimeMillis() + DAY_MS
            )
            .apply()
    }

    private fun fetchLatestRelease(): ReleaseInfo? {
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
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "")
                .takeIf { it.isNotBlank() } ?: return null
            val assetsJson = json.optJSONArray("assets")
            val assets = mutableListOf<ReleaseAsset>()
            if (assetsJson != null) {
                for (i in 0 until assetsJson.length()) {
                    val a = assetsJson.optJSONObject(i)
                        ?: continue
                    assets += ReleaseAsset(
                        name = a.optString("name", ""),
                        url = a.optString(
                            "browser_download_url", ""
                        ),
                        size = a.optLong("size", 0L)
                    )
                }
            }
            val apk = pickApkAsset(
                assets.filter { it.url.isNotBlank() },
                version = tag
            )
            return ReleaseInfo(
                version = tag,
                notes = cleanReleaseNotes(
                    json.optString("body", "")
                ),
                apkUrl = apk?.url,
                apkName = apk?.name,
                apkSize = apk?.size?.takeIf { it > 0L },
                htmlUrl = json.optString("html_url", "")
                    .takeIf { it.isNotBlank() }
            )
        }
    }

    sealed interface InstallResult {
        data object InstallerOpened : InstallResult
        data object NeedsInstallPermission : InstallResult
        data object NoApkAsset : InstallResult
        data object Failed : InstallResult
    }

    /**
     * Download the release APK (reusing a finished
     * download) and hand it to Android's installer.
     * Blocking — call on IO. Progress is 0..100, or -1
     * when the size is unknown. Nothing here runs at
     * startup; only the sheet's button calls it.
     */
    fun downloadAndInstall(
        context: Context,
        release: ReleaseInfo,
        onProgress: (Int) -> Unit = {}
    ): InstallResult {
        val url = release.apkUrl
            ?: return InstallResult.NoApkAsset
        // Re-validate at install time (P1-5): a cached
        // URL from an older check must still be a
        // GitHub download host, or it is no asset.
        if (!isGitHubDownloadUrl(url)) {
            return InstallResult.NoApkAsset
        }
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists()) dir.mkdirs()
        val safeVersion = release.version
            .removePrefix("v").removePrefix("V")
            .replace(Regex("[^0-9A-Za-z._-]"), "_")
        val file = File(dir, "Xanyme-$safeVersion.apk")
        val expectedSize = release.apkSize
            ?.takeIf { it > 0L }
        // Cached APK size check (P1-5): a finished
        // download is reused only at the exact size
        // the release asset declared; a truncated or
        // stale cache is deleted and re-downloaded
        // instead of being handed to the installer.
        if (file.exists() && expectedSize != null &&
            file.length() != expectedSize
        ) {
            file.delete()
        }
        if (!file.exists() || file.length() <= 0L) {
            val tmp = File(dir, file.name + ".part")
            try {
                val client = NetworkHelper.get().client
                    .newBuilder()
                    .callTimeout(5, TimeUnit.MINUTES)
                    .build()
                val request = Request.Builder().url(url)
                    .header(
                        "Accept",
                        "application/vnd.github+json"
                    )
                    .build()
                client.newCall(request).execute()
                    .use { response ->
                        if (!response.isSuccessful) {
                            tmp.delete()
                            return InstallResult.Failed
                        }
                        val body = response.body ?: run {
                            tmp.delete()
                            return InstallResult.Failed
                        }
                        val total = body.contentLength()
                        var done = 0L
                        body.byteStream().use { input ->
                            tmp.outputStream().use { out ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val read = input.read(buf)
                                    if (read < 0) break
                                    out.write(buf, 0, read)
                                    done += read
                                    onProgress(
                                        if (total > 0) {
                                            (done * 100 / total)
                                                .toInt()
                                                .coerceIn(0, 100)
                                        } else {
                                            -1
                                        }
                                    )
                                }
                            }
                        }
                    }
                // Size proof before the rename (P1-5):
                // a short/overlong body never becomes
                // the cached APK.
                if (tmp.length() <= 0L ||
                    (expectedSize != null &&
                        tmp.length() != expectedSize) ||
                    !tmp.renameTo(file)
                ) {
                    tmp.delete()
                    return InstallResult.Failed
                }
            } catch (e: Exception) {
                tmp.delete()
                return InstallResult.Failed
            }
        }
        return openInstaller(context, file)
    }

    private fun openInstaller(
        context: Context,
        file: File
    ): InstallResult {
        // Parse proof (P1-5): a cached file Android
        // cannot parse as this app's package is
        // corrupt/wrong — delete it so the next tap
        // re-downloads, instead of failing in the
        // installer forever on the same bytes.
        val parsed = try {
            @Suppress("DEPRECATION")
            context.packageManager
                .getPackageArchiveInfo(file.absolutePath, 0)
        } catch (e: Exception) {
            null
        }
        if (parsed == null ||
            parsed.packageName != context.packageName
        ) {
            file.delete()
            return InstallResult.Failed
        }
        // Version proof beside the parse proof: a cached
        // APK of this package that is not NEWER than the
        // installed build (stale cache, same/older bytes)
        // is deleted for a clean re-download instead of
        // handing the installer a downgrade it refuses.
        fun versionCodeOf(
            info: android.content.pm.PackageInfo
        ): Long =
            if (Build.VERSION.SDK_INT >= 28) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        val installedCode = try {
            versionCodeOf(
                context.packageManager.getPackageInfo(
                    context.packageName, 0
                )
            )
        } catch (e: Exception) {
            0L
        }
        if (installedCode > 0L &&
            versionCodeOf(parsed) <= installedCode
        ) {
            file.delete()
            return InstallResult.Failed
        }
        if (Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.O &&
            !context.packageManager
                .canRequestPackageInstalls()
        ) {
            return try {
                context.startActivity(
                    Intent(
                        Settings
                            .ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse(
                            "package:" + context.packageName
                        )
                    ).addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK
                    )
                )
                InstallResult.NeedsInstallPermission
            } catch (e: Exception) {
                InstallResult.Failed
            }
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "com.xanyme.app.fileprovider",
                file
            )
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(
                        uri,
                        "application/vnd.android" +
                            ".package-archive"
                    )
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
            )
            InstallResult.InstallerOpened
        } catch (e: Exception) {
            // Installer could not even open the file:
            // drop the cache so a retry starts clean
            // (P1-5). The permission road above keeps
            // the file — it is still needed after the
            // viewer grants install permission.
            file.delete()
            InstallResult.Failed
        }
    }

}
