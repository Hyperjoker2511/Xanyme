package com.xanyme.app.data

import com.google.gson.Gson
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

// ---- Repo index (Yuzono / salmanbappi) ----
const val REPO_YUZONO = "https://raw.githubusercontent.com/yuzono/anime-repo/repo/index.min.json"
const val REPO_SALMAN = "https://raw.githubusercontent.com/salmanbappi/extensions-repo/main/index.min.json"

/** Legacy built-in repo URL (removed 1.22.45: no
 *  sources ship inside the app; ours arrive via the
 *  sources pack / single-source file, already-
 *  extracted copies are preserved). The constant
 *  remains only to recognise and migrate rows written
 *  by older builds. */
const val REPO_BUILTIN = "builtin://xanyme/regional/index.min.json"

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

    /** Accept the shapes people actually paste (Patch 2
     *  owner report: the exact Aniyomi raw link added and
     *  nothing happened): raw.githubusercontent
     *  index.min.json / index.json, either with a trailing
     *  slash, query or fragment, a github.com blob link to
     *  the index (converted to its raw form), a folder
     *  link, or a bare repo path. HTTPS only. Pure. */
    fun normalize(raw: String): String? {
        var url = raw.trim().trim('"', '\'', '<', '>')
        if (!url.startsWith("https://", ignoreCase = true)) return null
        if (url.any { it.isWhitespace() }) return null
        url = "https://" + url.substring(8)
        // Fragment never reaches a server; query is kept
        // (a private repo link may carry one).
        val noFragment = url.substringBefore('#')
        val query = noFragment.substringAfter('?', "")
        var path = noFragment.substringBefore('?')
        // github.com/<owner>/<repo>/blob/<branch>/<path>
        // is the page people copy; the index itself lives
        // at raw.githubusercontent.com/<owner>/<repo>/
        // <branch>/<path>.
        val ghPrefix = "https://github.com/"
        if (path.startsWith(ghPrefix, ignoreCase = true)) {
            val parts = path.substring(ghPrefix.length)
                .split('/').filter { it.isNotEmpty() }
            if (parts.size >= 5 && parts[2] == "blob") {
                path = "https://raw.githubusercontent.com/" +
                    parts[0] + "/" + parts[1] + "/" +
                    parts.drop(3).joinToString("/")
            }
        }
        // Trailing slash after the index filename
        // (…/index.min.json/) is the same index.
        val trimmed = path.trimEnd('/')
        val withIndex = when {
            trimmed.endsWith(
                "index.min.json", ignoreCase = true
            ) -> trimmed
            trimmed.endsWith(
                "index.json", ignoreCase = true
            ) -> trimmed
            path.endsWith("/") -> trimmed + "/index.min.json"
            trimmed.endsWith(".json", ignoreCase = true) ->
                trimmed
            else -> trimmed + "/index.min.json"
        }
        val authority = withIndex.removePrefix("https://")
            .substringBefore('/')
        // Credentials in the link (user:pass@host) are
        // refused: they would be stored in prefs and
        // shown in repo rows. Private/loopback hosts
        // are refused too — an index is executable
        // metadata, never fetched from the LAN.
        if ('@' in authority) return null
        val host = authority.substringBefore(':')
            .lowercase().trimEnd('.')
        if (host.isBlank() || !host.contains('.')) return null
        if (UnlockHostMarker.isPrivateOrLoopbackHost(host)) {
            return null
        }
        return if (query.isBlank()) withIndex
        else "$withIndex?$query"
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

/**
 * What shape a pasted repo link actually returned
 * (Patch 1): only [Aniyomi] lists install here today.
 * A CloudStream repo.json is an OBJECT carrying
 * `pluginLists` (its plugins.json is an array of
 * .cs3 entries) — that shape used to die in the array
 * parser and surface as a generic "couldn't load",
 * which told the viewer nothing. It is named plainly
 * now: CloudStream support is future work, banked
 * beside Kototoro/Hayase, not built here. A Seanime
 * marketplace list pasted as a repo is named too (it
 * has its own switch in Repositories). Any other
 * JSON shape is [Unsupported]; a body that is not
 * JSON at all (an HTML/error page) is [NotJson] and
 * may be transient, so that repo stays saved.
 */
enum class RepoFormat {
    Aniyomi, CloudStream, Seanime, Mangayomi, Kototoro,
    Unsupported, NotJson;

    /** Definitive format verdicts: re-checking the
     *  same link will never turn it into an Aniyomi
     *  list, so Add Repo does not keep it saved. */
    val definitive: Boolean
        get() = this == CloudStream ||
            this == Seanime || this == Mangayomi ||
            this == Kototoro || this == Unsupported
}

object RepoIndex {
    private val gson = Gson()

    /** Classify one repo body by shape alone. Pure. */
    fun detectRepoFormat(body: String): RepoFormat {
        val root = runCatching {
            JsonParser.parseString(body)
        }.getOrNull() ?: return RepoFormat.NotJson
        if (root.isJsonObject) {
            val obj = root.asJsonObject
            // CloudStream repo.json: { name, description,
            // manifestVersion, pluginLists: [...] }.
            // Kototoro/Kotatsu hub: { sites: [...] }.
            return when {
                obj.has("pluginLists") ->
                    RepoFormat.CloudStream
                obj.has("sites") &&
                    obj.get("sites")?.isJsonArray == true ->
                    RepoFormat.Kototoro
                else -> RepoFormat.Unsupported
            }
        }
        if (!root.isJsonArray) return RepoFormat.Unsupported
        val arr = root.asJsonArray
        if (arr.size() == 0) return RepoFormat.Aniyomi
        var aniyomi = false
        var cloudStream = false
        var seanime = false
        var mangayomi = false
        for (el in arr) {
            val obj = runCatching { el.asJsonObject }
                .getOrNull() ?: continue
            when {
                // Aniyomi extension entry.
                obj.has("pkg") && obj.has("apk") &&
                    obj.has("sources") -> aniyomi = true
                // CloudStream plugins.json entry (.cs3).
                obj.has("internalName") &&
                    (obj.has("apiVersion") ||
                        obj.get("url")?.takeIf {
                            it.isJsonPrimitive
                        }?.asString?.contains(
                            ".cs3", ignoreCase = true
                        ) == true) -> cloudStream = true
                // Mangayomi/Anymex JS extension entry.
                obj.has("sourceCodeUrl") ||
                    (obj.has("lang") && obj.has("baseUrl") &&
                        obj.has("typeSource")) ->
                    mangayomi = true
                // Seanime marketplace entry.
                obj.has("manifestURI") ||
                    obj.get("type")?.takeIf {
                        it.isJsonPrimitive
                    }?.asString?.equals(
                        "onlinestream-provider", true
                    ) == true -> seanime = true
            }
        }
        // Mixed arrays judged whole (reviewer fix):
        // installable Aniyomi rows win over foreign
        // rows beside them; a purely foreign list is
        // named by its format, never masked by the
        // first entry seen.
        return when {
            aniyomi -> RepoFormat.Aniyomi
            cloudStream -> RepoFormat.CloudStream
            mangayomi -> RepoFormat.Mangayomi
            seanime -> RepoFormat.Seanime
            else -> RepoFormat.Unsupported
        }
    }

    /** Short plain words for a non-Aniyomi repo, shared
     *  by Add Repo and every refresh error so the same
     *  link never reads as a generic load failure. */
    fun unsupportedRepoMessage(
        format: RepoFormat,
        repoName: String
    ): String = when (format) {
        RepoFormat.CloudStream ->
            "CloudStream format not supported yet — " +
                "planned for a future update."
        RepoFormat.Seanime ->
            "That's a Seanime list — turn Seanime on " +
                "in Repositories instead."
        RepoFormat.Mangayomi ->
            "Mangayomi format not supported yet — " +
                "planned for a future update."
        RepoFormat.Kototoro ->
            "Kototoro format not supported yet — " +
                "planned for a future update."
        RepoFormat.Unsupported ->
            "That link isn't an Aniyomi repo list, " +
                "so its sources can't install here."
        RepoFormat.NotJson ->
            "That link didn't return a repo list — " +
                "check the link and try again."
        RepoFormat.Aniyomi ->
            "Couldn't load the $repoName repo — " +
                "check the link and connection, " +
                "then tap Refresh."
    }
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
    fun fetch(url: String): List<RepoExtension>? =
        fetchWithFormat(url).extensions

    /** One repo fetch with its shape verdict: a
     *  non-Aniyomi body answers with [format] set and
     *  no extensions, never as a bare failure. */
    data class FetchResult(
        val extensions: List<RepoExtension>?,
        val format: RepoFormat? = null
    )

    fun fetchWithFormat(url: String): FetchResult {
        if (!url.startsWith("https://", ignoreCase = true)) {
            return FetchResult(null)
        }
        return try {
            val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build()
            client.newCall(req).execute().use { res ->
                // A non-2xx response is a repo that didn't
                // answer, not a body we try (and fail) to
                // parse as JSON.
                if (!res.isSuccessful) return FetchResult(null)
                val body = res.body?.string()
                    ?: return FetchResult(null)
                val format = detectRepoFormat(body)
                if (format != RepoFormat.Aniyomi) {
                    return FetchResult(null, format)
                }
                val arr = JsonParser.parseString(body).asJsonArray
                FetchResult(
                    arr.mapNotNull { el ->
                        runCatching { gson.fromJson(el, RepoExtension::class.java) }.getOrNull()
                    },
                    format
                )
            }
        } catch (e: Exception) {
            FetchResult(null)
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
        val totalRepos: Int,
        // Patch 2 Add Repo: which repos answered/failed,
        // by URL, so a failure is named plainly instead
        // of silent nothing; and the UNMERGED rows, so an
        // added repo's own list shows its sources even
        // when another repo lists the same source (the
        // cross-repo merge hid them from its tab).
        val answeredRepoUrls: List<String> = emptyList(),
        val failedRepoUrls: List<String> = emptyList(),
        val allRows: List<SourceInfo> = rows,
        // Patch 1: repos that answered in a shape this
        // app cannot install (CloudStream repo.json
        // above all), by URL — refresh/Add Repo name
        // the format plainly instead of "couldn't load".
        val unsupportedRepoFormats:
            Map<String, RepoFormat> = emptyMap()
    )

    /** No built-in rows any more (1.22.45): the app
     *  ships zero sources. Kept as an always-empty
     *  road so catalogue merging stays one shape. */
    fun builtinRows(context: android.content.Context): List<SourceInfo> =
        emptyList()

    /** APK directory for one index URL, any index shape
     *  (index.min.json / index.json, query kept off the
     *  file road). Pure, contract-tested. */
    fun apkBaseFor(repoUrl: String): String {
        val clean = repoUrl.substringBefore('?')
            .substringBefore('#').trimEnd('/')
        val dir = clean.substringBeforeLast('/', clean)
        return dir + "/apk/"
    }

    /** Parse one index body into installable rows for
     *  [repoUrl] — the exact Aniyomi/Yuzono/Salman shape.
     *  Null when the body is not a JSON array at all;
     *  an answered empty index is an empty list. Pure
     *  apart from Gson, contract-tested with the owner's
     *  exact-link shape. */
    fun parseIndexBody(
        body: String,
        repoUrl: String
    ): List<SourceInfo>? {
        val arr = runCatching {
            JsonParser.parseString(body).asJsonArray
        }.getOrNull() ?: return null
        val extensions = arr.mapNotNull { el ->
            runCatching {
                gson.fromJson(el, RepoExtension::class.java)
            }.getOrNull()
        }
        val apkBase = apkBaseFor(repoUrl)
        val out = mutableListOf<SourceInfo>()
        for (ext in extensions) {
            if (ext.apk.isNullOrBlank()) continue
            if (ext.pkg.isNullOrBlank() ||
                !ExtensionLoader.isValidPackageName(ext.pkg)
            ) {
                continue
            }
            val apkUrl = when {
                ext.apk.startsWith(
                    "https://", ignoreCase = true
                ) -> ext.apk
                ext.apk.contains("://") -> continue
                else -> apkBase + ext.apk
            }
            for (src in ext.sources.orEmpty()) {
                val srcName: String? = src.name
                if (srcName.isNullOrBlank()) continue
                val srcId: String? = src.id
                val srcLang: String? = src.lang
                out += SourceInfo(
                    id = srcId?.takeIf { it.isNotBlank() }
                        ?: (ext.pkg + "|" + srcName),
                    name = srcName,
                    language = srcLang.orEmpty(),
                    version = ext.version.orEmpty(),
                    repoUrl = repoUrl,
                    implemented = true,
                    pkg = ext.pkg,
                    apkUrl = apkUrl,
                    versionCode = ext.code
                )
            }
        }
        return out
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
        val answeredUrls = mutableListOf<String>()
        val failedUrls = mutableListOf<String>()
        val unsupportedFormats =
            mutableMapOf<String, RepoFormat>()
        val repos = (listOf(REPO_YUZONO, REPO_SALMAN) + extraRepos).distinct()
        for (repo in repos) {
            // The index's `apk` field is just a filename; the
            // real file lives under <index-dir>/apk/<file>
            // for index.min.json AND index.json shapes,
            // with or without a query on the index link.
            val apkBase = apkBaseFor(repo)
            val fetchedRepo = fetchWithFormat(repo)
            val extensions = fetchedRepo.extensions
            if (extensions == null) {
                failedUrls += repo
                fetchedRepo.format
                    ?.takeIf { it != RepoFormat.Aniyomi }
                    ?.let { unsupportedFormats[repo] = it }
                continue
            }
            answered++
            answeredUrls += repo
            for (ext in extensions) {
                // No APK filename means this extension can never be
                // installed — don't emit dead rows for it.
                if (ext.apk.isNullOrBlank()) continue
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
                for (src in ext.sources.orEmpty()) {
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
            totalRepos = repos.size,
            answeredRepoUrls = answeredUrls,
            failedRepoUrls = failedUrls,
            allRows = network + builtins,
            unsupportedRepoFormats = unsupportedFormats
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
 * Origin kind of a source row (row 350): a Seanime
 * provider and an APK extension are different origins
 * even when name + language read identical (owner:
 * Anikoto installed from another source, Seanime also
 * has it — two English rows that looked the same).
 * Identity is origin-kind + package + name, never
 * name + language: cross-kind twins never merge,
 * suppress or bind to each other, while the same APK
 * package listed by two repos stays one card (the
 * settled catalogue behaviour). Pure.
 */
fun sourceOriginKind(repoUrl: String?, pkg: String?): String =
    if (repoUrl == REPO_SEANIME || isSeanimePkg(pkg)) {
        "seanime"
    } else {
        "apk"
    }

/** Catalogue identity with origin kind (row 350). */
fun catalogueIdentityKey(row: SourceInfo): String =
    sourceOriginKind(row.repoUrl, row.pkg) + "|" +
        sourceIdentityKey(row.pkg, row.name)

/** Installed-row identity with origin kind (row 350). */
fun installedIdentityKey(row: InstalledSource): String =
    sourceOriginKind(row.repoUrl, row.pkg) + "|" +
        sourceIdentityKey(row.pkg, row.name)

/**
 * Plain provenance label under a source name (row
 * 350): Seanime / Installed from storage / Sources
 * pack / Built-in / the repo's own name. Exact
 * host+owner matching, never a URL substring, so a
 * custom repo mentioning a known name cannot borrow
 * its label. Pure; the Manage row label delegates
 * here so every screen says the same words.
 */
fun sourceProvenanceLabel(
    repoUrl: String?,
    origin: String? = null,
    pkg: String? = null
): String {
    val url = repoUrl.orEmpty()
    return when {
        url == REPO_SEANIME || isSeanimePkg(pkg) ->
            "Seanime"
        origin == SourceOrigin.FILE ||
            url == SourcePackImport.REPO_FILE ->
            "Installed from storage"
        origin == SourceOrigin.PACK ||
            url == SourcePackImport.REPO_PACK ->
            "Sources pack"
        origin == SourceOrigin.BUILTIN ||
            origin == SourceOrigin.PRESERVED ||
            url == REPO_BUILTIN -> "Built-in"
        else -> repoProvenanceName(url)
    }
}

/** Repo display name from its index URL (exact
 *  host+owner, custom repos named by owner/repo
 *  path so two repos on one host never collide). */
fun repoProvenanceName(repoUrl: String): String {
    val clean = repoUrl.substringBefore('?')
        .substringBefore('#').trim()
    val host = clean.substringAfter("://", "")
        .substringBefore('/').substringBefore(':')
        .lowercase()
    val pathParts = clean.substringAfter("://", "")
        .substringAfter('/', "")
        .split('/').filter { it.isNotBlank() }
    val owner = pathParts.getOrNull(0)?.lowercase()
    return when {
        repoUrl == REPO_BUILTIN -> "Built-in"
        repoUrl == SourcePackImport.REPO_PACK ->
            "Sources pack"
        repoUrl == SourcePackImport.REPO_FILE ->
            "Installed from storage"
        repoUrl == REPO_SEANIME -> "Seanime"
        host in setOf(
            "raw.githubusercontent.com", "github.com"
        ) && owner == "yuzono" -> "Yuzono"
        host in setOf(
            "raw.githubusercontent.com", "github.com"
        ) && owner == "salmanbappi" -> "Salman"
        host in setOf(
            "raw.githubusercontent.com", "github.com"
        ) && owner == "aniyomiorg" -> "Aniyomi"
        else -> {
            val parts = listOf(host) + pathParts
            val trimmed = parts.map {
                it.removeSuffix("index.min.json")
                    .removeSuffix("index.json")
            }.filter { it.isNotBlank() }
            when {
                trimmed.size >= 3 ->
                    trimmed[1] + "/" + trimmed[2]
                trimmed.size == 2 ->
                    trimmed[0] + "/" + trimmed[1]
                trimmed.isNotEmpty() -> trimmed[0]
                else -> "Added repo"
            }
        }
    }
}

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
            else -> catalogueIdentityKey(row)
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
    val keys = live.map { installedIdentityKey(it) }.toSet()
    // Built-in vs repo twin: same normalised name +
    // language under a different package is the same
    // source already installed — never a second card.
    val nameLang = live.filter {
        // Our copy, however it arrived (bundled built-in
        // in a proof build, or sources pack in any
        // build), suppresses the repo twin card.
        it.origin == SourceOrigin.PACK ||
            it.origin == SourceOrigin.PRESERVED ||
            it.origin == SourceOrigin.BUILTIN ||
            it.repoUrl == REPO_BUILTIN
    }.map {
        it.name.lowercase().filter { c -> c.isLetterOrDigit() } +
            "|" + it.language.lowercase()
    }.toSet()
    return rows.filter {
        catalogueIdentityKey(it) !in keys &&
            // Row 350: name+language suppression is an
            // APK-twin rule only. A Seanime provider
            // beside our APK copy is a different
            // origin the viewer may still install —
            // never suppressed, never merged.
            (sourceOriginKind(it.repoUrl, it.pkg) ==
                "seanime" ||
                (it.name.lowercase()
                    .filter { c -> c.isLetterOrDigit() } +
                    "|" + it.language.lowercase()) !in
                    nameLang)
    }
}

/** The installed record matching this catalogue row's identity, if any. */
fun SourceInfo.installedRecordIn(installed: List<InstalledSource>): InstalledSource? {
    val key = catalogueIdentityKey(this)
    return installed.firstOrNull {
        installedIdentityKey(it) == key
    }
}



/**
 * Partial catalogue merge (Patch 2 Add Repo root cause):
 * when one repo fails, the old road kept the WHOLE old
 * catalogue and silently discarded every row that DID
 * answer — including a just-added repo's sources, so
 * adding a repo looked like nothing happened. Now rows
 * from answered repos replace their cached rows, rows
 * from unanswered repos keep their cached copy, and a
 * newly added repo's list appears immediately. Pure.
 */
fun mergePartialCatalogue(
    cached: List<SourceInfo>,
    fetched: List<SourceInfo>,
    answeredRepoUrls: List<String>
): List<SourceInfo> {
    if (answeredRepoUrls.isEmpty()) return cached
    val answered = answeredRepoUrls.toSet()
    val kept = cached.filter { it.repoUrl !in answered }
    return kept + fetched.filter { it.repoUrl in answered }
}
