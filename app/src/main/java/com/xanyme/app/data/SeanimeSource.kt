package com.xanyme.app.data

import android.content.Context
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Track
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.NetworkHelper
import okhttp3.Headers
import okhttp3.Request
import okhttp3.Response
import java.io.File
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Seanime source + install store (Patch 3).
 *
 * A Seanime provider becomes a normal catalogue
 * source: search (AniList-media matching on the
 * Details road, plain query elsewhere), episodes,
 * servers grouped Sub/Dub in plain words, HLS/MP4
 * + subtitle languages into the existing Quality /
 * player / external roads. Popular/Latest are not
 * provided by this extension kind — the source page
 * is search-only with a plain note, and Details art
 * is AniList's. Install = manifest + payload into
 * app-private storage with a SHA-256 pin; no APK,
 * works on the Jio box like source files do.
 */

/** AniList media for the Details matching road:
 *  TitleMatcher deposits it before searching a
 *  Seanime source, so the provider's search receives
 *  the real media object (titles, synonyms, year),
 *  not just a query string. Short-lived, per source. */
object SeanimeMediaHint {
    private data class Hint(val media: Media, val at: Long)
    private val hints = ConcurrentHashMap<Long, Hint>()

    fun put(sourceId: Long, media: Media) {
        hints[sourceId] = Hint(media, System.currentTimeMillis())
    }

    fun consume(sourceId: Long): Media? {
        val hint = hints.remove(sourceId) ?: return null
        return if (System.currentTimeMillis() - hint.at <
            120_000L
        ) {
            hint.media
        } else {
            null
        }
    }
}

/** AniList poster by normalised result title,
 *  ten minutes — re-searching never re-asks
 *  AniList for a title already ANSWERED,
 *  including an answered "no exact match" (null
 *  cover). A rejected/errored alias is never put
 *  here (see seanimePosterCacheable): unknown is
 *  not "no poster". Bounded; a full cache simply
 *  clears. */
private object SeanimePosterTitleCache {
    private const val TTL_MS = 10 * 60_000L
    private val cache = ConcurrentHashMap<
        String, Pair<Long, String?>
    >()

    /** Cached cover, or null when unknown/expired.
     *  [known] separates "answered: no poster" from
     *  "never asked". */
    fun get(title: String): Pair<Boolean, String?> {
        val key = seanimeTitleNorm(title)
        val hit = cache[key] ?: return false to null
        if (System.currentTimeMillis() - hit.first >
            TTL_MS
        ) {
            cache.remove(key)
            return false to null
        }
        return true to hit.second
    }

    fun put(title: String, cover: String?) {
        if (cache.size > 512) cache.clear()
        cache[seanimeTitleNorm(title)] =
            System.currentTimeMillis() to cover
    }
}

/** Observable poster art (normalised title to
 *  cover URL): every AniList fill — first screen,
 *  cache hit, background chunk — publishes a NEW
 *  map here, and the source-browse grid collects
 *  it on phone and TV alike. The old road only
 *  mutated SAnime.thumbnail_url behind the same
 *  list instance, so background fills never
 *  recomposed and stayed invisible until a
 *  scroll. Provider-stated art is never published
 *  here and always wins on the card; this map
 *  only fills blanks. */
object SeanimePosterArt {
    private val _art =
        kotlinx.coroutines.flow.MutableStateFlow<
            Map<String, String>
        >(emptyMap())
    val art: kotlinx.coroutines.flow.StateFlow<
        Map<String, String>
    > = _art

    fun publish(found: Map<String, String>) {
        if (found.isEmpty()) return
        while (true) {
            val current = _art.value
            val merged =
                seanimePosterArtMerge(current, found)
            if (merged === current) return
            if (_art.compareAndSet(current, merged)) {
                return
            }
        }
    }
}

/** Background poster enrichment: chunks past the
 *  first screenful fill in while the viewer
 *  scrolls — search results never wait on art.
 *  App-scoped, bounded by the caller's cap. */
private val seanimePosterScope =
    kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() +
            kotlinx.coroutines.Dispatchers.IO
    )

private const val SEANIME_REF_PREFIX = "seanime-ref:"

private fun encodeRef(obj: JsonObject): String =
    SEANIME_REF_PREFIX + Gson().toJson(obj)

private fun decodeRef(url: String): JsonObject? {
    if (!url.startsWith(SEANIME_REF_PREFIX)) return null
    return runCatching {
        JsonParser.parseString(
            url.removePrefix(SEANIME_REF_PREFIX)
        ).asJsonObject
    }.getOrNull()
}

private fun JsonObject.s(key: String): String =
    runCatching {
        get(key)?.takeIf { it.isJsonPrimitive }
            ?.asString.orEmpty()
    }.getOrDefault("")

/** Provider-stated video headers, as a map (pure).
 *
 *  Only Host is stripped — the HTTP stack owns it
 *  per request, and a stated Host for the embed
 *  page breaks the CDN request. Cookie is KEPT:
 *  a provider that states a Cookie states the
 *  credential its stream needs, and dropping it
 *  (the old road) handed the player a link that
 *  403s exactly where the provider said it would
 *  work. Repeated Cookie entries merge into one
 *  "; "-joined value, and a cookie NAME stated
 *  again takes its LAST value only — keeping both
 *  "a=1; a=2" hands the server whichever it reads
 *  first, which is the stale one the provider
 *  replaced. Other case-variant duplicates fold
 *  to the last value.
 *
 *  Cookie-ONLY stated headers gain the fallback
 *  Referer / User-Agent here, in Seanime: a
 *  non-empty stated set suppresses the bridge's
 *  source-headers fallback (stated headers ride
 *  exactly), so without this the stream would go
 *  out with a cookie and no Referer/UA at all —
 *  the bare shape referer-strict CDNs refuse.
 *  Any other stated set rides exactly as stated,
 *  and an empty set stays empty so the bridge
 *  fallback still applies. */
internal fun seanimeVideoHeaderMap(
    stated: List<Pair<String, String>>,
    fallbackReferer: String?,
    fallbackUserAgent: String?
): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    val keyByLower = HashMap<String, String>()
    for ((rawName, rawValue) in stated) {
        val name = rawName.trim()
        val value = rawValue.trim()
        if (name.isBlank() || value.isBlank()) continue
        val lower = name.lowercase()
        if (lower == "host") continue
        val existingKey = keyByLower[lower]
        when {
            lower == "cookie" -> {
                // Merge by cookie name, last value
                // wins (within one stated value too).
                // Names are case-sensitive, as
                // cookies are; a bare pair with no
                // "=" keys on itself. First-stated
                // name order stands.
                val key = existingKey ?: name.also {
                    keyByLower[lower] = it
                }
                val byName = LinkedHashMap<String, String>()
                val statedPairs = listOfNotNull(
                    out[key], value
                ).flatMap { it.split(';') }
                for (pair in statedPairs) {
                    val trimmed = pair.trim()
                    if (trimmed.isEmpty()) continue
                    val cookieName = trimmed
                        .substringBefore('=').trim()
                    if (cookieName.isEmpty()) continue
                    byName[cookieName] = trimmed
                }
                if (byName.isEmpty()) {
                    out.remove(key)
                    keyByLower.remove(lower)
                } else {
                    out[key] = byName.values
                        .joinToString("; ")
                }
            }
            existingKey == null -> {
                keyByLower[lower] = name
                out[name] = value
            }
            else -> out[existingKey] = value
        }
    }
    val cookieOnly = out.isNotEmpty() &&
        out.keys.all { it.equals("cookie", true) }
    if (cookieOnly) {
        fallbackReferer?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { out["Referer"] = it }
        fallbackUserAgent?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { out["User-Agent"] = it }
    }
    return out
}

class SeanimeSource(
    private val context: Context,
    val manifest: SeanimeManifest,
    private val payload: String
) : AnimeHttpSource(), ConfigurableAnimeSource {

    override val name: String = manifest.name
    override val lang: String =
        manifest.lang.lowercase().ifBlank { "multi" }
    override val id: Long = seanimeSourceId(manifest.id)
    override val supportsLatest: Boolean = false

    /** Site home for the Unlock door, when the author
     *  declared one; observed from search results
     *  otherwise (first result URL's origin). */
    @Volatile
    private var observedBaseUrl: String =
        // Validated (Patch 4): a placeholder/CDN
        // website in the manifest is not the site.
        SourceDomain.validatedSiteBase(
            manifest.website
        ).orEmpty()

    override val baseUrl: String
        // Row 333: effective domain wins over declared/
        // observed; changing it closes the session in
        // Source Settings so userConfig/fetch reload.
        get() = SourceDomain.effectiveBase(
            id, observedBaseUrl
        ) ?: observedBaseUrl

    /** The OLD base this source stated/observed, never
     *  the effective (possibly new-domain) baseUrl.
     *  Staged Test re-derives its old host from this
     *  after stages (final review P1): baseUrl during
     *  a Test IS the typed new domain, so reading it
     *  would hide old-API answers. Blank = not stated. */
    val statedBaseUrl: String
        get() = observedBaseUrl

    private var session: SeanimeSession? = null
    private var settingsCache: Pair<List<String>, Boolean>? =
        null

    @Synchronized
    private fun session(
        manual: Boolean = false
    ): SeanimeSession {
        // A session that died (stack overflow poisoned
        // its isolate) is replaced, never reused.
        // A MANUAL call never queues on a busy
        // isolate's monitor behind background work
        // (reviewer P1): it gets a fresh isolate and
        // the busy one is abandoned (its call stays
        // bounded by the run gate + fetch caps).
        session?.takeIf {
            !it.isClosed && !(manual && it.inCall)
        }?.let { return it }
        if (manual) {
            session?.takeIf { it.inCall }?.abandon()
        }
        session = null
        val stripped = SeanimeTsStrip.strip(payload)
        val created = SeanimeSession(
            context, manifest, id, stripped
        )
        session = created
        return created
    }

    @Synchronized
    fun closeSession() {
        runCatching { session?.close() }
        session = null
        settingsCache = null
    }

    /** Row 334 reviewer-fixed: stall eviction +
     *  timeout in callProvider; a stack overflow is
     *  deterministic for the same call, so it is NOT
     *  retried on a fresh isolate (that only doubled
     *  the wait) — the poisoned session is evicted
     *  and the plain error stands. A call that stalls
     *  past the bound abandons its session (never
     *  reused) and answers plainly; the abandoned
     *  thread stays bounded by the run gate and the
     *  fetch/sleep caps. */
    private fun callProvider(
        method: String,
        argJson: String?,
        secondArgJson: String? = null
    ): com.google.gson.JsonElement? {
        // Row 349: provider calls run on a big-stack
        // thread, and the isolate is BORN on that
        // same road. The embedded QuickJS recurses
        // in C over long regexp spans / deep data
        // (AnimeGG search over a 100-result page
        // died "ran in circles" on a default stack);
        // 16 MB is virtual until touched, at most
        // two isolates run at once (run gate), and
        // the prelude's windowed regexp recovery is
        // the second net under this one.
        val executor = java.util.concurrent
            .Executors.newSingleThreadExecutor { r ->
                Thread(
                    null, r, "seanime-call",
                    16L * 1024 * 1024
                ).apply {
                    isDaemon = true
                }
            }
        val current = java.util.concurrent.atomic
            .AtomicReference<SeanimeSession?>(null)
        // Provider timeout = remaining walk budget
        // (1.22.54), never a fixed 75s: the candidate
        // deadline the bridge registered governs; with
        // no candidate live (install warm-up, direct
        // search) a plain 30s cap stands.
        val remainingMs = eu.kanade.tachiyomi.network
            .RequestDeadline.remainingMs(id)
        val manual = eu.kanade.tachiyomi.network
            .RequestDeadline.isManual(id)
        val timeoutMs = (remainingMs ?: 30_000L)
            .coerceIn(1_000L, 60_000L)
        // This candidate's own deadline entry,
        // captured HERE (the caller's context names
        // it) and carried onto the executor thread:
        // its fetch registers under it alone, and a
        // timeout cancels it alone — never whichever
        // sibling happens to govern by then
        // (second-review P1).
        val ownEntry = eu.kanade.tachiyomi.network
            .RequestDeadline.governing(id)
        try {
            val future = executor.submit<
                com.google.gson.JsonElement?> {
                eu.kanade.tachiyomi.network
                    .RequestDeadline.withEntry(ownEntry) {
                        val session = session(manual)
                        current.set(session)
                        session.call(
                            method, argJson,
                            secondArgJson,
                            manual = manual,
                            timeoutMs = timeoutMs
                        )
                    }
            }
            return try {
                future.get(
                    timeoutMs,
                    java.util.concurrent.TimeUnit.MILLISECONDS
                )
            } catch (e: java.util.concurrent
                .TimeoutException) {
                val wedged = current.get()
                wedged?.abandon()
                // Kill its in-flight fetch too; the next
                // call builds a fresh isolate. Only the
                // governing candidate entry is cancelled
                // (reviewer P1): cancelSource also killed
                // a sibling manual Play/drain candidate
                // for this same source.
                ownEntry?.let { entry ->
                    eu.kanade.tachiyomi.network
                        .RequestDeadline.cancel(entry)
                }
                synchronized(this) {
                    if (wedged != null &&
                        session === wedged
                    ) {
                        session = null
                        settingsCache = null
                    }
                }
                throw SeanimeProviderException(
                    "$name took too long and was stopped " +
                        "— try again or another source"
                )
            } catch (e: java.util.concurrent
                .ExecutionException) {
                val cause = e.cause ?: e
                if (cause is SeanimeProviderException) {
                    throw cause
                }
                throw SeanimeProviderException(
                    cause.message?.lineSequence()
                        ?.firstOrNull()?.take(200)
                        ?: "$name failed"
                )
            }
        } finally {
            executor.shutdownNow()
        }
    }

    /** getSettings, fetched at install/search and
     *  cached ONLY on a real answer (1.22.54): a
     *  failure is never cached as empty servers /
     *  no-dub, so the next call retries honestly
     *  instead of serving a fake "Default" server. */
    private fun settings(): Pair<List<String>, Boolean> {
        settingsCache?.let { return it }
        val value = callProvider("getSettings", null)
        val obj = value?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?: throw SeanimeProviderException(
                "$name did not state its servers — " +
                    "try again or another source"
            )
        val servers = obj.getAsJsonArray("episodeServers")
            ?.mapNotNull {
                it.takeIf { e -> e.isJsonPrimitive }
                    ?.asString?.trim()
                    ?.takeIf { s -> s.isNotBlank() }
            }?.distinct().orEmpty()
        val dub = obj.get("supportsDub")
            ?.takeIf { it.isJsonPrimitive }
            ?.asBoolean ?: false
        val result = servers to dub
        settingsCache = result
        return result
    }

    /** Warm getSettings off the play road (install):
     *  failure caches nothing and is retried at
     *  search/play. */
    fun warmSettings() {
        Thread {
            runCatching { settings() }
        }.apply {
            isDaemon = true
            name = "seanime-warm"
        }.start()
    }

    // ---- Catalogue: search only ----

    override suspend fun getPopularAnime(
        page: Int
    ): AnimesPage = AnimesPage(emptyList(), false)

    override suspend fun getLatestUpdates(
        page: Int
    ): AnimesPage = AnimesPage(emptyList(), false)

    override suspend fun getSearchAnime(
        page: Int,
        query: String,
        filters: AnimeFilterList
    ): AnimesPage {
        if (page > 1 || query.isBlank()) {
            return AnimesPage(emptyList(), false)
        }
        val media = SeanimeMediaHint.consume(id)
        val results = mutableListOf<SAnime>()
        // Row 334 identity join: same provider id is
        // ONE row. Sub + Dub + both arrivals merge to
        // subOrDub=both instead of duplicate rows
        // (Anikoto duplicate English rows).
        val indexById = mutableMapOf<String, Int>()
        // Reviewer fix: sub/dub arrivals of the same
        // show often carry DIFFERENT provider ids
        // (Anikoto duplicate English rows). Merge by
        // normalised title + language when the sides
        // differ, preserving BOTH ids in the ref so
        // episodes/servers keep dub identity.
        val indexByTitleLang = mutableMapOf<String, Int>()
        fun titleLangKey(
            title: String, obj: JsonObject
        ): String {
            val lang = listOf(
                "lang", "language", "audioLanguage"
            ).firstNotNullOfOrNull {
                obj.s(it).trim().takeIf { v ->
                    v.isNotBlank()
                }
            }?.lowercase().orEmpty()
            val norm = title.lowercase()
                .filter { it.isLetterOrDigit() }
            return "$norm|$lang"
        }
        fun collect(dub: Boolean) {
            val opts = JsonObject()
            opts.add("media", mediaJson(media, query))
            opts.addProperty("query", query)
            opts.addProperty("dub", dub)
            opts.addProperty(
                "year", media?.seasonYear ?: 0
            )
            val value = callProvider(
                "search", Gson().toJson(opts)
            )
            val array = value?.takeIf { it.isJsonArray }
                ?.asJsonArray ?: return
            for (el in array) {
                val obj = el.takeIf { it.isJsonObject }
                    ?.asJsonObject ?: continue
                val resultId = obj.s("id")
                val title = obj.s("title").trim()
                if (resultId.isBlank() || title.isBlank()) {
                    continue
                }
                val subOrDub = obj.s("subOrDub")
                    .ifBlank { if (dub) "dub" else "sub" }
                val titleKey = titleLangKey(title, obj)
                val existingIdx = indexById[resultId]
                    ?: indexByTitleLang[titleKey]?.takeIf {
                        idx ->
                        val oldSide = decodeRef(
                            results[idx].url
                        )?.s("subOrDub")?.lowercase()
                            .orEmpty()
                        val newSide =
                            subOrDub.lowercase()
                        // Merge only across sides (or
                        // into a both row): same-side
                        // same-title rows may be
                        // distinct seasons, kept apart.
                        oldSide != newSide ||
                            oldSide == "both" ||
                            newSide == "both"
                    }
                if (existingIdx != null) {
                    val existing = results[existingIdx]
                    val oldRef = decodeRef(existing.url)
                    val oldSide = oldRef?.s("subOrDub")
                        ?.lowercase().orEmpty()
                    val newSide = subOrDub.lowercase()
                    if (oldRef != null) {
                        // Preserve both identities.
                        when (newSide) {
                            "dub" -> {
                                oldRef.addProperty(
                                    "dubId", resultId
                                )
                                if (obj.s("url")
                                        .isNotBlank()
                                ) {
                                    oldRef.addProperty(
                                        "dubUrl",
                                        obj.s("url")
                                    )
                                }
                            }
                            "sub" -> {
                                oldRef.addProperty(
                                    "subId", resultId
                                )
                                if (obj.s("url")
                                        .isNotBlank()
                                ) {
                                    oldRef.addProperty(
                                        "subUrl",
                                        obj.s("url")
                                    )
                                }
                            }
                        }
                        if (oldSide == "sub" &&
                            oldRef.s("subId").isBlank()
                        ) {
                            oldRef.addProperty(
                                "subId", oldRef.s("id")
                            )
                        }
                        if (oldSide == "dub" &&
                            oldRef.s("dubId").isBlank()
                        ) {
                            oldRef.addProperty(
                                "dubId", oldRef.s("id")
                            )
                        }
                        if (oldSide != newSide &&
                            oldSide != "both" &&
                            newSide != "both"
                        ) {
                            oldRef.addProperty(
                                "subOrDub", "both"
                            )
                            existing.description =
                                seanimeSubOrDubWords("both")
                                    .takeIf {
                                        it.isNotBlank()
                                    }?.let {
                                        "$it · $name"
                                    }
                        }
                        existing.url = encodeRef(oldRef)
                    }
                    indexById[resultId] = existingIdx
                    continue
                }
                val poster = statedPoster(obj)
                val ref = JsonObject()
                ref.addProperty("id", resultId)
                ref.addProperty("title", title)
                ref.addProperty("url", obj.s("url"))
                ref.addProperty("subOrDub", subOrDub)
                if (!poster.isNullOrBlank()) {
                    ref.addProperty("image", poster)
                }
                observeBaseUrl(obj.s("url"))
                indexById[resultId] = results.size
                indexByTitleLang.putIfAbsent(
                    titleKey, results.size
                )
                when (subOrDub.lowercase()) {
                    "dub" -> ref.addProperty(
                        "dubId", resultId
                    )
                    "sub" -> ref.addProperty(
                        "subId", resultId
                    )
                }
                results += SAnime.create().apply {
                    url = encodeRef(ref)
                    this.title = title
                    // Poster: the provider's own art
                    // when it states any, else the
                    // AniList art of the show being
                    // matched (Details road) when this
                    // result really is that show by
                    // name. The plain-query road
                    // enriches from AniList below — a
                    // blank card is only for art truly
                    // missing, never a wrong poster.
                    thumbnail_url = poster
                        ?: media?.coverUrl()?.let { cover ->
                            seanimePosterMatch(
                                title,
                                listOf(
                                    mediaNames(media) to cover
                                )
                            )
                        }
                    description =
                        seanimeSubOrDubWords(subOrDub)
                            .takeIf { it.isNotBlank() }
                            ?.let { "$it · $name" }
                    initialized = true
                }
            }
        }
        // Dub is its own search in this contract; a
        // provider that supports it gets asked for
        // both sides so Quality can group Sub/Dub.
        // Row 349: one side failing never zeroes the
        // search — the other side is still asked,
        // and only both sides failing (with nothing
        // collected) answers with the first plain
        // error. Bounded: the same two searches as
        // before, never a retry loop.
        // Reviewer: a settings failure (incl. a
        // challenge on that call alone) must not zero
        // the search before either side is asked; the
        // collect roads surface their own failure.
        val supportsDub = runCatching { settings().second }
            .getOrDefault(false)
        var firstFailure: Throwable? = null
        runCatching { collect(dub = false) }
            .onFailure { firstFailure = it }
        if (supportsDub) {
            runCatching { collect(dub = true) }
                .onFailure {
                    if (firstFailure == null) {
                        firstFailure = it
                    }
                }
        }
        if (results.isEmpty() && firstFailure != null) {
            throw firstFailure!!
        }
        enrichPosters(results, query, media)
        return AnimesPage(results, false)
    }

    private fun mediaNames(media: Media): List<String> =
        listOfNotNull(
            media.title?.english,
            media.title?.romaji,
            media.title?.native
        ) + media.synonyms.orEmpty()

    /** Poster art the provider itself stated, under
     *  any of the field names providers use. The
     *  documented contract carries no image field, so
     *  most providers state none — AniList art below
     *  is the normal road, this is the bonus. */
    private fun statedPoster(obj: JsonObject): String? {
        val resultUrl = obj.s("url")
        for (key in listOf(
            "image", "imageUrl", "poster", "posterUrl",
            "thumbnail", "thumbnailUrl", "cover",
            "coverUrl", "img", "picture"
        )) {
            seanimePosterUrl(obj.s(key), resultUrl)
                ?.let { return it }
            val nested = runCatching {
                obj.getAsJsonObject(key)
            }.getOrNull() ?: continue
            for (inner in listOf("url", "src", "large")) {
                seanimePosterUrl(nested.s(inner), resultUrl)
                    ?.let { return it }
            }
        }
        return null
    }

    /**
     * Fill blank search posters from AniList art by
     * each result's OWN title, batched. Provider
     * art first (already set, never overwritten),
     * cache by normalised title, first screenful
     * (24 distinct titles) in aliased
     * Page(perPage: 10) requests of 12 titles with
     * a short cap so search is never blocked by
     * art, the rest in background chunks through
     * the rate gate as the grid scrolls. Every
     * fill also publishes to [SeanimePosterArt]
     * so background art appears without a scroll,
     * phone and TV. Exact/canonical-unique
     * acceptance against up to ten candidates only
     * — never a wrong poster (Patch 3). An
     * answered-no-match title with a season/OVA/
     * part suffix gets ONE background retry with
     * the base title as search word before its
     * "no poster" answer is cached. Only ANSWERED
     * titles are cached; a rejected alias stays
     * unknown and may be asked again on a later
     * search. Best-effort throughout.
     */
    private suspend fun enrichPosters(
        results: List<SAnime>,
        query: String,
        media: Media?
    ) {
        val blanks = results.filter {
            it.thumbnail_url.isNullOrBlank()
        }
        if (blanks.isEmpty()) return
        // Details road: the matched show's art for
        // results that are that show by exact name;
        // any other candidate still enriches below.
        media?.coverUrl()?.let { cover ->
            val candidate = listOf(
                mediaNames(media) to cover
            )
            val found = mutableMapOf<String, String>()
            blanks.forEach { anime ->
                seanimePosterMatch(anime.title, candidate)
                    ?.let {
                        anime.thumbnail_url = it
                        found[anime.title] = it
                    }
            }
            SeanimePosterArt.publish(found)
            if (blanks.all {
                    !it.thumbnail_url.isNullOrBlank()
                }
            ) {
                return
            }
        }
        // Details matching is not a poster grid:
        // no extra AniList search on that road.
        if (media != null) return

        // Distinct blank titles by NORMALISED name,
        // in result order, capped so a huge provider
        // list cannot turn into an unbounded AniList
        // walk. "(Sub)"/"(Dub)" twins of one show
        // share one lookup and one cache entry; the
        // first stated title is the search word
        // (side tag stripped at the AniList road).
        val byNorm = LinkedHashMap<
            String, Pair<String, MutableList<SAnime>>
        >()
        for (anime in blanks) {
            if (anime.thumbnail_url.isNullOrBlank()) {
                val key = seanimeTitleNorm(anime.title)
                if (key.isBlank()) continue
                val entry = byNorm.getOrPut(key) {
                    anime.title to mutableListOf()
                }
                entry.second.add(anime)
            }
        }
        val titles = byNorm.values
            .map { it.first }
            .take(240)
        if (titles.isEmpty()) return
        fun animesOf(title: String) =
            byNorm[seanimeTitleNorm(title)]?.second
                .orEmpty()

        // Cache first: every answered title fills at
        // once, all 200 on a re-search.
        val uncached = mutableListOf<String>()
        val cacheFound = mutableMapOf<String, String>()
        for (title in titles) {
            val (known, cover) =
                SeanimePosterTitleCache.get(title)
            if (known) {
                if (!cover.isNullOrBlank()) {
                    animesOf(title).forEach {
                        it.thumbnail_url = cover
                    }
                    cacheFound[title] = cover
                }
            } else {
                uncached += title
            }
        }
        SeanimePosterArt.publish(cacheFound)
        if (uncached.isEmpty()) return

        // One answered chunk: fills + caches, and
        // returns titles whose answered-no-match
        // still has a retry search word (Patch 3).
        // Those are NOT cached yet — caching "no
        // poster" before the retry would blank the
        // card for the cache's whole life.
        suspend fun applyAnswers(
            chunk: List<String>,
            found: List<List<Pair<List<String>, String>>?>,
            retryPending: MutableList<String>
        ) {
            val publish = mutableMapOf<String, String>()
            chunk.forEachIndexed { i, title ->
                val candidates = found.getOrNull(i)
                // Never cache a rejection: an
                // unanswered alias stays unknown.
                if (!seanimePosterCacheable(candidates)) {
                    return@forEachIndexed
                }
                val cover = seanimePosterExactMatch(
                    title, candidates
                )
                if (cover.isNullOrBlank() &&
                    seanimePosterRetrySearchTitle(
                        title
                    ) != null
                ) {
                    retryPending += title
                    return@forEachIndexed
                }
                SeanimePosterTitleCache.put(title, cover)
                if (!cover.isNullOrBlank()) {
                    animesOf(title).forEach {
                        it.thumbnail_url = cover
                    }
                    publish[title] = cover
                }
            }
            SeanimePosterArt.publish(publish)
        }

        suspend fun fillChunk(
            chunk: List<String>,
            maxGateWaitMs: Long? = null,
            retryPending: MutableList<String>
        ): Boolean {
            val found = try {
                AniListApi.postersByTitles(
                    chunk, maxGateWaitMs
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            } ?: return false
            applyAnswers(chunk, found, retryPending)
            return true
        }

        // Background retry: base-title search word,
        // exact acceptance against the full title.
        // Answered here caches cover or honest null;
        // unanswered stays unknown.
        suspend fun fillRetry(chunk: List<String>) {
            val words = chunk.map {
                seanimePosterRetrySearchTitle(it) ?: it
            }
            val found = try {
                AniListApi.postersByTitles(
                    chunk, searchWords = words
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                null
            } ?: return
            val publish = mutableMapOf<String, String>()
            chunk.forEachIndexed { i, title ->
                val candidates = found.getOrNull(i)
                if (!seanimePosterCacheable(candidates)) {
                    return@forEachIndexed
                }
                val cover = seanimePosterExactMatch(
                    title, candidates
                )
                SeanimePosterTitleCache.put(title, cover)
                if (!cover.isNullOrBlank()) {
                    animesOf(title).forEach {
                        it.thumbnail_url = cover
                    }
                    publish[title] = cover
                }
            }
            SeanimePosterArt.publish(publish)
        }

        val first = uncached.take(24)
        val rest = uncached.drop(24)
        // First screenful now (12-title chunks at
        // ten candidates each), but art never
        // blocks search: if the rate gate's wait
        // alone would eat most of the budget the
        // chunk is deferred untouched (no queueing,
        // no timeout inside the gate); a slow
        // AniList times out here and the titles
        // join the background walk instead.
        val firstRetry = mutableListOf<String>()
        val filledFirst = try {
            kotlinx.coroutines.withTimeoutOrNull(3_500L) {
                var ok = true
                for (chunk in first.chunked(12)) {
                    if (!fillChunk(
                            chunk,
                            maxGateWaitMs = 2_500L,
                            retryPending = firstRetry
                        )
                    ) {
                        ok = false
                        break
                    }
                }
                ok
            } ?: false
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            false
        }
        val background = if (filledFirst) {
            rest
        } else {
            first + rest
        }
        if (background.isNotEmpty() ||
            firstRetry.isNotEmpty()
        ) {
            seanimePosterScope.launch {
                val retry = mutableListOf<String>()
                if (filledFirst) {
                    retry += firstRetry
                }
                for (chunk in background.chunked(12)) {
                    runCatching {
                        fillChunk(
                            chunk, retryPending = retry
                        )
                    }
                }
                for (chunk in retry.chunked(12)) {
                    runCatching { fillRetry(chunk) }
                }
            }
        }
    }

    private fun mediaJson(
        media: Media?,
        query: String
    ): JsonObject {
        val obj = JsonObject()
        obj.addProperty("id", media?.id ?: 0)
        obj.addProperty("idMal", media?.idMal ?: 0)
        obj.addProperty(
            "englishTitle",
            media?.title?.english ?: query
        )
        obj.addProperty(
            "romajiTitle",
            media?.title?.romaji ?: query
        )
        val synonyms = JsonArray()
        val names = listOfNotNull(
            media?.title?.english,
            media?.title?.romaji,
            media?.title?.native
        ) + media?.synonyms.orEmpty() + query
        names.map { it.trim() }.filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .forEach { synonyms.add(it) }
        obj.add("synonyms", synonyms)
        obj.addProperty(
            "episodeCount", media?.episodes ?: 0
        )
        obj.addProperty("year", media?.seasonYear ?: 0)
        obj.addProperty("isAdult", media?.isAdult ?: false)
        obj.addProperty(
            "format", media?.format.orEmpty()
        )
        obj.addProperty(
            "status", media?.status.orEmpty()
        )
        return obj
    }

    private fun observeBaseUrl(url: String) {
        if (observedBaseUrl.isNotBlank()) return
        val match = Regex(
            """^(https?://[^/]+)""", RegexOption.IGNORE_CASE
        ).find(url.trim()) ?: return
        val origin = match.groupValues[1]
        val host = origin.substringAfter("://")
            .substringBefore(":")
        if (!seanimeHostIsPrivate(host) &&
            SourceDomain.validatedSiteBase(origin) != null
        ) {
            observedBaseUrl = SourceDomain
                .validatedSiteBase(origin) ?: origin
            // A domain profile saved while the observed
            // base was blank must start rewriting now
            // (reviewer fix), not stay inert.
            runCatching {
                SourceDomain.updateDeclaredBaseIfBlank(
                    context, id, origin
                )
            }
        }
    }

    // ---- Details / episodes ----

    override suspend fun getAnimeDetails(
        anime: SAnime
    ): SAnime {
        // No description in this contract: AniList
        // details carry the page. The poster found
        // at search time (provider art or AniList
        // art) is kept, never blanked here.
        if (anime.thumbnail_url.isNullOrBlank()) {
            decodeRef(anime.url)?.s("image")
                ?.takeIf { it.isNotBlank() }
                ?.let { anime.thumbnail_url = it }
        }
        anime.initialized = true
        return anime
    }

    override suspend fun getEpisodeList(
        anime: SAnime
    ): List<SEpisode> {
        val ref = decodeRef(anime.url)
            ?: throw SeanimeProviderException(
                "$name could not open this show " +
                    "(its saved link is not a $name link)"
            )
        val episodeSourceId = ref.s("subId")
            .ifBlank { ref.s("id") }
        val value = callProvider(
            "findEpisodes",
            Gson().toJson(episodeSourceId)
        )
        val array = value?.takeIf { it.isJsonArray }
            ?.asJsonArray ?: return emptyList()
        val subOrDub = ref.s("subOrDub")
        return array.mapNotNull { el ->
            val obj = el.takeIf { it.isJsonObject }
                ?.asJsonObject ?: return@mapNotNull null
            val epId = obj.s("id")
            if (epId.isBlank()) return@mapNotNull null
            val number = runCatching {
                obj.get("number")?.asFloat
            }.getOrNull() ?: 0f
            val epRef = JsonObject()
            epRef.addProperty("id", epId)
            epRef.addProperty("number", number)
            epRef.addProperty("url", obj.s("url"))
            epRef.addProperty("title", obj.s("title"))
            epRef.addProperty("subOrDub", subOrDub)
            if (ref.s("subId").isNotBlank()) {
                epRef.addProperty("subId", ref.s("subId"))
            }
            if (ref.s("dubId").isNotBlank()) {
                epRef.addProperty("dubId", ref.s("dubId"))
            }
            epRef.addProperty("showId", ref.s("id"))
            SEpisode.create().apply {
                url = encodeRef(epRef)
                name = obj.s("title").trim().ifBlank {
                    "Episode " +
                        number.toInt().takeIf { it > 0 }
                            ?.toString().orEmpty()
                }.trim()
                episode_number = number
                scanlator =
                    seanimeSubOrDubWords(subOrDub)
                        .takeIf { it.isNotBlank() }
            }
        }.sortedBy { it.episode_number }
    }

    override suspend fun getSeasonList(
        anime: SAnime
    ): List<SAnime> = emptyList()

    // ---- Servers / videos ----

    override suspend fun getHosterList(
        episode: SEpisode
    ): List<Hoster> {
        val ref = decodeRef(episode.url)
            ?: throw SeanimeProviderException(
                "$name could not open this episode"
            )
        val servers = settings().first
        if (servers.isEmpty()) {
            // Plain error, never a fake server row.
            throw SeanimeProviderException(
                "$name stated no servers for this " +
                    "episode — try another source"
            )
        }
        val side = ref.s("subOrDub").lowercase()
        if (side != "both") {
            return servers.map { server ->
                Hoster(
                    hosterUrl = episode.url,
                    hosterName = seanimeServerName(
                        ref.s("subOrDub"), server
                    ),
                    internalData = server
                )
            }
        }
        // Merged sub+dub row: both sides' servers,
        // each hoster carrying its own side + show id
        // so extraction asks the dub identity for dub
        // servers, never the sub id relabelled.
        val out = mutableListOf<Hoster>()
        for (oneSide in listOf("sub", "dub")) {
            val sideRef = JsonObject()
            for ((k, v) in ref.entrySet()) {
                sideRef.add(k, v)
            }
            sideRef.addProperty("subOrDub", oneSide)
            val sideShowId = if (oneSide == "dub") {
                ref.s("dubId")
            } else {
                ref.s("subId")
            }.ifBlank { ref.s("showId") }
                .ifBlank { ref.s("id") }
            sideRef.addProperty("sideShowId", sideShowId)
            for (server in servers) {
                out += Hoster(
                    hosterUrl = encodeRef(sideRef),
                    hosterName = seanimeServerName(
                        oneSide, server
                    ),
                    internalData = server
                )
            }
        }
        return out
    }

    override suspend fun getVideoList(
        hoster: Hoster
    ): List<Video> {
        hoster.videoList?.let { return it }
        val ref = decodeRef(hoster.hosterUrl)
            ?: throw SeanimeProviderException(
                "$name could not open this episode"
            )
        // Merged row, dub side: the episode id from
        // the sub list is not the dub episode. Ask
        // the dub show's episodes and match by number
        // so dub identity survives to extraction.
        var episodeIdForServer = ref.s("id")
        val sideShowId = ref.s("sideShowId")
        if (sideShowId.isNotBlank() &&
            ref.s("subOrDub").equals("dub", true) &&
            ref.s("dubId").isNotBlank()
        ) {
            val numberWanted = runCatching {
                ref.get("number")?.asFloat
            }.getOrNull() ?: 0f
            val dubEpisodes = runCatching {
                callProvider(
                    "findEpisodes",
                    Gson().toJson(sideShowId)
                )
            }.getOrNull()
            val match = dubEpisodes
                ?.takeIf { it.isJsonArray }?.asJsonArray
                ?.mapNotNull {
                    it.takeIf { e -> e.isJsonObject }
                        ?.asJsonObject
                }?.firstOrNull { obj ->
                    val n = runCatching {
                        obj.get("number")?.asFloat
                    }.getOrNull() ?: -1f
                    n == numberWanted &&
                        obj.s("id").isNotBlank()
                }
            if (match != null) {
                episodeIdForServer = match.s("id")
            } else {
                // Plain failure, never a silent sub
                // fallback (re-review P2): playing the
                // sub episode under a Dub label is a
                // wrong-language surprise.
                val epLabel = if (numberWanted > 0f) {
                    "episode " +
                        numberWanted.toInt()
                } else {
                    "this episode"
                }
                throw SeanimeProviderException(
                    "Dub $epLabel was not found on " +
                        "this source, so nothing was " +
                        "played — sub was not used " +
                        "instead. Try a Sub server or " +
                        "another episode."
                )
            }
        }
        val episodeObj = JsonObject()
        episodeObj.addProperty("id", episodeIdForServer)
        episodeObj.addProperty(
            "number",
            runCatching { ref.get("number")?.asFloat }
                .getOrNull() ?: 0f
        )
        episodeObj.addProperty("url", ref.s("url"))
        if (ref.s("title").isNotBlank()) {
            episodeObj.addProperty("title", ref.s("title"))
        }
        val server = hoster.internalData
            .ifBlank { "Default" }
        val value = callProvider(
            "findEpisodeServer",
            Gson().toJson(episodeObj),
            Gson().toJson(server)
        )
        val obj = value?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?: throw SeanimeProviderException(
                "Server $server returned no playable video"
            )
        // Stated headers ride exactly (Cookie kept,
        // Host stripped); a cookie-only set gains
        // the fallback Referer/UA in
        // [seanimeVideoHeaderMap] — see its note.
        val statedHeaders = runCatching {
            obj.getAsJsonObject("headers")
        }.getOrNull()?.entrySet()?.mapNotNull { (key, v) ->
            v.takeIf { it.isJsonPrimitive }?.asString
                ?.let { key to it }
        }.orEmpty()
        val fallbackReferer = listOf(
            baseUrl, ref.s("url")
        ).firstNotNullOfOrNull { candidate ->
            Regex(
                """^(https?://[^/]+)""",
                RegexOption.IGNORE_CASE
            ).find(candidate.trim())
                ?.groupValues?.get(1)?.plus("/")
        }
        val videoHeaders = Headers.Builder().apply {
            for ((key, valueText) in seanimeVideoHeaderMap(
                statedHeaders,
                fallbackReferer = fallbackReferer,
                fallbackUserAgent = runCatching {
                    headers["User-Agent"]
                }.getOrNull()
            )) {
                runCatching { add(key, valueText) }
            }
        }.build()
        val subOrDub = ref.s("subOrDub")
        val sources = obj.getAsJsonArray("videoSources")
            ?: JsonArray()
        val videos = sources.mapNotNull { el ->
            val src = el.takeIf { it.isJsonObject }
                ?.asJsonObject ?: return@mapNotNull null
            val url = src.s("url").trim()
            if (!url.startsWith("https://", true) &&
                !url.startsWith("http://", true)
            ) {
                return@mapNotNull null
            }
            val quality = src.s("quality")
            val label = src.s("label")
            // Subtitles live on the video source in
            // the contract; some providers state them
            // once on the server object instead. Both
            // roads read, per-source first.
            val subArray = src.getAsJsonArray("subtitles")
                ?: obj.getAsJsonArray("subtitles")
            val subs = mutableListOf<Track>()
            if (subArray != null) {
                val parsed = subArray.mapNotNull { subEl ->
                    val sub = subEl.takeIf { it.isJsonObject }
                        ?.asJsonObject
                        ?: return@mapNotNull null
                    // Contract shape url/language; the
                    // file/label shape some providers
                    // leak from their track API reads
                    // the same, so a stated subtitle
                    // is never dropped on a field name.
                    val subUrl = sub.s("url").trim()
                        .ifBlank { sub.s("file").trim() }
                    if (!subUrl.startsWith("https://", true) &&
                        !subUrl.startsWith("http://", true)
                    ) {
                        return@mapNotNull null
                    }
                    val language = sub.s("language")
                        .trim()
                        .ifBlank { sub.s("label").trim() }
                        .ifBlank { sub.s("lang").trim() }
                        .ifBlank { "Subtitles" }
                    val isDefault = runCatching {
                        sub.get("isDefault")?.asBoolean
                    }.getOrNull() ?: runCatching {
                        sub.get("default")?.asBoolean
                    }.getOrNull() ?: false
                    Track(subUrl, language) to isDefault
                }
                subs += parsed
                    .distinctBy { it.first.url + "|" + it.first.lang }
                    .sortedByDescending { it.second }
                    .map { it.first }
            }
            Video(
                videoUrl = url,
                // Subtitle truth in the title words:
                // Sub with tracks is Soft sub, Sub
                // with none is Hard sub (built into
                // the picture), never "none".
                videoTitle = seanimeVideoTitle(
                    subOrDub, quality, label,
                    hasSubtitleTracks = subs.isNotEmpty()
                ),
                resolution = seanimeResolutionOf(
                    quality + " " + label
                ),
                headers = videoHeaders,
                subtitleTracks = subs,
                // The provider already finished this
                // video: its link, headers and tracks
                // are final. Uninitialized, the bridge
                // sent it through resolveVideo — an
                // AnimeHttpSource road this source
                // never implemented for provider links
                // — burning a resolve share and risking
                // a working link on every server.
                initialized = true
            )
        }
        if (videos.isEmpty()) {
            throw SeanimeProviderException(
                "Server $server returned no playable video"
            )
        }
        return videos
    }

    // ---- userConfig -> Source settings ----

    override fun setupPreferenceScreen(
        screen: PreferenceScreen
    ) {
        val ctx = screen.context
        for (field in manifest.userConfig) {
            val pref = when (field.type) {
                "switch" -> SwitchPreferenceCompat(ctx)
                    .apply {
                        setDefaultValue(
                            field.defaultValue.equals(
                                "true", true
                            )
                        )
                    }
                "select" -> ListPreference(ctx).apply {
                    entries = field.options
                        .map { it.second }.toTypedArray()
                    entryValues = field.options
                        .map { it.first }.toTypedArray()
                    setDefaultValue(field.defaultValue)
                    summary = "%s"
                }
                else -> EditTextPreference(ctx).apply {
                    setDefaultValue(field.defaultValue)
                    summary = "%s"
                }
            }
            pref.key = field.name
            pref.title = field.label
            screen.addPreference(pref)
        }
    }

    // ---- AnimeHttpSource abstract stubs ----
    // Every road above is overridden; these exist
    // only because the base class declares them.

    private fun unsupported(): Nothing =
        throw UnsupportedOperationException(
            "$name is a Seanime provider (search only)"
        )

    override fun popularAnimeRequest(page: Int): Request =
        unsupported()
    override fun popularAnimeParse(
        response: Response
    ): AnimesPage = unsupported()
    override fun searchAnimeRequest(
        page: Int,
        query: String,
        filters: AnimeFilterList
    ): Request = unsupported()
    override fun searchAnimeParse(
        response: Response
    ): AnimesPage = unsupported()
    override fun latestUpdatesRequest(page: Int): Request =
        unsupported()
    override fun latestUpdatesParse(
        response: Response
    ): AnimesPage = unsupported()
    override fun animeDetailsParse(
        response: Response
    ): SAnime = unsupported()
    override fun episodeListParse(
        response: Response
    ): List<SEpisode> = unsupported()
    override fun seasonListParse(
        response: Response
    ): List<SAnime> = unsupported()
    override fun hosterListParse(
        response: Response
    ): List<Hoster> = unsupported()
}

/** Install / load / update / uninstall store. */
object SeanimeStore {

    data class Installed(
        val source: SeanimeSource,
        val manifest: SeanimeManifest,
        val hashChanged: Boolean
    )

    private fun root(context: Context): File =
        File(context.filesDir, "seanime")

    private fun dirFor(
        context: Context,
        providerId: String
    ): File = File(
        root(context),
        seanimeProviderIdOfPkg(seanimePkg(providerId))
    )

    fun isInstalled(
        context: Context,
        providerId: String
    ): Boolean =
        File(dirFor(context, providerId), "payload.txt")
            .exists()

    /** Fetch a URL as text with caps. HTTPS only. */
    private fun fetchText(
        url: String,
        maxBytes: Int,
        what: String
    ): String {
        require(url.startsWith("https://", true)) {
            "$what address is not https"
        }
        val client = NetworkHelper.get().sourceClient
            .newBuilder()
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw SeanimeProviderException(
                    "$what could not be downloaded " +
                        "(HTTP ${response.code})"
                )
            }
            // Streamed with the cap enforced WHILE
            // reading: reading the whole body first and
            // checking after let a hostile/huge answer
            // exhaust a 2 GB box before the cap spoke.
            val body = response.body
                ?: throw SeanimeProviderException(
                    "$what came back empty"
                )
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > maxBytes) {
                        throw SeanimeProviderException(
                            "$what is too large to be a " +
                                "Seanime provider"
                        )
                    }
                    out.write(buffer, 0, read)
                }
            }
            return String(out.toByteArray(), Charsets.UTF_8)
        }
    }

    /** Live marketplace catalogue rows. Fetched from
     *  Bas1874's raw URL every time; never bundled,
     *  never written to disk as a copy. Null when
     *  the marketplace did not answer. */
    fun fetchCatalogue(): List<SourceInfo>? {
        val body = runCatching {
            fetchText(
                REPO_SEANIME,
                4 * 1024 * 1024,
                "Seanime marketplace"
            )
        }.getOrNull() ?: return null
        return parseSeanimeMarketplace(body)
            ?.map { it.toSourceInfo() }
    }

    /**
     * Install (or update) one provider from its
     * manifest URL: manifest + payload into private
     * storage, hash-pinned, compile-checked before
     * anything is written. ChromeDP and un-strippable
     * TypeScript are refused in plain words.
     */
    fun install(
        context: Context,
        manifestUri: String,
        expectedPkg: String? = null
    ): Installed {
        val manifestBody = fetchText(
            manifestUri, 256 * 1024, "Provider manifest"
        )
        val manifest = parseSeanimeManifest(
            manifestBody, manifestUri
        ) ?: throw SeanimeProviderException(
            "That manifest is not a Seanime streaming " +
                "provider the app can install"
        )
        // Identity: the row the viewer tapped is keyed
        // by the catalogue package; the files land
        // under the manifest's own id. When they
        // disagree the source plays once, then vanishes
        // on restart (load looks under the row's
        // package). Refuse plainly instead.
        if (!expectedPkg.isNullOrBlank() &&
            seanimePkg(manifest.id) != expectedPkg
        ) {
            throw SeanimeProviderException(
                "That manifest belongs to a different " +
                    "provider than the one listed — " +
                    "not installed"
            )
        }
        if (seanimeIsNsfw(
                manifest.id, manifest.name, ""
            )
        ) {
            throw SeanimeProviderException(
                "That provider is not listed in Xanyme"
            )
        }
        val payload = if (manifest.payload.isNotBlank()) {
            manifest.payload
        } else {
            fetchText(
                manifest.payloadUri,
                SEANIME_MAX_PAYLOAD_BYTES,
                manifest.name
            )
        }
        if (payload.toByteArray(Charsets.UTF_8).size >
            SEANIME_MAX_PAYLOAD_BYTES
        ) {
            throw SeanimeProviderException(
                manifest.name + " is too large to be a " +
                    "Seanime provider"
            )
        }
        if (seanimeUsesChromeDp(payload)) {
            // Deterministic refusal, worded with the
            // cannot-run-yet marker: retrying the
            // same payload can only repeat it, so
            // the row offers no Retry for this.
            throw SeanimeProviderException(
                manifest.name + " needs ChromeDP (a " +
                    "desktop browser) — the app " +
                    SEANIME_CANNOT_RUN_YET +
                    " it on Android"
            )
        }
        val stripped = SeanimeTsStrip.strip(payload)
        val compileError = SeanimeSession.compileCheck(
            stripped, manifest.name
        )
        if (compileError != null) {
            throw SeanimeProviderException(
                if (manifest.isTypeScript) {
                    manifest.name + " is a TypeScript " +
                        "provider the app " +
                        SEANIME_CANNOT_RUN_YET +
                        ": " + compileError
                } else {
                    manifest.name + " is a provider " +
                        "the app " +
                        SEANIME_CANNOT_RUN_YET +
                        ": " + compileError
                }
            )
        }
        val dir = dirFor(context, manifest.id)
        val previousHash = readMeta(context, manifest.id)
            ?.s("sha256").orEmpty()
        val hash = seanimeSha256(payload)
        dir.mkdirs()
        writeAtomic(File(dir, "manifest.json"), manifestBody)
        writeAtomic(File(dir, "payload.txt"), payload)
        val meta = JsonObject()
        meta.addProperty("sha256", hash)
        meta.addProperty("version", manifest.version)
        meta.addProperty(
            "manifestUri", manifest.manifestUri
        )
        meta.addProperty(
            "installedAt", System.currentTimeMillis()
        )
        writeAtomic(
            File(dir, "meta.json"), Gson().toJson(meta)
        )
        val installedSource = SeanimeSource(
            context.applicationContext,
            manifest, payload
        )
        installedSource.warmSettings()
        return Installed(
            source = installedSource,
            manifest = manifest,
            hashChanged = previousHash.isNotBlank() &&
                previousHash != hash
        )
    }

    /** Update check against the author's manifest:
     *  the newer version string, or null when the
     *  installed copy is current / cannot be checked. */
    fun checkUpdate(
        context: Context,
        providerId: String
    ): String? {
        val meta = readMeta(context, providerId)
            ?: return null
        val manifestUri = meta.s("manifestUri")
        if (!manifestUri.startsWith("https://", true)) {
            return null
        }
        val body = runCatching {
            fetchText(
                manifestUri, 256 * 1024, "Provider manifest"
            )
        }.getOrNull() ?: return null
        val fresh = parseSeanimeManifest(body, manifestUri)
            ?: return null
        val installedVersion = meta.s("version")
        return fresh.version.takeIf {
            SourceUpdates.compareVersionNames(
                it, installedVersion
            ) > 0
        }
    }

    private fun readMeta(
        context: Context,
        providerId: String
    ): JsonObject? {
        val file = File(
            dirFor(context, providerId), "meta.json"
        )
        if (!file.exists()) return null
        return runCatching {
            JsonParser.parseString(file.readText())
                .asJsonObject
        }.getOrNull()
    }

    private fun writeAtomic(file: File, text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(text, Charsets.UTF_8)
            tmp.delete()
        }
    }

    /** Load one installed provider from private
     *  storage, verifying its hash pin. */
    fun load(
        context: Context,
        providerId: String
    ): SeanimeSource {
        val dir = dirFor(context, providerId)
        val manifestFile = File(dir, "manifest.json")
        val payloadFile = File(dir, "payload.txt")
        if (!manifestFile.exists() || !payloadFile.exists()) {
            throw SeanimeProviderException(
                "This Seanime source's files are missing " +
                    "— install it again from Manage sources"
            )
        }
        val manifest = parseSeanimeManifest(
            manifestFile.readText(Charsets.UTF_8), ""
        ) ?: throw SeanimeProviderException(
            "This Seanime source's manifest cannot be read"
        )
        val payload = payloadFile.readText(Charsets.UTF_8)
        val pinned = readMeta(context, providerId)
            ?.s("sha256").orEmpty()
        if (pinned.isNotBlank() &&
            pinned != seanimeSha256(payload)
        ) {
            throw SeanimeProviderException(
                manifest.name + " changed on disk since " +
                    "install — install it again so the " +
                    "app runs the copy you chose"
            )
        }
        return SeanimeSource(
            context.applicationContext, manifest, payload
        )
    }

    /** Load every installed Seanime row at startup.
     *  Failures land in the registry's load errors
     *  with plain reasons, like extension failures. */
    fun loadAllInstalled(
        context: Context,
        rows: List<InstalledSource>
    ): List<SeanimeSource> {
        val out = mutableListOf<SeanimeSource>()
        for (row in rows) {
            if (!isSeanimePkg(row.pkg)) continue
            val providerId = seanimeProviderIdOfPkg(row.pkg)
            try {
                out += load(context, providerId)
            } catch (t: Throwable) {
                LoadedExtensions.recordLoadError(
                    row.pkg,
                    t.message ?: "Could not load",
                    t.stackTraceToString()
                )
            }
        }
        return out
    }

    fun uninstall(context: Context, pkg: String) {
        if (!isSeanimePkg(pkg)) return
        val providerId = seanimeProviderIdOfPkg(pkg)
        LoadedExtensions.sourcesOfPkg(pkg)
            .filterIsInstance<SeanimeSource>()
            .forEach { it.closeSession() }
        dirFor(context, providerId).deleteRecursively()
        context.getSharedPreferences(
            "seanime_store_$providerId", Context.MODE_PRIVATE
        ).edit().clear().apply()
        LoadedExtensions.clearLoadError(pkg)
    }
}
