package com.xanyme.app.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.google.gson.JsonParser
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Add source from files (1.22.43): our private sources pack
 * (one container APK carrying the private extension APKs) and
 * a single source plugin APK both install from a file the
 * viewer picks inside Xanyme — phone system picker, TV
 * in-app Downloads/USB browser — through the SAME install
 * choke point as repo and built-in sources
 * ([ExtensionLoader.installFromFile] →
 * verifyAndReplace: manifest package match, signer
 * continuity, stage-load rollback). No second installer,
 * no Android package install, works on a box with no
 * sideloading.
 *
 * Trust rules, plainly:
 * - The pack is ours only when its signing certificate
 *   matches the pinned regional signer below; a pack-shaped
 *   file signed by any other key is refused, never treated
 *   as a single plugin.
 * - Every inner APK must match pack.json (SHA-256, size,
 *   manifest package/version) and carry the same pinned
 *   signer, before anything installs.
 * - A single plugin APK is untrusted code: the preview
 *   carries a plain warning and its signer, and installs
 *   only on the viewer's explicit "Install anyway".
 * - Preview never loads extension code; loading happens
 *   only inside the install the viewer confirmed.
 * - Removed sources can never come back through a file:
 *   the removed-package guards apply at preview and again
 *   at the install choke point.
 */

/** Where an installed source came from. Stored on every
 *  installed_sources row (migration 6 → 7 backfills the
 *  pre-existing rows); it decides the Ours mark, the Our
 *  filter, twin suppression and the public-build
 *  quarantine (only [BUILTIN] leftovers quarantine — a
 *  pack or file source the viewer installed themselves
 *  loads in any build). */
object SourceOrigin {
    const val BUILTIN = "builtin"
    /** 1.22.45: a formerly built-in source whose APK was
     *  already extracted in private storage when the
     *  bundle left the app. It keeps loading, keeps its
     *  Ours mark, and a pack/single-source install
     *  updates it by signer/version like any installed
     *  copy. It is NOT pack-owned: Remove pack never
     *  deletes it. */
    const val PRESERVED = "preserved"
    const val PACK = "pack"
    const val REPO = "repo"
    const val FILE = "file"

    /** Origin for a row written before the column existed,
     *  derived from what the row already says. A healed
     *  built-in row can carry repoUrl = "" — its package is
     *  the other half of the test, exactly as the Ours
     *  mark already treated it. */
    fun derive(repoUrl: String?, pkg: String?): String = when {
        repoUrl == REPO_BUILTIN -> PRESERVED
        repoUrl == SourcePackImport.REPO_PACK -> PACK
        repoUrl == SourcePackImport.REPO_FILE -> FILE
        repoUrl.isNullOrBlank() &&
            pkg != null &&
            pkg in ExtensionLoader.BUILTIN_EXTENSION_PACKAGES -> PRESERVED
        else -> REPO
    }

    /** Our own sources for marks/filters/twins: the bundled
     *  built-ins and the same sources installed from our
     *  pack. A file plugin that merely reuses one of our
     *  package names is NOT ours. */
    fun isOurs(origin: String?): Boolean =
        origin == BUILTIN || origin == PRESERVED ||
            origin == PACK

    /** 1.22.45 built-in removal migration (pure):
     *  the origin a row must gain, or null to leave it.
     *  Only our formerly-bundled packages whose row
     *  still says builtin (or says nothing / the old
     *  builtin repo) convert to PRESERVED — the APK
     *  already extracted in private storage keeps
     *  loading, id-keyed picks/pairings/health survive
     *  untouched. Pack/file/repo rows never convert. */
    fun migratedOrigin(
        pkg: String?, origin: String?, repoUrl: String?
    ): String? = when {
        pkg == null ||
            pkg !in ExtensionLoader.BUILTIN_EXTENSION_PACKAGES ->
            null
        origin == BUILTIN || origin.isNullOrBlank() ||
            repoUrl == REPO_BUILTIN -> PRESERVED
        else -> null
    }
}

/** One source inside the pack index (assets/pack.json). */
data class PackSourceEntry(
    val name: String,
    val pkg: String,
    val version: String,
    val versionCode: Int,
    val file: String,
    val sha256: String,
    val size: Long,
    val languages: List<String>
)

/** The parsed pack index. */
data class PackIndex(
    val version: String,
    val versionCode: Long,
    val builtDate: String,
    val sources: List<PackSourceEntry>
)

/** Preview state of one source against what is installed. */
enum class ImportState { New, Update, Same, Older }

fun classifyImport(
    installedExists: Boolean,
    installedCode: Int,
    newCode: Int
): ImportState = when {
    !installedExists -> ImportState.New
    installedCode <= 0 -> ImportState.Update
    newCode > installedCode -> ImportState.Update
    newCode == installedCode -> ImportState.Same
    else -> ImportState.Older
}

/** Preview checkboxes (reviewer P2): New/Update start
 *  ticked; Same starts unticked (reinstalling the same
 *  version is a deliberate repair, not a default) and a
 *  downgrade starts unticked — sometimes the fix, but
 *  never silent. A damaged pack entry never ticks. */
fun importDefaultChecked(
    state: ImportState,
    damaged: Boolean = false
): Boolean =
    !damaged &&
        (state == ImportState.New || state == ImportState.Update)

/** Zip entry safety: no absolute paths, no parent hops,
 *  no backslash tricks, no empty segments. */
fun isSafeZipEntryName(name: String): Boolean =
    name.isNotBlank() &&
        !name.startsWith("/") &&
        !name.startsWith("\\") &&
        !name.contains('\\') &&
        name.split('/').none { it == ".." || it.isEmpty() }

/** Language segment of an extension package
 *  (eu.kanade.tachiyomi.animeextension.<lang>.<name>),
 *  "" when the shape carries none. */
fun languageFromPackage(pkg: String): String {
    val parts = pkg.split('.')
    val at = parts.indexOf("animeextension")
    return if (at >= 0 && at + 1 < parts.size - 1) {
        parts[at + 1].lowercase()
    } else {
        ""
    }
}

/** Short signer fingerprint for the single-plugin warning
 *  (first/last groups — enough to compare by eye). */
fun signerShort(digest: String): String =
    if (digest.length > 16) {
        digest.take(8) + "…" + digest.takeLast(8)
    } else {
        digest
    }

/** Pack-record package list after an install: packages
 *  still installed from the pack, plus the ones this
 *  install just landed, order-stable, no duplicates. */
fun mergePackPkgs(
    stillInstalledPackPkgs: List<String>,
    newlyInstalledPkgs: List<String>
): List<String> =
    (stillInstalledPackPkgs + newlyInstalledPkgs).distinct()

/** Pack-record packages that are still true: only
 *  packages whose installed row still says origin=pack.
 *  A stale record (source removed, or updated from a
 *  repo/built-in since) must never claim — or delete —
 *  a source the pack no longer owns. */
fun reconcilePackPkgs(
    recordPkgs: List<String>,
    packOriginPkgs: List<String>
): List<String> =
    recordPkgs.filter { it in packOriginPkgs }.distinct()

/** Pack version stamped on the record (reviewer P2):
 *  only a FULL pack install (every entry ticked, every
 *  one landed) earns the new version. A partial or
 *  subset install keeps the previous version — or no
 *  version yet — while its landed sources still record. */
fun packRecordVersion(
    fullSuccess: Boolean,
    priorVersion: String?,
    previewVersion: String
): String =
    if (fullSuccess) previewVersion else priorVersion.orEmpty()

private val SHA256_HEX = Regex("^[0-9a-f]{64}$")

/** Packages a pack may never carry (the builder refuses
 *  them too): removed sources stay removed. AniZone and
 *  AnimePahe are refused in a pack at ANY version — the
 *  repo copy is the owner's road for those now; our
 *  copy must not return through the pack road (an old
 *  pack still carrying one is refused whole at parse). */
private val PACK_FORBIDDEN_PACKAGES = setOf(
    "eu.kanade.tachiyomi.animeextension.all.desidubanime",
    "eu.kanade.tachiyomi.animeextension.all.anizone",
    "eu.kanade.tachiyomi.animeextension.all.animenest",
    "eu.kanade.tachiyomi.animeextension.all.animepahe"
)

/**
 * Parse + validate assets/pack.json. Pure (fixture-tested):
 * every field the installer later trusts is checked here —
 * shape, duplicates, removed packages, file naming,
 * checksum shape — so a damaged or forged index fails
 * plainly before a single inner APK is read.
 */
fun parsePackJson(text: String): PackIndex {
    val root = try {
        JsonParser.parseString(text).asJsonObject
    } catch (e: Exception) {
        throw IOException("This sources pack is damaged — its index can't be read.")
    }
    fun str(obj: com.google.gson.JsonObject, key: String): String =
        obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
    fun long(obj: com.google.gson.JsonObject, key: String): Long =
        obj.get(key)?.takeIf { it.isJsonPrimitive }
            ?.let { runCatching { it.asLong }.getOrNull() } ?: 0L

    if (long(root, "pack") != 1L) {
        throw IOException("This file is not our sources pack.")
    }
    val version = str(root, "version")
    val versionCode = long(root, "versionCode")
    if (version.isBlank() || versionCode <= 0L) {
        throw IOException("This sources pack is damaged — it has no version.")
    }
    val arr = root.get("sources")?.takeIf { it.isJsonArray }?.asJsonArray
        ?: throw IOException("This sources pack is damaged — it lists no sources.")
    if (arr.size() == 0 || arr.size() > 32) {
        throw IOException("This sources pack is damaged — it lists no sources.")
    }
    val seen = mutableSetOf<String>()
    val sources = arr.map { el ->
        val obj = el.takeIf { it.isJsonObject }?.asJsonObject
            ?: throw IOException("This sources pack is damaged — a source entry can't be read.")
        val name = str(obj, "name")
        val pkg = str(obj, "pkg")
        val entryVersion = str(obj, "version")
        val entryCode = long(obj, "versionCode")
        val file = str(obj, "file")
        val sha = str(obj, "sha256").lowercase()
        val size = long(obj, "size")
        val languages = obj.get("languages")
            ?.takeIf { it.isJsonArray }?.asJsonArray
            ?.mapNotNull {
                it.takeIf { v -> v.isJsonPrimitive }?.asString?.trim()
                    ?.takeIf { v -> v.isNotBlank() }
            }
            .orEmpty()
        when {
            name.isBlank() || entryVersion.isBlank() ->
                throw IOException("This sources pack is damaged — a source entry is incomplete.")
            !ExtensionLoader.isValidPackageName(pkg) ->
                throw IOException("This sources pack is damaged — a source package name is not valid.")
            pkg in PACK_FORBIDDEN_PACKAGES ->
                throw IOException("$name was removed from Xanyme and can no longer be installed.")
            !seen.add(pkg) ->
                throw IOException("This sources pack is damaged — $name is listed twice.")
            entryCode <= 0L || entryCode > Int.MAX_VALUE ->
                throw IOException("This sources pack is damaged — $name has no version.")
            file != "$pkg.apk" ->
                throw IOException("This sources pack is damaged — $name's file does not match its package.")
            !SHA256_HEX.matches(sha) ->
                throw IOException("This sources pack is damaged — $name has no checksum.")
            size <= 0L || size > SourcePackImport.MAX_APK_BYTES ->
                throw IOException("This sources pack is damaged — $name's file size is not believable.")
        }
        PackSourceEntry(
            name = name,
            pkg = pkg,
            version = entryVersion,
            versionCode = entryCode.toInt(),
            file = file,
            sha256 = sha,
            size = size,
            languages = languages
        )
    }
    return PackIndex(
        version = version,
        versionCode = versionCode,
        builtDate = str(root, "builtDate"),
        sources = sources
    )
}

/**
 * Row 306 (TV Add source from files said "no APK found"
 * with the pack sitting in storage, manual pick fine):
 * the old scan listed only the TOP level of Downloads and
 * volume roots, never recursed into the folders files
 * actually arrive in (Send files to TV, Telegram,
 * WhatsApp Documents, a subfolder of Downloads or USB),
 * skipped /storage/emulated/0's own root before
 * Android 11, and on Android 11+ boxes scoped storage
 * hides other apps' files from both the plain-folder and
 * MediaStore roads until the viewer grants all-files
 * access — so the scan must look in every common place,
 * recursively but bounded, and the sheet must offer that
 * one settings road plainly when the box hides files.
 * The helpers below are pure java.io so the scan rules
 * are unit-tested on the JVM with real temp folders.
 */

/** One folder the TV APK scan walks: [place] is the plain
 *  label its rows carry, [maxDepth] how many folder
 *  levels below [dir] the walk may go. */
data class ApkScanRoot(
    val dir: File,
    val place: String,
    val maxDepth: Int
)

fun isApkFileName(name: String): Boolean =
    name.length > 4 && name.endsWith(".apk", ignoreCase = true)

private val SCAN_SKIP_DIR_NAMES = setOf(
    ".thumbnails", ".trash", ".Trash", "cache", "Cache",
    "code_cache", "no_backup"
)

/** Folders never worth walking for a pack APK: other
 *  apps' private data/obb (huge, and scoped storage
 *  blocks them anyway), caches and hidden folders. The
 *  scan root itself is always walked, whatever its name. */
fun isSkippedApkScanDir(dir: File): Boolean {
    val name = dir.name
    if (name.startsWith(".") || name in SCAN_SKIP_DIR_NAMES) {
        return true
    }
    val parent = dir.parentFile?.name
    return parent == "Android" && (name == "data" || name == "obb")
}

/**
 * Bounded recursive .apk walk over [roots], in priority
 * order (Downloads first, whole-volume roots last), so a
 * tight budget is spent where a sent pack actually
 * lands. Bounds: [maxDirs] folders listed, [maxFound]
 * candidates collected, [deadlineMs] wall clock — a slow
 * USB stick can never hang the sheet. Canonical paths
 * are visited once, so symlink loops and overlapping
 * roots (Downloads inside the volume root) cost nothing.
 * Zero-byte files are not real APKs and are skipped.
 */
fun scanApkFiles(
    roots: List<ApkScanRoot>,
    maxDirs: Int = 6_000,
    maxFound: Int = 400,
    deadlineMs: Long = System.currentTimeMillis() + 9_000L,
    // Patch6: the caller can cancel the walk (sheet
    // closed / a fresher rescan started). Checked
    // between folders — one blocking listFiles() on a
    // slow USB stick still finishes that one folder.
    shouldContinue: () -> Boolean = { true }
): List<SourcePackImport.ImportFileCandidate> {
    val found = mutableListOf<SourcePackImport.ImportFileCandidate>()
    val visited = mutableSetOf<String>()
    // dir, its root (for the place label), depth below root
    val queue = ArrayDeque<Triple<File, ApkScanRoot, Int>>()
    for (root in roots) queue.addLast(Triple(root.dir, root, 0))
    var dirsListed = 0
    while (queue.isNotEmpty()) {
        if (!shouldContinue()) break
        if (dirsListed >= maxDirs || found.size >= maxFound) break
        if (System.currentTimeMillis() > deadlineMs) break
        val (dir, root, depth) = queue.removeFirst()
        val canonical = runCatching { dir.canonicalPath }
            .getOrDefault(dir.absolutePath)
        if (!visited.add(canonical)) continue
        val children = runCatching { dir.listFiles() }
            .getOrNull() ?: continue
        dirsListed++
        val subDirs = mutableListOf<File>()
        for (child in children) {
            when {
                child.isFile && isApkFileName(child.name) -> {
                    val size = runCatching { child.length() }
                        .getOrDefault(0L)
                    if (size > 0L) {
                        found += SourcePackImport.ImportFileCandidate(
                            name = child.name,
                            size = size,
                            modifiedMs = child.lastModified(),
                            place = if (depth == 0) {
                                root.place
                            } else {
                                root.place + " › " + dir.name
                            },
                            file = child
                        )
                        if (found.size >= maxFound) break
                    }
                }
                child.isDirectory && depth < root.maxDepth &&
                    !isSkippedApkScanDir(child) -> subDirs += child
            }
        }
        // Newest folders first: the pack was sent recently,
        // and the budget should reach it before old trees.
        subDirs.sortByDescending {
            runCatching { it.lastModified() }.getOrDefault(0L)
        }
        for (sub in subDirs) {
            queue.addLast(Triple(sub, root, depth + 1))
        }
    }
    return found
}

/**
 * One row per real file, newest first. The same pack is
 * routinely seen twice — once through MediaStore (a
 * content Uri, modified time in whole seconds) and once
 * as a plain file (exact milliseconds) — so identity is
 * the Uri/path OR name+size+modified-second, and the
 * plain-file row wins (it opens directly, no provider
 * permission in the way). Same name with a different
 * size is a different file and stays.
 */
fun dedupeAndSortApkCandidates(
    candidates: List<SourcePackImport.ImportFileCandidate>,
    limit: Int = 100
): List<SourcePackImport.ImportFileCandidate> {
    val out = mutableListOf<SourcePackImport.ImportFileCandidate>()
    val indexByKey = mutableMapOf<String, Int>()
    fun keysOf(
        c: SourcePackImport.ImportFileCandidate
    ): List<String> {
        val keys = mutableListOf(
            "name|" + c.name.lowercase() + "|" + c.size +
                "|" + (c.modifiedMs / 1000L)
        )
        c.uri?.let { keys += "uri|$it" }
        c.file?.let {
            keys += "path|" + runCatching { it.canonicalPath }
                .getOrDefault(it.absolutePath)
        }
        return keys
    }
    for (candidate in candidates) {
        val keys = keysOf(candidate)
        val existingAt = keys.firstNotNullOfOrNull {
            indexByKey[it]
        }
        if (existingAt == null) {
            val at = out.size
            out += candidate
            keys.forEach { indexByKey[it] = at }
        } else {
            val existing = out[existingAt]
            val better = when {
                existing.file == null && candidate.file != null ->
                    candidate
                candidate.file == null && existing.file != null ->
                    existing
                candidate.modifiedMs > existing.modifiedMs ->
                    candidate
                else -> existing
            }
            out[existingAt] = better
            keys.forEach { indexByKey[it] = existingAt }
        }
    }
    return out.sortedWith(
        compareByDescending<SourcePackImport.ImportFileCandidate> {
            it.modifiedMs
        }.thenBy { it.name.lowercase() }
    ).take(limit)
}

object SourcePackImport {
    /** Container package of our sources pack. */
    const val PACK_PACKAGE = "com.xanyme.sources.private"

    /** Pinned regional signing certificate (SHA-256 of the
     *  certificate, lowercase hex). A public cert hash in
     *  source identifies our pack; it unlocks nothing. A
     *  pack signed by any other key is refused. */
    const val PACK_SIGNER_SHA256 =
        "f6a61adb600c040f57f3fd313bfc4c85cdc3fccedfa7b37b776aca6efafc6408"

    /** repoUrl recorded for pack-installed rows. */
    const val REPO_PACK = "pack://xanyme/sources"

    /** repoUrl recorded for single-plugin rows. */
    const val REPO_FILE = "file://xanyme/import"

    /** Whole picked file cap (pack with every source). */
    const val MAX_PICKED_BYTES = 100L * 1024 * 1024

    /** One extension APK cap — the loader's own cap. */
    const val MAX_APK_BYTES = 50L * 1024 * 1024

    private const val MAX_ZIP_ENTRIES = 64
    private const val MAX_UNCOMPRESSED_BYTES = 110L * 1024 * 1024
    private const val MAX_PACK_JSON_BYTES = 256L * 1024

    enum class Kind { Pack, Single }

    /** One previewed source, staged on disk ready to
     *  install. [stagedFile] lives in the preview's
     *  staging dir and is deleted with it. */
    data class ImportItem(
        val name: String,
        val pkg: String,
        val version: String,
        val versionCode: Int,
        val language: String,
        val state: ImportState,
        val installedVersion: String,
        val installedCode: Int,
        val stagedFile: File,
        val sha256: String,
        /** Non-blank: this pack entry is damaged and
         *  will not install; the rest of the pack still
         *  previews (reviewer P2 partial preview). */
        val damagedReason: String = ""
    )

    /** A verified file, ready for the preview sheet.
     *  Nothing has installed and no extension code has run. */
    data class ImportPreview(
        val kind: Kind,
        val fileName: String,
        val packVersion: String,
        val packVersionCode: Long,
        val signerSha256: String,
        val items: List<ImportItem>,
        val stagingDir: File
    )

    enum class Outcome { Installed, Updated, Reinstalled, Downgraded, Failed }

    data class ImportResult(
        val item: ImportItem,
        val outcome: Outcome,
        val reason: String = "",
        val loaded: List<AnimeCatalogueSource> = emptyList()
    )

    /** One .apk candidate in the TV file browser. */
    data class ImportFileCandidate(
        val name: String,
        val size: Long,
        val modifiedMs: Long,
        val place: String,
        val uri: Uri? = null,
        val file: File? = null
    )

    // ---- Prepare (copy → verify → preview) ----

    private fun stagingRoot(context: Context): File =
        File(context.filesDir, "import-staging").apply { mkdirs() }

    /** Delete staging left by an earlier preview/process;
     *  a preview never survives the screen that made it. */
    private fun cleanStaging(context: Context) {
        stagingRoot(context).listFiles()?.forEach { dir ->
            dir.walkBottomUp().forEach { f ->
                runCatching { f.setWritable(true) }
                runCatching { f.delete() }
            }
        }
    }

    fun cleanup(preview: ImportPreview?) {
        preview ?: return
        preview.stagingDir.walkBottomUp().forEach { f ->
            runCatching { f.setWritable(true) }
            runCatching { f.delete() }
        }
    }

    private fun copyCapped(input: InputStream, dest: File, cap: Long, what: String): Long {
        var total = 0L
        dest.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > cap) throw IOException("$what is too large.")
                out.write(buffer, 0, read)
            }
            out.flush()
        }
        return total
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Archive facts read WITHOUT loading any code. */
    private class ArchiveFacts(
        val pkg: String,
        val versionName: String,
        val versionCode: Long,
        val label: String,
        val meta: android.os.Bundle?
    )

    private fun archiveFacts(context: Context, file: File): ArchiveFacts? =
        runCatching {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val info = pm.getPackageArchiveInfo(
                file.absolutePath,
                android.content.pm.PackageManager.GET_META_DATA
            ) ?: return null
            val appInfo = info.applicationInfo
            if (appInfo != null) {
                appInfo.sourceDir = file.absolutePath
                appInfo.publicSourceDir = file.absolutePath
            }
            ArchiveFacts(
                pkg = info.packageName.orEmpty(),
                versionName = info.versionName.orEmpty(),
                versionCode = if (Build.VERSION.SDK_INT >= 28) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                },
                label = appInfo?.loadLabel(pm)?.toString().orEmpty(),
                meta = appInfo?.metaData
            )
        }.getOrNull()

    private fun metaString(meta: android.os.Bundle?, key: String): String =
        meta?.get(key)?.toString()?.trim().orEmpty()

    /** Installed truth for preview classification: DB row
     *  and/or the APK on disk, whichever says more. */
    private class InstalledTruth(
        val exists: Boolean,
        val version: String,
        val code: Int
    )

    private suspend fun installedTruth(
        context: Context,
        db: AppDatabase,
        pkg: String
    ): InstalledTruth {
        val rows = db.source().all().first().filter { it.pkg == pkg }
        val diskCode = ExtensionLoader.installedApkVersionCode(context, pkg)
        val exists = rows.isNotEmpty() ||
            ExtensionLoader.isInstalled(context, pkg)
        return InstalledTruth(
            exists = exists,
            version = rows.firstOrNull()?.version.orEmpty(),
            code = maxOf(rows.maxOfOrNull { it.versionCode } ?: 0, diskCode)
        )
    }

    /** Phone SAF road: the picked document is streamed
     *  into private staging first — never read in place. */
    suspend fun prepareFromUri(
        context: Context,
        uri: Uri,
        db: AppDatabase
    ): ImportPreview = withContext(Dispatchers.IO) {
        var displayName = "picked file"
        runCatching {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.takeIf { it.isNotBlank() }
                        ?.let { displayName = it }
                }
            }
        }
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("That file can't be opened. Pick it again.")
        input.use { prepareFromStream(context, it, displayName, db) }
    }

    /** TV browser road for a plain file path. */
    suspend fun prepareFromFile(
        context: Context,
        file: File,
        db: AppDatabase
    ): ImportPreview = withContext(Dispatchers.IO) {
        if (!file.isFile) {
            throw IOException("That file is no longer there. Refresh the list.")
        }
        file.inputStream().use {
            prepareFromStream(context, it, file.name, db)
        }
    }

    suspend fun prepareFromCandidate(
        context: Context,
        candidate: ImportFileCandidate,
        db: AppDatabase
    ): ImportPreview = when {
        candidate.uri != null -> prepareFromUri(context, candidate.uri, db)
        candidate.file != null -> prepareFromFile(context, candidate.file, db)
        else -> throw IOException("That file can't be opened. Pick it again.")
    }

    private suspend fun prepareFromStream(
        context: Context,
        input: InputStream,
        displayName: String,
        db: AppDatabase
    ): ImportPreview {
        cleanStaging(context)
        val stagingDir = File(
            stagingRoot(context),
            "import-${System.nanoTime()}"
        ).apply { mkdirs() }
        try {
            val picked = File(stagingDir, "picked.apk")
            copyCapped(input, picked, MAX_PICKED_BYTES, "That file")
            if (picked.length() == 0L) {
                throw IOException("That file is empty.")
            }
            val facts = archiveFacts(context, picked)
                ?: throw IOException(
                    "That file is not a sources pack or a source APK."
                )
            val packMark = metaString(facts.meta, "xanyme.sources.pack")
            val isPackShape = facts.pkg == PACK_PACKAGE || packMark == "1"
            return if (isPackShape) {
                preparePack(context, picked, displayName, facts, stagingDir, db)
            } else {
                prepareSingle(context, picked, displayName, facts, stagingDir, db)
            }
        } catch (t: Throwable) {
            cleanup(
                ImportPreview(
                    Kind.Single, displayName, "", 0L, "",
                    emptyList(), stagingDir
                )
            )
            throw t
        }
    }

    private suspend fun preparePack(
        context: Context,
        picked: File,
        displayName: String,
        facts: ArchiveFacts,
        stagingDir: File,
        db: AppDatabase
    ): ImportPreview {
        // Signer pin first: a pack-shaped file from any
        // other key is refused outright — it never falls
        // through to the single-plugin warning road.
        val signers = ExtensionLoader.apkSignerDigests(context, picked)
        if (signers != setOf(PACK_SIGNER_SHA256)) {
            throw IOException(
                "This is not our sources pack — it was not signed with our key."
            )
        }
        if (facts.pkg != PACK_PACKAGE) {
            throw IOException("This is not our sources pack.")
        }
        val zip = try {
            ZipFile(picked)
        } catch (e: Exception) {
            throw IOException("This sources pack is damaged — it can't be opened.")
        }
        zip.use {
            val entries = zip.entries().toList()
            if (entries.size > MAX_ZIP_ENTRIES) {
                throw IOException("This sources pack is damaged — it holds too many files.")
            }
            var uncompressed = 0L
            val byName = mutableMapOf<String, java.util.zip.ZipEntry>()
            for (entry in entries) {
                if (entry.isDirectory) continue
                if (!isSafeZipEntryName(entry.name) ||
                    byName.put(entry.name, entry) != null
                ) {
                    throw IOException("This sources pack is damaged — a file path inside it is not safe.")
                }
                if (entry.size > 0) uncompressed += entry.size
                if (uncompressed > MAX_UNCOMPRESSED_BYTES) {
                    throw IOException("This sources pack is too large.")
                }
                val allowed = entry.name == "AndroidManifest.xml" ||
                    entry.name == "resources.arsc" ||
                    entry.name == "assets/pack.json" ||
                    (entry.name.startsWith("assets/sources/") &&
                        entry.name.endsWith(".apk")) ||
                    entry.name.startsWith("META-INF/")
                if (!allowed) {
                    throw IOException("This sources pack is damaged — it holds a file that does not belong in it.")
                }
            }
            val indexEntry = byName["assets/pack.json"]
                ?: throw IOException("This sources pack is damaged — its index is missing.")
            if (indexEntry.size > MAX_PACK_JSON_BYTES) {
                throw IOException("This sources pack is damaged — its index is too large.")
            }
            val indexText = zip.getInputStream(indexEntry).use { input ->
                val bytes = java.io.ByteArrayOutputStream()
                copyCappedTo(input, bytes, MAX_PACK_JSON_BYTES)
                bytes.toString(Charsets.UTF_8.name())
            }
            val index = parsePackJson(indexText)
            // Manifest, meta-data and index must agree.
            val metaVersion = metaString(facts.meta, "xanyme.sources.pack.version")
            if (index.version != facts.versionName ||
                index.versionCode != facts.versionCode ||
                (metaVersion.isNotBlank() && metaVersion != index.version)
            ) {
                throw IOException("This sources pack is damaged — its versions don't agree.")
            }
            val expectedFiles = index.sources.map {
                "assets/sources/${it.file}"
            }.toSet()
            val actualFiles = byName.keys.filter {
                it.startsWith("assets/sources/")
            }.toSet()
            if (!expectedFiles.containsAll(actualFiles)) {
                // A file the index never named is a pack
                // integrity failure, not one damaged
                // source: refuse the whole pack.
                throw IOException("This sources pack is damaged — its sources don't match its index.")
            }
            val items = mutableListOf<ImportItem>()
            for (entry in index.sources) {
              try {
                val zipEntry = byName["assets/sources/${entry.file}"]
                    ?: throw IOException(
                        "${entry.name} is missing inside this pack."
                    )
                val staged = File(stagingDir, entry.file)
                val written = zip.getInputStream(zipEntry).use { input ->
                    copyCapped(input, staged, MAX_APK_BYTES, entry.name)
                }
                if (written != entry.size || sha256(staged) != entry.sha256) {
                    throw IOException(
                        "${entry.name} inside this pack is damaged — its checksum doesn't match."
                    )
                }
                val inner = archiveFacts(context, staged)
                    ?: throw IOException("${entry.name} inside this pack can't be read.")
                if (inner.pkg != entry.pkg ||
                    inner.versionCode != entry.versionCode.toLong() ||
                    inner.versionName != entry.version
                ) {
                    throw IOException(
                        "${entry.name} inside this pack doesn't match its index entry."
                    )
                }
                if (ExtensionLoader.apkSignerDigests(context, staged) !=
                    setOf(PACK_SIGNER_SHA256)
                ) {
                    throw IOException(
                        "${entry.name} inside this pack was not signed with our key."
                    )
                }
                if (metaString(inner.meta, "tachiyomi.animeextension.class")
                        .isBlank()
                ) {
                    throw IOException("${entry.name} inside this pack is not a source.")
                }
                val truth = installedTruth(context, db, entry.pkg)
                items += ImportItem(
                    name = entry.name,
                    pkg = entry.pkg,
                    version = entry.version,
                    versionCode = entry.versionCode,
                    language = entry.languages.firstOrNull()
                        ?: languageFromPackage(entry.pkg),
                    state = classifyImport(
                        truth.exists, truth.code, entry.versionCode
                    ),
                    installedVersion = truth.version,
                    installedCode = truth.code,
                    stagedFile = staged,
                    sha256 = entry.sha256
                )
              } catch (e: CancellationException) {
                throw e
              } catch (t: Throwable) {
                if (t is OutOfMemoryError) throw t
                // One damaged inner APK (reviewer P2):
                // name it in the preview, unticked and
                // uninstallable, and let the verified
                // rest of the pack install. Its staged
                // bytes are deleted so nothing damaged
                // can reach the installer.
                runCatching {
                    File(stagingDir, entry.file).delete()
                }
                val truth = installedTruth(context, db, entry.pkg)
                items += ImportItem(
                    name = entry.name,
                    pkg = entry.pkg,
                    version = entry.version,
                    versionCode = entry.versionCode,
                    language = entry.languages.firstOrNull()
                        ?: languageFromPackage(entry.pkg),
                    state = classifyImport(
                        truth.exists, truth.code, entry.versionCode
                    ),
                    installedVersion = truth.version,
                    installedCode = truth.code,
                    stagedFile = File(stagingDir, entry.file),
                    sha256 = entry.sha256,
                    damagedReason = (t as? IOException)?.message
                        ?.takeIf { it.isNotBlank() }
                        ?: "${entry.name} inside this pack is damaged."
                )
              }
            }
            return ImportPreview(
                kind = Kind.Pack,
                fileName = displayName,
                packVersion = index.version,
                packVersionCode = index.versionCode,
                signerSha256 = PACK_SIGNER_SHA256,
                items = items,
                stagingDir = stagingDir
            )
        }
    }

    private fun copyCappedTo(
        input: InputStream,
        out: java.io.ByteArrayOutputStream,
        cap: Long
    ) {
        var total = 0L
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > cap) {
                throw IOException("This sources pack is damaged — its index is too large.")
            }
            out.write(buffer, 0, read)
        }
    }

    private suspend fun prepareSingle(
        context: Context,
        picked: File,
        displayName: String,
        facts: ArchiveFacts,
        stagingDir: File,
        db: AppDatabase
    ): ImportPreview {
        if (picked.length() > MAX_APK_BYTES) {
            throw IOException("That source file is too large.")
        }
        if (!ExtensionLoader.isValidPackageName(facts.pkg)) {
            throw IOException("That file is not a source APK.")
        }
        if (facts.pkg in ExtensionLoader.REMOVED_EXTENSION_PACKAGES ||
            ExtensionLoader.isRemovedBuiltinCopy(context, picked, facts.pkg)
        ) {
            throw IOException(
                "This source was removed from Xanyme and can no longer be installed."
            )
        }
        if (metaString(facts.meta, "tachiyomi.animeextension.class").isBlank()) {
            throw IOException(
                "That APK is not a source plugin — it has no source inside it."
            )
        }
        if (facts.versionCode <= 0L ||
            facts.versionCode > Int.MAX_VALUE ||
            facts.versionName.isBlank()
        ) {
            throw IOException(
                "That source file has no believable version, so it can't be installed."
            )
        }
        val signers = ExtensionLoader.apkSignerDigests(context, picked)
        if (signers.isEmpty()) {
            throw IOException("That source file is not signed, so it can't be installed.")
        }
        // Single-plugin identity (reviewer P1): package
        // AND signers are the identity. Our package name
        // under another key is not our source; a signer
        // change over an installed copy is refused at
        // preview, not discovered mid-install.
        if (facts.pkg in ExtensionLoader.BUILTIN_EXTENSION_PACKAGES &&
            signers != setOf(PACK_SIGNER_SHA256)
        ) {
            throw IOException(
                "This file uses our source's package name but was not signed with our key, so it can't be installed. Use our sources pack."
            )
        }
        val installedSigners =
            ExtensionLoader.installedSignerDigests(context, facts.pkg)
        if (installedSigners.isNotEmpty() &&
            installedSigners != signers
        ) {
            throw IOException(
                "This file is signed with a different key than the installed copy. Uninstall the installed source first if you trust this file."
            )
        }
        val name = facts.label.takeIf { it.isNotBlank() }
            ?: facts.pkg.substringAfterLast('.')
                .replaceFirstChar { it.uppercase() }
        val truth = installedTruth(context, db, facts.pkg)
        val item = ImportItem(
            name = name,
            pkg = facts.pkg,
            version = facts.versionName,
            versionCode = facts.versionCode.toInt(),
            language = languageFromPackage(facts.pkg),
            state = classifyImport(
                truth.exists, truth.code, facts.versionCode.toInt()
            ),
            installedVersion = truth.version,
            installedCode = truth.code,
            stagedFile = picked,
            sha256 = sha256(picked)
        )
        return ImportPreview(
            kind = Kind.Single,
            fileName = displayName,
            packVersion = "",
            packVersionCode = 0L,
            signerSha256 = signers.sorted().joinToString(","),
            items = listOf(item),
            stagingDir = stagingDir
        )
    }

    // ---- Sequential install ----

    /**
     * Install the ticked sources ONE AT A TIME (2 GB
     * discipline), each through verifyAndReplace. A source
     * that fails keeps its working version (stage-load
     * rollback) and is named in its result; the rest still
     * install. Rows keep their identity/enabled state and
     * gain the pack/file origin.
     */
    suspend fun installSelected(
        context: Context,
        db: AppDatabase,
        preview: ImportPreview,
        selectedPkgs: Set<String>,
        shouldStop: () -> Boolean = { false },
        onProgress: suspend (done: Int, total: Int, item: ImportItem) -> Unit
    ): List<ImportResult> = withContext(Dispatchers.IO) {
        // Damaged pack entries never install, even if a
        // stale selection somehow names them.
        val chosen = preview.items.filter {
            it.pkg in selectedPkgs && it.damagedReason.isBlank()
        }
        val results = mutableListOf<ImportResult>()
        val baseOrigin = if (preview.kind == Kind.Pack) {
            SourceOrigin.PACK
        } else {
            SourceOrigin.FILE
        }
        for ((index, item) in chosen.withIndex()) {
            // Busy-sheet Stop (reviewer P1): checked
            // BETWEEN sources, so a stop never leaves a
            // half-replaced APK; landed sources stand
            // and the result sheet names the partial.
            if (shouldStop()) break
            currentCoroutineContext().ensureActive()
            onProgress(index, chosen.size, item)
            val wasInstalled = ExtensionLoader.isInstalled(context, item.pkg)
            // A single-source file carrying one of OUR
            // packages passed the pinned-signer check in
            // installFromFile: it is ours (PRESERVED —
            // ours, never pack-owned), not a generic
            // file plugin.
            val origin = if (
                baseOrigin == SourceOrigin.FILE &&
                ExtensionLoader.isOurExtensionPackage(item.pkg)
            ) {
                SourceOrigin.PRESERVED
            } else {
                baseOrigin
            }
            try {
                val twinPkg = ExtensionLoader.builtinTwinOf(item.pkg)
                val twinOrigin = if (twinPkg == null) {
                    null
                } else {
                    db.source().all().first()
                        .firstOrNull { it.pkg == twinPkg }?.origin
                }
                val apk = ExtensionLoader.installFromFile(
                    context, item.pkg, item.stagedFile, baseOrigin,
                    twinOrigin = twinOrigin
                )
                val loaded = ExtensionLoader.loadApk(context, apk)
                if (loaded.isEmpty()) {
                    // A brand-new broken plugin must not strand
                    // an invisible APK; an update already
                    // stage-loaded inside verifyAndReplace, so
                    // empty here means the working copy is the
                    // one on disk — leave it.
                    if (!wasInstalled) {
                        ExtensionLoader.uninstall(context, item.pkg)
                    }
                    throw IOException(
                        "Couldn't load this source — no working source inside it."
                    )
                }
                // Retire the repo twin BEFORE registering
                // ours (reviewer P1 id collision): twin
                // and pack copy share the source id, so
                // retiring after register found no twin
                // in the registry, left its verdict/pick
                // state stranded under our id, and lost
                // its disabled switch. Retiring first,
                // keeping the ids our copy carries,
                // transfers pick/pairings to the same
                // source and clears only the twin's
                // verdict, which ours must earn itself.
                var twinDisabledNames = emptySet<String>()
                if (ExtensionLoader.isOurExtensionPackage(item.pkg) &&
                    origin != SourceOrigin.FILE
                ) {
                    twinDisabledNames = retireRepoTwins(
                        context, db, item.pkg,
                        keepIds = loaded.map { it.id }.toSet()
                    )
                }
                LoadedExtensions.unregister(
                    LoadedExtensions.sourcesOfPkg(item.pkg)
                )
                LoadedExtensions.register(loaded, item.pkg)
                writeRows(
                    db, item, loaded, origin,
                    disabledNames = twinDisabledNames
                )
                LoadedExtensions.clearLoadError(item.pkg)
                results += ImportResult(
                    item = item,
                    outcome = when (item.state) {
                        ImportState.New -> Outcome.Installed
                        ImportState.Update -> Outcome.Updated
                        ImportState.Same -> Outcome.Reinstalled
                        ImportState.Older -> Outcome.Downgraded
                    },
                    loaded = loaded
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                // Error catch (reviewer P1): extension
                // code can throw LinkageError /
                // ExceptionInInitializerError, not just
                // Exception. One broken source is named
                // and the rest still install; only a
                // real VM failure escapes.
                if (t is OutOfMemoryError) throw t
                Diagnostics.record(
                    db, item.name, item.pkg,
                    if (preview.kind == Kind.Pack) {
                        "Sources pack install"
                    } else {
                        "Source file install"
                    },
                    t
                )
                results += ImportResult(
                    item = item,
                    outcome = Outcome.Failed,
                    reason = t.userReason()
                )
            }
        }
        if (preview.kind == Kind.Pack) {
            val landed = results.filter {
                it.outcome != Outcome.Failed
            }.map { it.item.pkg }
            if (landed.isNotEmpty()) {
                val prior = db.sourcePacks().recordOnce()
                val rows = db.source().all().first()
                val stillPack = rows.filter {
                    it.origin == SourceOrigin.PACK
                }.map { it.pkg }.distinct()
                // Full success only earns the new pack
                // version (reviewer P2): every pack
                // entry ticked and landed. A subset,
                // a failure, a damaged entry or a Stop
                // keeps the prior version (or none).
                val fullSuccess =
                    chosen.size == preview.items.size &&
                        results.size == chosen.size &&
                        results.none {
                            it.outcome == Outcome.Failed
                        }
                val version = packRecordVersion(
                    fullSuccess, prior?.version,
                    preview.packVersion
                )
                db.sourcePacks().upsert(
                    SourcePackRecord(
                        id = 1,
                        version = version,
                        versionCode = if (fullSuccess) {
                            preview.packVersionCode
                        } else {
                            prior?.versionCode ?: 0L
                        },
                        installedAt = if (fullSuccess) {
                            System.currentTimeMillis()
                        } else {
                            prior?.installedAt
                                ?: System.currentTimeMillis()
                        },
                        sourcePkgs = mergePackPkgs(
                            reconcilePackPkgs(
                                prior?.sourcePkgs
                                    ?.split(',')
                                    ?.map { it.trim() }
                                    ?.filter { it.isNotEmpty() }
                                    ?: emptyList(),
                                stillPack
                            ),
                            landed
                        ).joinToString(",")
                    )
                )
            }
        }
        results
    }

    /** Reconcile the pack record with installed truth
     *  (reviewer P1 stale record): packages whose row no
     *  longer says origin=pack leave the record; an
     *  empty record is cleared. Called after individual
     *  uninstalls and before Remove pack, so a stale
     *  record can never claim or delete a source the
     *  pack no longer owns. */
    suspend fun reconcilePackRecord(db: AppDatabase) {
        val record = db.sourcePacks().recordOnce() ?: return
        val packPkgs = db.source().all().first()
            .filter { it.origin == SourceOrigin.PACK }
            .map { it.pkg }.distinct()
        val kept = reconcilePackPkgs(
            record.sourcePkgs.split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() },
            packPkgs
        )
        when {
            kept.isEmpty() -> db.sourcePacks().clear()
            kept.joinToString(",") != record.sourcePkgs ->
                db.sourcePacks().upsert(
                    record.copy(
                        sourcePkgs = kept.joinToString(",")
                    )
                )
        }
    }

    /** Remove repo twins of our just-installed package
     *  BEFORE ours registers: APK, registry entry and
     *  rows go; id-keyed pick/pairings for [keepIds]
     *  (the same source under our copy) transfer,
     *  while the twin's health/verdict for those ids
     *  clears so ours earns its own. Returns the
     *  twin's disabled source names so the switch
     *  survives the ownership change. */
    private suspend fun retireRepoTwins(
        context: Context,
        db: AppDatabase,
        ourPkg: String,
        keepIds: Set<Long>
    ): Set<String> {
        val rows = db.source().all().first()
        val twinPkgs = rows.map { it.pkg }.distinct().filter {
            it != ourPkg &&
                ExtensionLoader.builtinTwinOf(it) == ourPkg
        }
        val disabledNames = mutableSetOf<String>()
        for (twinPkg in twinPkgs) {
            val twinRows = rows.filter { it.pkg == twinPkg }
            twinRows.filter { !it.enabled }
                .forEach { disabledNames += it.name.lowercase() }
            val twinLoaded = LoadedExtensions.sourcesOfPkg(twinPkg)
            ExtensionLoader.uninstall(context, twinPkg)
            LoadedExtensions.unregister(twinLoaded)
            LoadedExtensions.clearLoadError(twinPkg)
            for (source in twinLoaded) {
                SourceHealth.remove(source.id)
                SourceTestStore.remove(source.id)
                db.sourceTests().delete(source.id)
                if (source.id !in keepIds) {
                    db.source().deletePick(source.id.toString())
                    db.sourceShow().deleteAllForSource(source.id)
                }
            }
            for (row in twinRows) {
                db.source().delete(row.id)
                val rowId = row.id.toLongOrNull()
                if (rowId == null || rowId !in keepIds) {
                    db.source().deletePick(row.id)
                    rowId?.let { id ->
                        db.sourceShow().deleteAllForSource(id)
                    }
                }
                rowId?.let { id ->
                    SourceHealth.remove(id)
                    SourceTestStore.remove(id)
                    db.sourceTests().delete(id)
                }
            }
        }
        return disabledNames
    }

    /** DB rows for one installed extension: existing rows
     *  keep id + enabled, gain version/origin; a section
     *  the new version no longer carries loses its row,
     *  pick, pairing and verdict (no ghosts). */
    private suspend fun writeRows(
        db: AppDatabase,
        item: ImportItem,
        loaded: List<AnimeCatalogueSource>,
        origin: String,
        disabledNames: Set<String> = emptySet()
    ) {
        val existing = db.source().all().first()
            .filter { it.pkg == item.pkg }
        val repoUrl = when (origin) {
            SourceOrigin.PACK -> REPO_PACK
            SourceOrigin.PRESERVED -> REPO_PACK
            else -> REPO_FILE
        }
        val apkUrl = "$repoUrl/${item.pkg}"
        val usedRowIds = mutableSetOf<String>()
        for (source in loaded) {
            val match = existing.firstOrNull {
                it.id !in usedRowIds &&
                    it.name.equals(source.name, ignoreCase = true) &&
                    it.language.equals(source.lang, ignoreCase = true)
            } ?: existing.firstOrNull {
                it.id !in usedRowIds &&
                    it.name.equals(source.name, ignoreCase = true)
            } ?: existing.singleOrNull()
                ?.takeIf { loaded.size == 1 && it.id !in usedRowIds }
            if (match != null) usedRowIds += match.id
            db.source().upsert(
                InstalledSource(
                    id = match?.id ?: source.id.toString(),
                    name = source.name,
                    language = source.lang,
                    version = item.version,
                    repoUrl = repoUrl,
                    enabled = match?.enabled
                        ?: (source.name.lowercase()
                            !in disabledNames),
                    pkg = item.pkg,
                    apkUrl = apkUrl,
                    versionCode = item.versionCode,
                    origin = origin
                )
            )
        }
        for (row in existing) {
            if (row.id in usedRowIds) continue
            // Same identity under a drifted id is replaced,
            // never joined by a twin row.
            db.source().delete(row.id)
            db.source().deletePick(row.id)
            row.id.toLongOrNull()?.let { id ->
                SourceHealth.remove(id)
                SourceTestStore.remove(id)
                db.sourceTests().delete(id)
                db.sourceShow().deleteAllForSource(id)
            }
        }
    }

    // ---- TV file browser candidates ----

    /** Android 11+ scoped storage: without all-files
     *  access the box hides other apps' APKs from every
     *  automatic road (plain folders AND MediaStore show
     *  only our own files) — the manual system picker
     *  still works, which is exactly row 306. The sheet
     *  offers the one settings toggle when this is false;
     *  phone never asks (it uses the picker). */
    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < 30 ||
            runCatching { Environment.isExternalStorageManager() }
                .getOrDefault(false)

    /**
     * .apk files the TV browser can offer, newest first:
     * MediaStore Downloads/files on EVERY volume (USB
     * included) plus a bounded recursive walk of the
     * places a pack actually lands — Downloads, Documents,
     * the phone-transfer folders (Send files to TV,
     * Telegram, WhatsApp…), internal storage and every
     * USB/storage volume the box exposes. Deduplicated.
     * An empty list is honest: the sheet then offers the
     * all-files settings road and the system picker.
     *
     * Patch6: ONE total deadline covers MediaStore AND
     * the file walk together (the walk's 9 s used to
     * start only after unbounded MediaStore queries),
     * and the scan is cancellable — closing the sheet
     * or starting a fresher rescan stops it between
     * collections/folders/rows instead of leaving a
     * zombie walk competing with the new one. A single
     * blocking query/listFiles still finishes that one
     * call; nothing here can interrupt inside it.
     */
    suspend fun listTvCandidates(
        context: Context
    ): List<ImportFileCandidate> {
        val deadlineMs = System.currentTimeMillis() +
            TV_SCAN_TOTAL_MS
        val job = currentCoroutineContext()[Job]
        val found = mutableListOf<ImportFileCandidate>()
        found += mediaStoreCandidates(context, deadlineMs)
        currentCoroutineContext().ensureActive()
        if (System.currentTimeMillis() <= deadlineMs) {
            found += scanApkFiles(
                scanRoots(context),
                deadlineMs = deadlineMs,
                shouldContinue = { job?.isActive != false }
            )
        }
        return dedupeAndSortApkCandidates(found)
    }

    /** Total TV scan budget, MediaStore + walk. */
    private const val TV_SCAN_TOTAL_MS = 12_000L

    private suspend fun mediaStoreCandidates(
        context: Context,
        deadlineMs: Long
    ): List<ImportFileCandidate> {
        val out = mutableListOf<ImportFileCandidate>()
        // (collection, fallback place) per volume: the
        // Downloads collection and the files collection,
        // on internal storage and each USB volume alike.
        val collections = mutableListOf<Pair<Uri, String>>()
        if (Build.VERSION.SDK_INT >= 29) {
            val volumes = runCatching {
                MediaStore.getExternalVolumeNames(context)
            }.getOrDefault(setOf(MediaStore.VOLUME_EXTERNAL))
            for (volume in volumes) {
                val place = if (
                    volume == MediaStore.VOLUME_EXTERNAL_PRIMARY ||
                    volume == MediaStore.VOLUME_EXTERNAL
                ) {
                    "Downloads"
                } else {
                    "USB"
                }
                runCatching {
                    collections +=
                        MediaStore.Downloads.getContentUri(volume) to
                        place
                }
                runCatching {
                    collections +=
                        MediaStore.Files.getContentUri(volume) to
                        if (place == "Downloads") "Storage" else place
                }
            }
        } else {
            // Pre-Android-10 boxes: the files collection
            // with READ_EXTERNAL_STORAGE sees Downloads
            // and USB alike.
            runCatching {
                collections +=
                    MediaStore.Files.getContentUri("external") to
                    "Storage"
            }
        }
        val job = currentCoroutineContext()[Job]
        for ((collection, fallbackPlace) in collections) {
            // Total-deadline + cancellation gate between
            // collections (patch6); ensureActive sits
            // OUTSIDE runCatching so cancellation is
            // never swallowed as a query failure.
            currentCoroutineContext().ensureActive()
            if (System.currentTimeMillis() > deadlineMs) break
            runCatching {
                val projection = mutableListOf(
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_MODIFIED
                )
                if (Build.VERSION.SDK_INT >= 29) {
                    projection += MediaStore.MediaColumns.RELATIVE_PATH
                }
                context.contentResolver.query(
                    collection,
                    projection.toTypedArray(),
                    // Name in either case, or the APK mime
                    // type for files a sender renamed.
                    "(${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?" +
                        " OR ${MediaStore.MediaColumns.DISPLAY_NAME}" +
                        " LIKE ? OR " +
                        "${MediaStore.MediaColumns.MIME_TYPE} = ?)",
                    arrayOf(
                        "%.apk", "%.APK",
                        "application/vnd.android.package-archive"
                    ),
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { c ->
                    val idAt = c.getColumnIndexOrThrow(
                        MediaStore.MediaColumns._ID
                    )
                    val nameAt = c.getColumnIndexOrThrow(
                        MediaStore.MediaColumns.DISPLAY_NAME
                    )
                    val sizeAt = c.getColumnIndexOrThrow(
                        MediaStore.MediaColumns.SIZE
                    )
                    val dateAt = c.getColumnIndexOrThrow(
                        MediaStore.MediaColumns.DATE_MODIFIED
                    )
                    val pathAt = if (Build.VERSION.SDK_INT >= 29) {
                        c.getColumnIndex(
                            MediaStore.MediaColumns.RELATIVE_PATH
                        )
                    } else {
                        -1
                    }
                    var rows = 0
                    while (c.moveToNext() && rows < 200) {
                        // Deadline/cancel inside a long
                        // cursor too (patch6).
                        if (job?.isActive == false ||
                            System.currentTimeMillis() >
                            deadlineMs
                        ) {
                            break
                        }
                        rows++
                        val name = c.getString(nameAt) ?: continue
                        if (!isApkFileName(name)) continue
                        val size = c.getLong(sizeAt)
                        if (size <= 0L) continue
                        val relative = if (pathAt >= 0) {
                            c.getString(pathAt).orEmpty()
                                .trim('/').substringBefore('/')
                        } else {
                            ""
                        }
                        out += ImportFileCandidate(
                            name = name,
                            size = size,
                            modifiedMs = c.getLong(dateAt) * 1000L,
                            place = relative.ifBlank { fallbackPlace },
                            uri = Uri.withAppendedPath(
                                collection,
                                c.getLong(idAt).toString()
                            )
                        )
                    }
                }
            }
        }
        return out
    }

    /** Every folder worth walking, in priority order:
     *  Downloads and the transfer folders first (where a
     *  sent pack lands), whole-volume roots last. The
     *  same folder reached by two roads keeps the deeper
     *  walk and the first, plainest label. */
    private fun scanRoots(context: Context): List<ApkScanRoot> {
        val roots = LinkedHashMap<String, ApkScanRoot>()
        fun add(dir: File?, place: String, maxDepth: Int) {
            dir ?: return
            val key = runCatching { dir.canonicalPath }
                .getOrDefault(dir.absolutePath)
            val existing = roots[key]
            if (existing == null) {
                roots[key] = ApkScanRoot(dir, place, maxDepth)
            } else if (maxDepth > existing.maxDepth) {
                roots[key] = existing.copy(maxDepth = maxDepth)
            }
        }

        val primary = runCatching {
            Environment.getExternalStorageDirectory()
        }.getOrNull()
        // Downloads, both spellings, public road first.
        runCatching {
            Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            )
        }.getOrNull()?.let { add(it, "Downloads", 4) }
        primary?.let { root ->
            add(File(root, "Download"), "Downloads", 4)
            add(File(root, "Downloads"), "Downloads", 4)
            // Where files sent from a phone actually land.
            for (folder in listOf(
                "Send files to TV", "Telegram", "WhatsApp",
                "WhatsApp Business", "Documents", "Bluetooth",
                "SHAREit", "ShareMe", "Xender", "Movies"
            )) {
                add(File(root, folder), folder, 4)
            }
            // Messaging media moved under Android/media on
            // newer Android: known apps deep, the rest
            // shallower, both bounded by the walk budget.
            val media = File(root, "Android/media")
            for (pkg in listOf(
                "com.whatsapp", "com.whatsapp.w4b",
                "org.telegram.messenger", "org.thunderdog.challegram"
            )) {
                add(File(media, pkg), "Storage", 6)
            }
            add(media, "Storage", 5)
        }
        runCatching {
            Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOCUMENTS
            )
        }.getOrNull()?.let { add(it, "Documents", 4) }

        // Every storage volume: StorageManager on
        // Android 11+, app-specific dirs on older boxes
        // (their path reveals the volume root), and the
        // plain mount points TV firmware loves.
        val volumeRoots = mutableListOf<Pair<File, String>>()
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val manager = context.getSystemService(
                    android.os.storage.StorageManager::class.java
                )
                manager?.storageVolumes?.forEach { volume ->
                    volume.directory?.let { dir ->
                        volumeRoots += dir to
                            if (volume.isRemovable) "USB" else "Storage"
                    }
                }
            }
        }
        val appDirs = mutableListOf<File>()
        runCatching {
            context.getExternalFilesDirs(null)
                .filterNotNull().forEach { appDirs += it }
        }
        runCatching {
            context.getExternalMediaDirs()
                .filterNotNull().forEach { appDirs += it }
        }
        for (appDir in appDirs) {
            // App-accessible on every box, no permission:
            // a pack copied here is always findable.
            add(appDir, "Storage", 3)
            val path = appDir.absolutePath
            for (marker in listOf("/Android/data/", "/Android/media/")) {
                val at = path.indexOf(marker)
                if (at > 0) {
                    val volumeRoot = File(path.substring(0, at))
                    val label = if (
                        primary != null &&
                        volumeRoot.absolutePath == primary.absolutePath
                    ) {
                        "Storage"
                    } else {
                        "USB"
                    }
                    volumeRoots += volumeRoot to label
                }
            }
        }
        for (mount in listOf(
            "/storage", "/mnt/media_rw", "/mnt/usb_storage",
            "/mnt/usb", "/mnt/sdcard", "/udisk", "/mnt/udisk"
        )) {
            runCatching {
                val dir = File(mount)
                if (mount == "/storage" || mount == "/mnt/media_rw") {
                    dir.listFiles()?.forEach { child ->
                        if (child.isDirectory &&
                            child.name != "self"
                        ) {
                            // emulated/0 is internal storage:
                            // its own root was the old scan's
                            // blind spot, so it is walked too.
                            val root = if (child.name == "emulated") {
                                File(child, "0")
                            } else {
                                child
                            }
                            val label = if (
                                primary != null &&
                                root.absolutePath ==
                                primary.absolutePath
                            ) {
                                "Storage"
                            } else {
                                "USB"
                            }
                            volumeRoots += root to label
                        }
                    }
                } else if (dir.isDirectory) {
                    volumeRoots += dir to "USB"
                }
            }
        }
        runCatching { add(File("/sdcard"), "Storage", 3) }
        // USB Downloads/Documents before whole roots, then
        // every volume root (internal included) shallow —
        // the priority folders above already went deep.
        for ((root, label) in volumeRoots) {
            if (label == "USB") {
                add(File(root, "Download"), "USB", 4)
                add(File(root, "Downloads"), "USB", 4)
                add(File(root, "Documents"), "USB", 4)
                add(File(root, "Send files to TV"), "USB", 4)
            }
        }
        for ((root, label) in volumeRoots) {
            add(root, label, 3)
        }
        primary?.let { add(it, "Storage", 3) }
        return roots.values.toList()
    }
}
