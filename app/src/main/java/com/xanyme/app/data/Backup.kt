package com.xanyme.app.data

import android.content.Context
import androidx.preference.PreferenceManager
import java.io.File
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/**
 * Backup & restore (1.3.0, owner addition): the viewer's own
 * data — library, watched progress, per-anime source picks,
 * manual pairings, per-show track memory and every setting —
 * in ONE versioned JSON file.
 *
 * Route: a FIXED file in the app's external files folder, its
 * path stated on screen in plain words. The platform document
 * picker was the alternative; on the TV box (no file manager,
 * installs arriving by his own route) the picker is unreliable,
 * while a fixed path works the same on phone and TV and he can
 * reach the folder directly. Extensions are NOT in the file —
 * only the record of which were installed (package + name), so
 * a restore can say which ones to reinstall.
 *
 * Restore MERGES by key: a backup entry overwrites the same-key
 * entry here, and nothing is ever deleted. The file is parsed
 * COMPLETELY before anything is applied — a corrupt or foreign
 * file changes nothing.
 */
object BackupStore {

    const val SCHEMA_VERSION = 1
    const val FILE_NAME = "xanyme-backup.json"

    /**
     * The only default-preference keys a backup may carry or
     * restore (2026-12-11 review): the viewer's own settings.
     * Internal state (update-notice bookkeeping) and unknown
     * keys — including anything a hostile backup file invents —
     * never cross. Extension settings live outside this list and
     * are not restored.
     */
    val RESTORABLE_PREF_KEYS = setOf(
        "accent_color",
        // Round 1 viewer settings (default prefs): the two
        // opt-in toggles and the primary-tracker choice. MAL
        // tokens are NOT here and never can be — they live
        // encrypted in MalAuth's dedicated store, exactly like
        // AniList's token store, outside the default prefs this
        // allowlist draws from.
        "auto_skip_enabled",
        "auto_skip_op_enabled",
        "auto_skip_ed_enabled",
        "buffer_preset",
        "delete_watched_downloads",
        "dns_mode",
        "dns_custom_url",
        "player_audio_lang",
        "player_autoplay_next",
        "player_resize",
        "player_skip_amount_sec",
        "player_speed",
        "player_sub_lang",
        "player_sub_position",
        "player_sub_pref",
        "player_sub_size",
        "player_volume",
        "poster_size",
        "primary_tracker",
        "sources_last_repo"
    )

    data class ParsedBackup(
        val library: List<LibraryEntry>,
        val progress: List<WatchProgress>,
        val picks: List<AnimeSourcePick>,
        val refs: List<SourceShowRef>,
        val prefs: Map<String, Any?>,
        /** (package, display name) of the sources that were
         *  installed when the backup was made. */
        val installedSources: List<Pair<String, String>>
    )

    fun backupFile(context: Context): File {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(dir, FILE_NAME)
    }

    /** The path as the UI states it, in plain words. */
    fun displayPath(context: Context): String =
        "Android/data/${context.packageName}/files/$FILE_NAME"

    // ---- Pure JSON layer (JVM-testable) ----

    fun buildJson(
        library: List<LibraryEntry>,
        progress: List<WatchProgress>,
        picks: List<AnimeSourcePick>,
        refs: List<SourceShowRef>,
        prefs: Map<String, Any?>,
        installedSources: List<Pair<String, String>>,
        appVersion: String,
        now: Long
    ): String {
        val root = JSONObject()
        root.put("schemaVersion", SCHEMA_VERSION)
        root.put("appVersion", appVersion)
        root.put("createdAt", now)
        root.put("library", JSONArray().apply {
            for (e in library) {
                put(JSONObject().apply {
                    put("mediaId", e.mediaId)
                    put("title", e.title)
                    if (e.coverUrl != null) put("coverUrl", e.coverUrl)
                    put("status", e.status)
                    put("watchedEpisode", e.watchedEpisode)
                    if (e.totalEpisodes != null) put("totalEpisodes", e.totalEpisodes)
                    if (e.score != null) put("score", e.score)
                    put("lastWatched", e.lastWatched)
                })
            }
        })
        root.put("progress", JSONArray().apply {
            for (p in progress) {
                put(JSONObject().apply {
                    put("key", p.key)
                    put("mediaId", p.mediaId)
                    put("episode", p.episode)
                    put("positionMs", p.positionMs)
                    put("durationMs", p.durationMs)
                    put("updatedAt", p.updatedAt)
                })
            }
        })
        root.put("picks", JSONArray().apply {
            for (p in picks) {
                put(JSONObject().apply {
                    put("mediaId", p.mediaId)
                    put("sourceId", p.sourceId)
                })
            }
        })
        root.put("refs", JSONArray().apply {
            for (r in refs) {
                put(JSONObject().apply {
                    put("mediaId", r.mediaId)
                    put("sourceId", r.sourceId)
                    put("animeUrl", r.animeUrl)
                    put("animeTitle", r.animeTitle)
                })
            }
        })
        root.put("prefs", JSONObject().apply {
            for ((k, v) in prefs) {
                val enc = encodePref(v) ?: continue
                put(k, enc)
            }
        })
        root.put("installedSources", JSONArray().apply {
            for ((pkg, name) in installedSources) {
                put(JSONObject().apply {
                    put("pkg", pkg)
                    put("name", name)
                })
            }
        })
        return root.toString()
    }

    private fun encodePref(v: Any?): JSONObject? {
        val o = JSONObject()
        return when (v) {
            is String -> o.put("t", "s").put("v", v)
            is Boolean -> o.put("t", "b").put("v", v)
            is Int -> o.put("t", "i").put("v", v)
            is Long -> o.put("t", "l").put("v", v)
            is Float -> o.put("t", "f").put("v", v.toDouble())
            is Set<*> -> o.put("t", "ss").put(
                "v",
                JSONArray().apply { for (s in v) if (s is String) put(s) }
            )
            else -> null
        }
    }

    private fun decodePref(o: JSONObject): Any? = when (o.getString("t")) {
        "s" -> o.getString("v")
        "b" -> o.getBoolean("v")
        "i" -> o.getInt("v")
        "l" -> o.getLong("v")
        "f" -> o.getDouble("v").toFloat()
        "ss" -> {
            val arr = o.getJSONArray("v")
            val set = mutableSetOf<String>()
            for (i in 0 until arr.length()) set += arr.getString(i)
            set
        }
        else -> null
    }

    /**
     * Parse a backup file's text. Returns null for ANYTHING that
     * is not a complete, well-formed backup of a schema this
     * build understands — the caller then changes nothing.
     */
    fun parse(text: String): ParsedBackup? {
        return try {
            val root = JSONObject(text)
            if (root.getInt("schemaVersion") != SCHEMA_VERSION) return null
            val library = mutableListOf<LibraryEntry>()
            val libArr = root.getJSONArray("library")
            for (i in 0 until libArr.length()) {
                val o = libArr.getJSONObject(i)
                library += LibraryEntry(
                    mediaId = o.getInt("mediaId"),
                    title = o.getString("title"),
                    coverUrl = if (o.has("coverUrl")) o.getString("coverUrl") else null,
                    status = o.getString("status"),
                    watchedEpisode = o.optInt("watchedEpisode", 0),
                    totalEpisodes = if (o.has("totalEpisodes")) o.getInt("totalEpisodes") else null,
                    score = if (o.has("score")) o.getInt("score") else null,
                    lastWatched = o.optLong("lastWatched", 0L)
                )
            }
            val progress = mutableListOf<WatchProgress>()
            val progArr = root.getJSONArray("progress")
            for (i in 0 until progArr.length()) {
                val o = progArr.getJSONObject(i)
                progress += WatchProgress(
                    key = o.getString("key"),
                    mediaId = o.getInt("mediaId"),
                    episode = o.getInt("episode"),
                    positionMs = o.getLong("positionMs"),
                    durationMs = o.getLong("durationMs"),
                    updatedAt = o.optLong("updatedAt", 0L)
                )
            }
            val picks = mutableListOf<AnimeSourcePick>()
            val pickArr = root.getJSONArray("picks")
            for (i in 0 until pickArr.length()) {
                val o = pickArr.getJSONObject(i)
                picks += AnimeSourcePick(o.getInt("mediaId"), o.getString("sourceId"))
            }
            val refs = mutableListOf<SourceShowRef>()
            val refArr = root.getJSONArray("refs")
            for (i in 0 until refArr.length()) {
                val o = refArr.getJSONObject(i)
                refs += SourceShowRef(
                    mediaId = o.getInt("mediaId"),
                    sourceId = o.getLong("sourceId"),
                    animeUrl = o.getString("animeUrl"),
                    animeTitle = o.optString("animeTitle", "")
                )
            }
            val prefs = mutableMapOf<String, Any?>()
            val prefObj = root.getJSONObject("prefs")
            val keys = prefObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                prefs[k] = decodePref(prefObj.getJSONObject(k))
            }
            val installed = mutableListOf<Pair<String, String>>()
            val instArr = root.getJSONArray("installedSources")
            for (i in 0 until instArr.length()) {
                val o = instArr.getJSONObject(i)
                installed += o.getString("pkg") to o.getString("name")
            }
            ParsedBackup(library, progress, picks, refs, prefs, installed)
        } catch (e: Exception) {
            null
        }
    }

    // ---- IO ----

    /** Write the backup; returns the file for the UI's words. */
    suspend fun export(context: Context, db: AppDatabase): File {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val installedRows = db.source().all().first()
        val installed = installedRows
            .filter { it.pkg.isNotBlank() }
            .distinctBy { it.pkg }
            .map { it.pkg to it.name }
        val json = buildJson(
            library = db.library().all().first(),
            progress = db.progress().allRows(),
            picks = db.source().allPicks(),
            refs = db.sourceShow().allRefs(),
            prefs = prefs.all.filterKeys { it in RESTORABLE_PREF_KEYS },
            installedSources = installed,
            appVersion = UpdateNotice.currentVersion(context),
            now = System.currentTimeMillis()
        )
        val file = backupFile(context)
        // Atomic export (2026-12-11 review): write a temp file,
        // flush it to disk, then rename over the destination —
        // process death mid-write leaves the old backup whole,
        // never a torn file the importer rejects as corrupt.
        val tmp = File(file.parentFile, "$FILE_NAME.tmp")
        tmp.outputStream().use { out ->
            out.write(json.toByteArray(Charsets.UTF_8))
            out.flush()
            runCatching { out.fd.sync() }
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
        return file
    }

    sealed interface ImportResult {
        data class Done(
            val libraryCount: Int,
            val progressCount: Int,
            /** Names of sources the backup had that are not
             *  installed here — reinstall these. */
            val reinstallNames: List<String>
        ) : ImportResult

        object NoFile : ImportResult
        object Corrupt : ImportResult
    }

    /**
     * Restore with merge-by-key semantics: every backup entry is
     * upserted over the same key here; nothing is deleted. The
     * file is fully parsed before the first write.
     */
    /** 1.22.10 QR pairing: the same bundle as a string, for
     *  the optional one-time phone→TV copy. Tokens are not
     *  in it (allowlisted prefs only, as always). */
    suspend fun buildJsonForTransfer(
        context: Context,
        db: AppDatabase
    ): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val installed = db.source().all().first()
            .filter { it.pkg.isNotBlank() }
            .distinctBy { it.pkg }
            .map { it.pkg to it.name }
        return buildJson(
            library = db.library().all().first(),
            progress = db.progress().allRows(),
            picks = db.source().allPicks(),
            refs = db.sourceShow().allRefs(),
            prefs = prefs.all.filterKeys { it in RESTORABLE_PREF_KEYS },
            installedSources = installed,
            appVersion = UpdateNotice.currentVersion(context),
            now = System.currentTimeMillis()
        )
    }

    /** Backup preview (Aperture small borrowing): counts and
     *  names BEFORE anything is restored, so the viewer
     *  confirms with eyes open. Extensions are named for
     *  reinstall only — never auto-installed. */
    data class Preview(
        val libraryCount: Int,
        val progressCount: Int,
        val sampleTitles: List<String>,
        val reinstallNames: List<String>
    )

    suspend fun preview(context: Context, db: AppDatabase): Preview? {
        val file = backupFile(context)
        if (!file.exists()) return null
        val parsed = try {
            parse(file.readText())
        } catch (e: Exception) {
            null
        } ?: return null
        val currentPkgs = db.source().all().first()
            .map { it.pkg }
            .filter { it.isNotBlank() }
            .toSet()
        return Preview(
            libraryCount = parsed.library.size,
            progressCount = parsed.progress.size,
            sampleTitles = parsed.library.take(5).map { it.title },
            reinstallNames = parsed.installedSources
                .filter { it.first !in currentPkgs }
                .map { it.second }
        )
    }

    suspend fun import(context: Context, db: AppDatabase): ImportResult {
        val file = backupFile(context)
        if (!file.exists()) return ImportResult.NoFile
        val text = try {
            file.readText()
        } catch (e: Exception) {
            return ImportResult.Corrupt
        }
        return importJson(context, db, text)
    }

    /** Merge a bundle received over QR pairing (same merge
     *  rules as file restore: by key, nothing deleted). */
    suspend fun importJson(
        context: Context,
        db: AppDatabase,
        text: String
    ): ImportResult {
        val parsed = parse(text) ?: return ImportResult.Corrupt
        // Library writes route through LibraryStore like every
        // other write (1.10.0, sync spec §5.3 gap 3): restored
        // entries are stamped updatedAt = import time and marked
        // dirty — a restore is a local change AniList has not
        // seen. Sync-state itself is NOT in the backup file
        // (schema stays version 1, gap 5).
        for (e in parsed.library) LibraryStore(db).upsert(e)
        // Newer progress wins per entry (Aperture small
        // borrowing): an old backup never rewinds a
        // position this device advanced past it.
        for (p in parsed.progress) {
            val existing = db.progress().get(p.key)
            if (existing == null || p.updatedAt >= existing.updatedAt) {
                db.progress().upsert(p)
            }
        }
        for (p in parsed.picks) db.source().setPick(p)
        for (r in parsed.refs) db.sourceShow().upsert(r)
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val edit = prefs.edit()
        for ((k, v) in parsed.prefs) {
            // Allowlist (2026-12-11 review): unknown or internal
            // keys in the file are rejected, never restored.
            if (k !in RESTORABLE_PREF_KEYS) continue
            when (v) {
                is String -> edit.putString(k, v)
                is Boolean -> edit.putBoolean(k, v)
                is Int -> edit.putInt(k, v)
                is Long -> edit.putLong(k, v)
                is Float -> edit.putFloat(k, v)
                is Set<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    edit.putStringSet(k, v as Set<String>)
                }
                else -> Unit
            }
        }
        edit.apply()
        val currentPkgs = db.source().all().first()
            .map { it.pkg }
            .filter { it.isNotBlank() }
            .toSet()
        val reinstall = parsed.installedSources
            .filter { it.first !in currentPkgs }
            .map { it.second }
        return ImportResult.Done(parsed.library.size, parsed.progress.size, reinstall)
    }
}
