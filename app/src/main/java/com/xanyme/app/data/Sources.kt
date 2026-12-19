package com.xanyme.app.data

import com.google.gson.Gson
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

// ---- Repo index (Yuzono / salmanbappi) ----
const val REPO_YUZONO = "https://raw.githubusercontent.com/yuzono/anime-repo/repo/index.min.json"
const val REPO_SALMAN = "https://raw.githubusercontent.com/salmanbappi/extensions-repo/main/index.min.json"

/** Built-in private repo (owner test extensions): the index and
 *  its APKs ship inside the app under assets/builtin-repo/, so
 *  Manage Sources lists and installs them with no hosting, no
 *  pasted link and no sideloading (the box cannot sideload).
 *  The scheme is never fetched over the network — RepoIndex
 *  reads the bundled index from assets and ExtensionLoader
 *  decrypts the bundled APK into private storage through the
 *  same verified install path as a download. The APKs ship
 *  AES-GCM-encrypted (.apk.enc, 1.22.26) so pushing this source
 *  to the public CI repo does not publish them in plain form —
 *  casual protection only (the key is in the app; see
 *  ExtensionLoader), so this tab must still not ride a public
 *  release while these extensions are private-only.
 *
 *  Owner order 2026-12-18 ("In release version ours sources
 *  in build should not be there it's for me private"): a
 *  public release build (-Pxanyme.publicRelease=true, see
 *  app/build.gradle.kts and xanyme-design/
 *  RELEASE-NO-BUILTINS.md) strips assets/builtin-repo/ from
 *  the APK entirely and sets
 *  BuildConfig.BUILTIN_SOURCES_INCLUDED=false, which makes
 *  [RepoIndex.builtinRows] return nothing — no Built-in tab
 *  entries in the public build. Proof builds (the CI
 *  default) keep the bundle and the tab. */
const val REPO_BUILTIN = "builtin://xanyme/regional/index.min.json"
const val BUILTIN_ASSET_DIR = "builtin-repo"

/** Owner-added extension repos (paste-link, like Yuzono): the
 *  viewer pastes a repo index URL in Sources and its extensions
 *  list/install exactly like the two built-in repos. Stored in
 *  default prefs, one URL per line. HTTPS only — a repo index
 *  is executable-code metadata (same rule as RepoIndex.fetch).
 *  A pasted folder URL (ending /) or bare repo URL gets
 *  index.min.json appended, so the link people share works. */
object CustomRepos {
    private const val KEY = "custom_extension_repos"
    private fun prefs(context: android.content.Context) =
        @Suppress("DEPRECATION")
        android.preference.PreferenceManager.getDefaultSharedPreferences(context)

    fun normalize(raw: String): String? {
        var url = raw.trim()
        if (!url.startsWith("https://", ignoreCase = true)) return null
        if (url.any { it.isWhitespace() }) return null
        // Canonical scheme; keep any query (a private repo
        // link may carry one) AFTER the index filename.
        url = "https://" + url.substring(8)
        val query = url.substringAfter('?', "")
        val path = url.substringBefore('?').substringBefore('#')
        val withIndex = when {
            path.endsWith("index.min.json", ignoreCase = true) -> path
            path.endsWith("/") -> path + "index.min.json"
            path.endsWith(".json", ignoreCase = true) -> path
            else -> path + "/index.min.json"
        }
        // A bare host with no path is not a repo.
        if (withIndex.removePrefix("https://").substringBefore('/')
                .isBlank()
        ) return null
        return if (query.isBlank()) withIndex else "$withIndex?$query"
    }

    fun list(context: android.content.Context): List<String> =
        prefs(context).getString(KEY, null)
            ?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?.distinct() ?: emptyList()

    /** Returns the normalized URL when added (or already
     *  present), null when the link is not a usable HTTPS
     *  repo URL. Built-in repos are never duplicated. */
    fun add(context: android.content.Context, raw: String): String? {
        val url = normalize(raw) ?: return null
        if (url.equals(REPO_YUZONO, true) || url.equals(REPO_SALMAN, true)) return url
        val cur = list(context)
        if (cur.none { it.equals(url, true) }) {
            prefs(context).edit()
                .putString(KEY, (cur + url).joinToString("\n"))
                .apply()
        }
        return url
    }

    fun remove(context: android.content.Context, url: String) {
        prefs(context).edit()
            .putString(KEY, list(context).filter { it != url }.joinToString("\n"))
            .apply()
    }
}

data class RepoExtension(
    val name: String = "",
    val pkg: String = "",
    val apk: String = "",
    val lang: String = "",
    val version: String = "",
    // The index's numeric version code. Verified against a real APK
    // (AnimeOnsen): the extension APK's own manifest versionCode is
    // exactly this number, so index code and APK versionCode compare
    // directly, no scaling.
    val code: Int = 0,
    val nsfw: Int = 0,
    val sources: List<RepoSource> = emptyList()
)
data class RepoSource(
    val name: String = "",
    val lang: String = "",
    val id: String = "",
    val baseUrl: String = ""
)

// Highlight list for the Sources screen (a removed
// built-in left this list in 1.22.40: no shortlist
// promotion in Manage for it; its repo row lists
// normally like any other source).
// Every entry here is an
// EXTENSION from one of the repos below. Sources only ever arrive
// by installing an extension through the in-app installer — the
// built-in repo's extensions included: they ship as bundled APK
// files, not as compiled-in sources, and install/uninstall like
// any other. The Sources screen marks each row's state honestly.
val V1_SHORTLIST = listOf(
    SourceInfo("animesuge", "AnimeSuge", "en", "16.12", REPO_YUZONO, implemented = false),
    SourceInfo("animeheaven", "AnimeHeaven", "en", "16.12", REPO_YUZONO, implemented = false),
    SourceInfo("subdubanime", "SubDubAnime", "hi", "14.25", REPO_SALMAN, implemented = false),
    SourceInfo("toonhub4u", "Toonhub4u", "hi", "14.25", REPO_SALMAN, implemented = false),
    SourceInfo("watchanimeworld", "WatchAnimeWorld", "hi", "14.25", REPO_SALMAN, implemented = false)
)

object RepoIndex {
    private val gson = Gson()
    // Repo fetches resolve through the same DNS-over-HTTPS resolver
    // as everything else (1.1.4) — the repos are source traffic too.
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            // Read timeout 30 s (1.15.0, C-B8 slow-source grace):
            // aligned with NetworkHelper's shared client — a slow
            // source gets the same patience here as everywhere else.
            .readTimeout(30, TimeUnit.SECONDS)
            .apply {
                runCatching { eu.kanade.tachiyomi.network.NetworkHelper.get().dns }
                    .getOrNull()?.let { dns(it) }
            }
            .build()
    }

    /** Fetch one repo index. Returns the raw extension list, or
     *  NULL when the repo didn't answer (non-2xx, no body,
     *  unparseable, network failure) — an answered-but-empty
     *  index is an empty list, never confused with a failure
     *  (1.22.9 fresh review: a partial fetch used to look
     *  exactly like a complete one). HTTPS only — a repo
     *  index is executable-code metadata and must never
     *  arrive over cleartext (2026-12-11 review). */
    fun fetch(url: String): List<RepoExtension>? {
        if (!url.startsWith("https://", ignoreCase = true)) return null
        return try {
            val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build()
            client.newCall(req).execute().use { res ->
                // A non-2xx response is a repo that didn't
                // answer, not a body we try (and fail) to
                // parse as JSON.
                if (!res.isSuccessful) return null
                val body = res.body?.string() ?: return null
                val arr = JsonParser.parseString(body).asJsonArray
                arr.mapNotNull { el ->
                    runCatching { gson.fromJson(el, RepoExtension::class.java) }.getOrNull()
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    /** One catalogue fetch: the rows, and whether EVERY repo
     *  answered. A partial fetch ([complete] false) must
     *  never replace a full catalogue with half of one, nor
     *  stamp the cache fresh (1.22.9 fresh review). */
    data class FetchOutcome(
        val rows: List<SourceInfo>,
        val complete: Boolean,
        val answeredRepos: Int,
        val totalRepos: Int
    )

    /** The built-in repo's rows, parsed from the bundled index
     *  with the same shape/validation as a network index. A
     *  missing or unreadable bundle is an empty list (the tab
     *  simply does not appear), never a crash. Each row's
     *  apkUrl is an `asset://` path to the encrypted bundle
     *  file ExtensionLoader decrypts from assets — no network
     *  is involved, so these rows list and install even when
     *  every network repo is down. */
    fun builtinRows(context: android.content.Context): List<SourceInfo> {
        // Public release build: the private bundle is not in
        // the APK and must not list even if a stale cache or
        // a leftover asset somehow exists (owner order
        // 2026-12-18). Proof builds carry the flag true.
        if (!com.xanyme.app.BuildConfig.BUILTIN_SOURCES_INCLUDED) {
            return emptyList()
        }
        return try {
            val body = context.assets
                .open("$BUILTIN_ASSET_DIR/index.min.json")
                .bufferedReader().use { it.readText() }
            val arr = JsonParser.parseString(body).asJsonArray
            val out = mutableListOf<SourceInfo>()
            for (el in arr) {
                val ext = runCatching {
                    gson.fromJson(el, RepoExtension::class.java)
                }.getOrNull() ?: continue
                // Same rules as fetchAll: installable rows only,
                // valid package, and the APK is a plain bundled
                // filename — never a path or a URL. Bundled files
                // are encrypted (.apk.enc); a plain .apk name is
                // refused so an unencrypted bundle can never
                // quietly come back.
                if (ext.apk.isBlank() || ext.apk.contains('/') ||
                    ext.apk.contains("..") ||
                    !ext.apk.endsWith(".apk.enc", ignoreCase = true)
                ) continue
                if (!ExtensionLoader.isValidPackageName(ext.pkg)) continue
                for (src in ext.sources) {
                    // Gson nulls (reviewer P1): a JSON
                    // null name/id lands in a non-null
                    // Kotlin field — blank-title rows
                    // are skipped, a null id falls back
                    // to package+name, never a crash or
                    // a shared blank identity.
                    val srcName: String? = src.name
                    if (srcName.isNullOrBlank()) continue
                    val srcId: String? = src.id
                    val srcLang: String? = src.lang
                    out += SourceInfo(
                        id = srcId?.takeIf { it.isNotBlank() }
                            ?: (ext.pkg + "|" + srcName),
                        name = srcName,
                        language = srcLang.orEmpty(),
                        version = ext.version,
                        repoUrl = REPO_BUILTIN,
                        implemented = true,
                        pkg = ext.pkg,
                        apkUrl = ExtensionLoader.ASSET_APK_PREFIX +
                            "$BUILTIN_ASSET_DIR/apk/${ext.apk}",
                        versionCode = ext.code
                    )
                }
            }
            out.sortedBy { it.name }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** All sources from both repos, as SourceInfo rows for the
     *  Sources screen. When [context] is given, the built-in
     *  repo's rows ride along (appended after the network
     *  merge, so a same-named network source can never swallow
     *  or relabel a built-in row); [FetchOutcome.complete]
     *  still speaks only about the network repos answering. */
    fun fetchAll(
        extraRepos: List<String> = emptyList(),
        context: android.content.Context? = null
    ): FetchOutcome {
        val out = mutableListOf<SourceInfo>()
        var answered = 0
        val repos = (listOf(REPO_YUZONO, REPO_SALMAN) + extraRepos).distinct()
        for (repo in repos) {
            // The index's `apk` field is just a filename; the real file
            // lives under <repo-base>/apk/<filename> on both repos.
            val apkBase = repo.substringBefore("index.min.json") + "apk/"
            val extensions = fetch(repo) ?: continue
            answered++
            for (ext in extensions) {
                // No APK filename means this extension can never be
                // installed — don't emit dead rows for it.
                if (ext.apk.isBlank()) continue
                // Usually `apk` is just a filename under <repo-base>/apk/.
                // A full URL is honoured only over HTTPS — an http://
                // APK URL from an index is refused outright, and the
                // package name must be syntactically valid (it becomes
                // a filename in private storage). 2026-12-11 review.
                if (!ExtensionLoader.isValidPackageName(ext.pkg)) continue
                val apkUrl = when {
                    ext.apk.startsWith("https://", ignoreCase = true) -> ext.apk
                    ext.apk.contains("://") -> continue
                    else -> apkBase + ext.apk
                }
                for (src in ext.sources) {
                    // Gson nulls (reviewer P1): a JSON
                    // null name/id lands in a non-null
                    // Kotlin field — blank-title rows
                    // are skipped, a null id falls back
                    // to package+name, never a crash or
                    // a shared blank identity.
                    val srcName: String? = src.name
                    if (srcName.isNullOrBlank()) continue
                    val srcId: String? = src.id
                    val srcLang: String? = src.lang
                    out += SourceInfo(
                        id = srcId?.takeIf { it.isNotBlank() }
                            ?: (ext.pkg + "|" + srcName),
                        name = srcName,
                        language = srcLang.orEmpty(),
                        version = ext.version,
                        repoUrl = repo,
                        implemented = true, // any extension from the repo can be installed + run by the loader
                        pkg = ext.pkg,
                        apkUrl = apkUrl,
                        versionCode = ext.code
                    )
                }
            }
        }
        val builtins = context?.let { builtinRows(it) }
            ?: emptyList()
        // Repo-twin suppression (reviewer P0, 1.22.40):
        // a network row carrying a built-in source's id
        // (Yuzono KickAssAnime beside ours) is the same
        // source — it never lists as a second installable
        // card while the built-in is in the bundle. The
        // Manage dedupe + install guard cover a stale
        // cached catalogue; a public build has no
        // built-ins and suppresses nothing.
        val builtinIds = builtins.map { it.id }
            .filter { it.isNotBlank() }.toSet()
        val network = if (builtinIds.isEmpty()) {
            out
        } else {
            out.filter { it.id !in builtinIds }
        }
        return FetchOutcome(
            rows = mergeCatalogueRows(network) + builtins,
            complete = answered == repos.size,
            answeredRepos = answered,
            totalRepos = repos.size
        )
    }
}

// ---- Catalogue identity (investigation #7, 1.2.0 box proof) ----
//
// The repo index's per-source `id` is NOT a stable identity. It is
// generated per extension build, and the SAME source carries
// DIFFERENT ids across versions and across the two repos — proven
// in the live indexes fetched 2026-12-02: MKissa (pkg
// eu.kanade.tachiyomi.animeextension.en.mkissa) is id
// 4709139914729853090 in yuzono (v16.77) and 4441692323870260139 in
// salmanbappi (v16.67); Ani.pm (…en.anipm) is 3404118931365067168
// ("AniPM", v16.9) vs 1863192237096735749 ("Ani.pm", v16.7).
//
// 1.2.0 keyed the catalogue's installed-state on that id (the
// InstalledSource record stores the index id of install day), so
// when a repo shipped a new extension build, the stored id no
// longer matched the catalogue id and an installed, working source
// was offered as "Install" again — the owner's AniDB report.
// Installing it upserted a SECOND record for the same extension
// (same pkg, drifted id): one APK file on disk, two AniDB rows.
//
// Stable identity = extension package + source name. The name is
// compared with punctuation stripped, because the two repos spell
// the same source differently ("AniPM" / "Ani.pm"). Distinct
// sources of one multi-source extension keep distinct names, so
// they keep distinct keys.

/** Stable identity of one source: its extension package + name. */
fun sourceIdentityKey(pkg: String, name: String): String =
    pkg.trim().lowercase() + "|" + name.lowercase().filter { it.isLetterOrDigit() }

/**
 * Merge duplicate catalogue entries for the same source (the same
 * source listed by both repos, or twice by one) into ONE row: the
 * copy with the highest extension versionCode wins; ties keep the
 * first row seen (yuzono is fetched first). The winning row keeps
 * its own repoUrl, so it lists under its own repo's tab.
 */
fun mergeCatalogueRows(rows: List<SourceInfo>): List<SourceInfo> {
    val best = LinkedHashMap<String, SourceInfo>()
    for ((index, row) in rows.withIndex()) {
        // Blank-title / blank-id rows (reviewer P1):
        // identity needs a real name; a blank name
        // under a shared package, or a blank id with
        // no package, must never collapse distinct
        // rows into one — they key by repo+id+index.
        val key = when {
            row.name.isBlank() || row.pkg.isBlank() ->
                "row|" + row.repoUrl + "|" + row.id +
                    "|" + row.pkg + "|" +
                    row.language.lowercase() + "|" +
                    if (row.id.isBlank()) index.toString()
                    else ""
            else -> sourceIdentityKey(row.pkg, row.name)
        }
        val cur = best[key]
        if (cur == null || row.versionCode > cur.versionCode) best[key] = row
    }
    return best.values.sortedBy { it.name }
}

/**
 * The catalogue rows that are NOT installed. A row counts as
 * installed when ANY installed record shares its identity
 * (package + name) — regardless of which repo or which index id
 * either side carries.
 */
fun catalogueAvailable(rows: List<SourceInfo>, installed: List<InstalledSource>): List<SourceInfo> {
    if (installed.isEmpty()) return rows
    // A quarantined builtin leftover in a public build
    // (reviewer P1) suppresses nothing: its repo twin
    // card must list and install, or neither copy can
    // ever load there.
    val live = installed.filter {
        !ExtensionLoader.isQuarantinedBuiltin(it.pkg, it.origin)
    }
    val keys = live.map { sourceIdentityKey(it.pkg, it.name) }.toSet()
    // Built-in vs repo twin: same normalised name +
    // language under a different package is the same
    // source already installed — never a second card.
    val nameLang = live.filter {
        // Our copy, however it arrived (bundled built-in
        // in a proof build, or sources pack in any
        // build), suppresses the repo twin card.
        it.origin == SourceOrigin.PACK ||
            (com.xanyme.app.BuildConfig.BUILTIN_SOURCES_INCLUDED &&
                (it.repoUrl == REPO_BUILTIN ||
                    it.origin == SourceOrigin.BUILTIN))
    }.map {
        it.name.lowercase().filter { c -> c.isLetterOrDigit() } +
            "|" + it.language.lowercase()
    }.toSet()
    return rows.filter {
        sourceIdentityKey(it.pkg, it.name) !in keys &&
            (it.name.lowercase().filter { c -> c.isLetterOrDigit() } +
                "|" + it.language.lowercase()) !in nameLang
    }
}

/** The installed record matching this catalogue row's identity, if any. */
fun SourceInfo.installedRecordIn(installed: List<InstalledSource>): InstalledSource? {
    val key = sourceIdentityKey(pkg, name)
    return installed.firstOrNull { sourceIdentityKey(it.pkg, it.name) == key }
}

