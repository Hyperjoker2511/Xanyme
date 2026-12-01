package com.xanyme.app.data

import com.google.gson.Gson
import com.google.gson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

// ---- Repo index (Yuzono / salmanbappi) ----
const val REPO_YUZONO = "https://raw.githubusercontent.com/yuzono/anime-repo/repo/index.min.json"
const val REPO_SALMAN = "https://raw.githubusercontent.com/salmanbappi/extensions-repo/main/index.min.json"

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

// Highlight list for the Sources screen. Every entry here is an
// EXTENSION from one of the repos below — nothing is built into the
// app. The app ships with zero sources inside; sources only ever
// arrive by installing an extension through the in-app installer.
// The Sources screen marks each row's state honestly.
val V1_SHORTLIST = listOf(
    SourceInfo("animesuge", "AnimeSuge", "en", "16.12", REPO_YUZONO, implemented = false),
    SourceInfo("animeheaven", "AnimeHeaven", "en", "16.12", REPO_YUZONO, implemented = false),
    SourceInfo("desidubanime", "DesiDubAnime", "hi", "14.25", REPO_SALMAN, implemented = false),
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
            .readTimeout(20, TimeUnit.SECONDS)
            .apply {
                runCatching { eu.kanade.tachiyomi.network.NetworkHelper.get().dns }
                    .getOrNull()?.let { dns(it) }
            }
            .build()
    }

    /** Fetch one repo index. Returns the raw extension list (empty on failure). */
    fun fetch(url: String): List<RepoExtension> = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0").build()
        client.newCall(req).execute().use { res ->
            // A non-2xx response is deliberately an empty index, not a
            // body we try (and fail) to parse as JSON.
            if (!res.isSuccessful) return emptyList()
            val body = res.body?.string() ?: return emptyList()
            val arr = JsonParser.parseString(body).asJsonArray
            arr.mapNotNull { el ->
                runCatching { gson.fromJson(el, RepoExtension::class.java) }.getOrNull()
            }
        }
    }.getOrDefault(emptyList())

    /** All sources from both repos, as SourceInfo rows for the Sources screen. */
    fun fetchAll(): List<SourceInfo> {
        val out = mutableListOf<SourceInfo>()
        for (repo in listOf(REPO_YUZONO, REPO_SALMAN)) {
            // The index's `apk` field is just a filename; the real file
            // lives under <repo-base>/apk/<filename> on both repos.
            val apkBase = repo.substringBefore("index.min.json") + "apk/"
            for (ext in fetch(repo)) {
                // No APK filename means this extension can never be
                // installed — don't emit dead rows for it.
                if (ext.apk.isBlank()) continue
                // Usually `apk` is just a filename under <repo-base>/apk/;
                // if a repo ever ships a full URL, honour it as-is.
                val apkUrl = if (ext.apk.startsWith("http")) ext.apk else apkBase + ext.apk
                for (src in ext.sources) {
                    if (src.name.isBlank()) continue
                    out += SourceInfo(
                        id = src.id.ifBlank { ext.pkg },
                        name = src.name,
                        language = src.lang,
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
        return out.distinctBy { it.id }.sortedBy { it.name }
    }
}

