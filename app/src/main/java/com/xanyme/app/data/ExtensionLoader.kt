package com.xanyme.app.data

import android.content.Context
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.util.system.ChildFirstPathClassLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.lang.reflect.Modifier

// ============================================================
// Extension loader
// Owns: download/store/DexClassLoader loading of Aniyomi-style extension APKs inside private storage
// Must never break: extension contract compatibility, zero built-ins, installed sources preserved on upgrade
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

/**
 * The Aniyomi-style extension loader. Downloads a real extension APK
 * from a repo index, stores it INSIDE Xanyme's private storage (never
 * installed as a separate Android package — the Jio box has no
 * installer), loads it with DexClassLoader, and instantiates its
 * source classes. One loader, any extension — no per-source porting.
 *
 * How it works: the extension APK's classes link against Xanyme's own
 * host API (eu.kanade.tachiyomi.* / keiyoushi.*), loaded child-first
 * (the extension's own bundled classes win) exactly like Aniyomi, with
 * a parent-first retry if child-first loading hits a LinkageError.
 */
object ExtensionLoader {
    /** Our source packages. 1.22.45: NO built-ins ship
     *  in the app any more (owner: "remove our sources
     *  we have source APK") — these packages arrive via
     *  the sources pack / single-source file, or are
     *  already-extracted preserved copies. The list
     *  remains for twin ownership, the Ours mark and
     *  the preserved migration. Keep in step with
     *  SourcesScreen BUILTIN_PACKAGES. */
    internal val BUILTIN_EXTENSION_PACKAGES = setOf(
        "eu.kanade.tachiyomi.animeextension.all.animetadka",
        "eu.kanade.tachiyomi.animeextension.all.anihub",
        "eu.kanade.tachiyomi.animeextension.all.watchanimeworld",
        "eu.kanade.tachiyomi.animeextension.all.toonplay",
        "eu.kanade.tachiyomi.animeextension.all.animex",
        "eu.kanade.tachiyomi.animeextension.all.miruro",
        "eu.kanade.tachiyomi.animeextension.all.kickassanime",
        "eu.kanade.tachiyomi.animeextension.all.anistream"
    )

    /** Built-ins removed from the bundle (1.22.40:
     *  DesiDubAnime). A copy installed under an earlier
     *  proof build must never load again just because
     *  its package left the built-in list — it is
     *  quarantined here and uninstall-migrated on
     *  upgrade (MainActivity), plainly named in
     *  Diagnostics. The repo extension of the same name
     *  under its own package is a different extension
     *  and is not touched. */
    internal val REMOVED_EXTENSION_PACKAGES = setOf(
        "eu.kanade.tachiyomi.animeextension.all.desidubanime"
    )

    /** Built-ins removed where the repo copy shares
     *  OUR package (1.22.42: AniZone — duplicate of
     *  the Yuzono source, same all.anizone package,
     *  theirs 16.16/code 16, ours was 16.2/code 2;
     *  removal patch: our AnimePahe 16.11/code 11 and
     *  below, owner-ordered removal). A blanket
     *  package quarantine would block the repo copy
     *  the owner keeps, so only a copy at or below
     *  the value here is quarantined/migrated and
     *  refused at install; a repo copy above it
     *  installs and loads normally. The pack road
     *  refuses these packages at ANY version
     *  (SourcePackImport PACK_FORBIDDEN_PACKAGES). */
    internal val REMOVED_BUILTIN_COPIES = mapOf(
        "eu.kanade.tachiyomi.animeextension.all.anizone" to 2,
        "eu.kanade.tachiyomi.animeextension.all.animepahe" to 11
    )

    /** Pure cap test (removal contract): [code] is a
     *  removed copy of [pkg]. Code 0/unknown is never
     *  proof by itself. */
    internal fun isRemovedBuiltinCode(
        pkg: String,
        code: Int
    ): Boolean {
        val maxOurCode = REMOVED_BUILTIN_COPIES[pkg]
            ?: return false
        return code in 1..maxOurCode
    }

    /** Upgrade-migration test for one installed row
     *  of a capped package: the APK on disk is the
     *  truth when its code reads (a repo copy above
     *  the cap stays even if the row is stale); with
     *  no readable APK, a row code at/below the cap
     *  still migrates out (row/pick/health must not
     *  strand), and a code-less row that only our
     *  roads could have written (builtin/preserved/
     *  pack origin) migrates too. A code-less repo/
     *  file row is left alone — it may be the repo
     *  copy above the cap. */
    internal fun isRemovedBuiltinRow(
        pkg: String,
        rowVersionCode: Int,
        origin: String?,
        apkVersionCode: Int
    ): Boolean {
        val maxOurCode = REMOVED_BUILTIN_COPIES[pkg]
            ?: return false
        if (apkVersionCode > 0) {
            return apkVersionCode <= maxOurCode
        }
        if (rowVersionCode > 0) {
            return rowVersionCode <= maxOurCode
        }
        return origin == SourceOrigin.BUILTIN ||
            origin == SourceOrigin.PRESERVED ||
            origin == SourceOrigin.PACK
    }

    /** True when the installed APK for [pkg] is our
     *  removed built-in copy (see above). */
    internal fun isRemovedBuiltinCopy(
        context: android.content.Context,
        apkFile: java.io.File?,
        pkg: String
    ): Boolean {
        if (pkg !in REMOVED_BUILTIN_COPIES) return false
        val code = apkFile?.let { apkVersionCode(context, it) }
            ?: installedApkVersionCode(context, pkg)
        return isRemovedBuiltinCode(pkg, code)
    }

    /** No build carries built-ins any more (1.22.45):
     *  zero bundled sources, public-clean by
     *  construction, no strip mode. */
    internal fun isBuiltinPackage(pkg: String?): Boolean =
        false

    /** True when [pkg] is one of OUR source packages in
     *  any build (1.22.43): the same packages arrive via
     *  the bundled built-ins in proof builds and via the
     *  sources pack the viewer installs from a file in
     *  any build. Twin ownership and registry replacement
     *  key on this, never on the build flag alone. */
    internal fun isOurExtensionPackage(pkg: String?): Boolean =
        pkg != null && pkg in BUILTIN_EXTENSION_PACKAGES

    /** Public-build quarantine test (reviewer P1): a
     *  builtin-origin (or unknown-origin) copy of one of
     *  our packages never loads in a public build, while
     *  the same package the viewer installed from the
     *  pack, a file or a repo is their own source and
     *  loads. Twin suppression must use THIS test: a
     *  quarantined leftover must never also strand its
     *  repo twin (neither copy loading). */
    internal fun isQuarantinedBuiltin(
        pkg: String?,
        origin: String?
    ): Boolean =
        // Only an explicit legacy builtin-origin row
        // that migration has not converted yet
        // quarantines. Preserved/pack/file/repo copies
        // load; an unknown-origin extracted APK is a
        // preserved copy awaiting its healed row and
        // loads too (it must not strand its twin).
        pkg != null && pkg in BUILTIN_EXTENSION_PACKAGES &&
            origin == SourceOrigin.BUILTIN

    /** Signing certificates of the installed APK for
     *  [pkg] (empty when not installed/unreadable). */
    internal fun installedSignerDigests(
        context: Context,
        pkg: String
    ): Set<String> =
        apkFileFor(context, pkg)
            ?.takeIf { it.exists() }
            ?.let { apkSignerDigests(context, it) }
            ?: emptySet()

    data class InstalledExtension(
        val pkg: String,
        val name: String,
        val version: String,
        val apkFile: File,
        val sources: List<AnimeCatalogueSource>,
    )

    // Extension APK downloads resolve through the same
    // DNS-over-HTTPS resolver as everything else (1.1.4).
    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .apply {
                runCatching { eu.kanade.tachiyomi.network.NetworkHelper.get().dns }
                    .getOrNull()?.let { dns(it) }
            }
            .build()
    }

    private fun extensionsDir(context: Context): File =
        File(context.filesDir, "extensions").apply { mkdirs() }

    private fun optimizedDir(context: Context): File =
        File(context.filesDir, "extensions-opt").apply { mkdirs() }

    // ---- Supply-chain hardening (2026-12-11 review) ----
    // Extension APKs are executable code loaded into this process,
    // so everything a repo index hands us is treated as untrusted:
    // the package name must be a syntactically valid Android
    // package name (it becomes a filename — no path separators,
    // no ".."), the download must be HTTPS end to end (no http://
    // URL, no redirect down to http), the file is size-capped, and
    // the downloaded APK's own manifest package must match the
    // index's pkg BEFORE it replaces any installed APK or is
    // loaded. (Signature pinning is not possible: repo indexes
    // publish no checksums or signing certificates.)

    /** Android package-name syntax: dot-separated segments, each
     *  starting with a letter. */
    private val PACKAGE_NAME_REGEX =
        Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    /** Generous cap — real extensions are a few MB. */
    private const val MAX_APK_BYTES = 50L * 1024 * 1024

    fun isValidPackageName(pkg: String): Boolean =
        pkg.length in 3..255 && PACKAGE_NAME_REGEX.matches(pkg)

    /** The APK file for [pkg], or null when [pkg] is not a valid
     *  package name or the resolved path would escape the
     *  extensions directory. */
    private fun apkFileFor(context: Context, pkg: String): File? {
        if (!isValidPackageName(pkg)) return null
        val dir = extensionsDir(context)
        val file = File(dir, "$pkg.apk")
        val dirPath = dir.canonicalPath + File.separator
        return if (file.canonicalPath.startsWith(dirPath)) file else null
    }

    /** The manifest package name of an APK file, null if unreadable. */
    private fun apkPackageName(context: Context, apkFile: File): String? =
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager
                .getPackageArchiveInfo(apkFile.absolutePath, 0)?.packageName
        }.getOrNull()

    /** Download an extension APK from [apkUrl] into private storage. */
    suspend fun downloadApk(context: Context, pkg: String, apkUrl: String): File =
        withContext(Dispatchers.IO) {
            val file = apkFileFor(context, pkg)
                ?: throw java.io.IOException("Invalid extension package name: $pkg")
            val url = apkUrl.toHttpUrlOrNull()
                ?: throw java.io.IOException("Invalid extension download URL")
            if (!url.isHttps) {
                throw java.io.IOException("Refusing non-HTTPS extension download")
            }
            // Download to a temp file first: the installed APK is
            // only replaced after the new file passes the size cap
            // and its manifest package matches the index.
            val tmp = File(
                file.parentFile,
                "$pkg.apk.${System.nanoTime()}.tmp"
            )
            try {
                val req = Request.Builder().url(url).build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        throw java.io.IOException("HTTP ${res.code} downloading extension")
                    }
                    // OkHttp follows redirects; the final hop must
                    // still be HTTPS (no downgrade to http).
                    if (!res.request.url.isHttps) {
                        throw java.io.IOException("Refusing non-HTTPS extension download")
                    }
                    val body = res.body
                        ?: throw java.io.IOException("Empty body downloading extension")
                    if (body.contentLength() > MAX_APK_BYTES) {
                        throw java.io.IOException("Extension APK too large")
                    }
                    tmp.outputStream().use { out ->
                        val input = body.byteStream()
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_APK_BYTES) {
                                throw java.io.IOException("Extension APK too large")
                            }
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                }
                verifyAndReplace(context, pkg, tmp, file)
            } catch (t: Throwable) {
                runCatching { tmp.setWritable(true); tmp.delete() }
                throw t
            }
        }

    /** Shared install tail for downloaded AND bundled APKs: the
     *  staged file's manifest package must match the index before
     *  it replaces any installed APK, then it lands read-only in
     *  private storage exactly as a download does. */
    private fun verifyAndReplace(
        context: Context,
        pkg: String,
        tmp: File,
        file: File
    ): File {
        // Removed-copy refusal at the shared install
        // choke point: a capped package at/below its
        // cap (our removed copy, or a repo copy that
        // old) never lands, whichever road staged it;
        // above the cap the repo copy installs.
        if (pkg in REMOVED_EXTENSION_PACKAGES ||
            isRemovedBuiltinCopy(context, tmp, pkg)
        ) {
            throw java.io.IOException(
                "This source was removed from Xanyme " +
                    "and can no longer be installed."
            )
        }
        val manifestPkg = apkPackageName(context, tmp)
        if (manifestPkg != pkg) {
            throw java.io.IOException(
                "Extension package mismatch (index says $pkg, APK says ${manifestPkg ?: "unreadable"})"
            )
        }
        if (file.exists()) {
            // Signer continuity (1.22.34): an update signed
            // by a DIFFERENT key than the installed APK is
            // refused — a repo/index compromise must not
            // silently swap in code from another signer.
            // First install has nothing to compare (TOFU,
            // named plainly).
            val oldSigners = apkSignerDigests(context, file)
            val newSigners = apkSignerDigests(context, tmp)
            if (oldSigners.isNotEmpty() &&
                newSigners.isNotEmpty() &&
                oldSigners != newSigners
            ) {
                throw java.io.IOException(
                    "Extension update refused: signing " +
                        "key changed for $pkg. Uninstall " +
                        "it first if you trust the new one."
                )
            }
            // Stage-load rollback (1.22.34): the staged
            // update must actually produce sources BEFORE
            // it replaces the working APK; a broken update
            // leaves the old version installed and playing.
            val staged = try {
                loadApk(context, tmp)
            } catch (t: Throwable) {
                throw java.io.IOException(
                    "Extension update didn't load, " +
                        "keeping the working version: " +
                        t.userReason(), t
                )
            }
            if (staged.isEmpty()) {
                throw java.io.IOException(
                    "Extension update produced no sources, " +
                        "keeping the working version."
                )
            }
        }
        // Verified — now replace. A previously loaded APK is
        // read-only (see loadApk); make it writable again
        // before overwriting it.
        if (file.exists()) file.setWritable(true)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
        file.setReadOnly()
        return file
    }

    /** SHA-256 digests of an APK's signing certificates
     *  (empty when unreadable — caller treats that as
     *  no evidence, never as a match). */
    internal fun apkSignerDigests(
        context: Context,
        apkFile: File
    ): Set<String> = runCatching {
        val pm = context.packageManager
        val certs: List<ByteArray> =
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                @Suppress("DEPRECATION")
                val info = pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    android.content.pm.PackageManager
                        .GET_SIGNING_CERTIFICATES
                )
                info?.signingInfo?.apkContentsSigners
                    ?.map { it.toByteArray() }.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    android.content.pm.PackageManager
                        .GET_SIGNATURES
                )
                @Suppress("DEPRECATION")
                info?.signatures?.map { it.toByteArray() }
                    .orEmpty()
            }
        certs.map { bytes ->
            java.security.MessageDigest
                .getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }.getOrDefault(emptySet())

    /** Legacy asset scheme of the removed built-in
     *  repo. Kept only so a stale row/catalogue entry
     *  naming it is refused plainly instead of being
     *  fetched; no bundled APKs exist in the app. */
    const val ASSET_APK_PREFIX = "asset://"

    /**
     * Install one extension APK from wherever its row points:
     * a bundled asset (built-in repo — no hosting, no link, works
     * offline and on a box that cannot sideload) or an HTTPS
     * download, through the same staging, size cap, manifest
     * check and private-storage landing either way.
     */
    suspend fun obtainApk(
        context: Context,
        pkg: String,
        apkUrl: String
    ): File {
        // Removed built-in (1.22.40): a stale catalogue
        // row can never reinstall it.
        if (pkg in REMOVED_EXTENSION_PACKAGES ||
            (pkg in REMOVED_BUILTIN_COPIES &&
                apkUrl.startsWith(ASSET_APK_PREFIX))
        ) {
            throw java.io.IOException(
                "This source was removed from Xanyme " +
                    "and can no longer be installed."
            )
        }
        // Patch 3 twins: install is ALWAYS allowed
        // beside a same-name copy under another
        // package. The package-tail block that refused
        // the repo copy while ours was installed is
        // deleted; the registry keeps one ACTIVE copy
        // per source id and Manage offers the plain
        // labelled switch (TwinSwitch).
        if (apkUrl.startsWith(ASSET_APK_PREFIX)) {
            throw java.io.IOException(
                "Built-in sources are no longer included " +
                    "in Xanyme. Install our sources pack " +
                    "from Manage sources, Add source " +
                    "from files."
            )
        }
        return downloadApk(context, pkg, apkUrl)
    }

    /**
     * Install one extension APK from a staged local file
     * (1.22.43, Add source from files): the sources-pack
     * and single-plugin roads land here, through the same
     * [verifyAndReplace] choke point as downloads and
     * bundled built-ins — manifest package match, signer
     * continuity on update, stage-load rollback. The
     * staged file is copied, never consumed, so the
     * caller's staging cleanup stays its own.
     */
    fun installFromFile(
        context: Context,
        pkg: String,
        staged: File,
        origin: String
    ): File {
        if (pkg in REMOVED_EXTENSION_PACKAGES ||
            isRemovedBuiltinCopy(context, staged, pkg)
        ) {
            throw java.io.IOException(
                "This source was removed from Xanyme " +
                    "and can no longer be installed."
            )
        }
        // Patch 3 twins: a file copy beside a same-name
        // installed copy installs too — no package-tail
        // block. One ACTIVE copy per source id is the
        // registry's job, with a labelled switch.
        // Single-plugin identity (reviewer P1): a file
        // reusing one of OUR packages must carry our
        // pinned signer, or it would take the twin slot
        // and registry ownership of a source it is not.
        if (origin == SourceOrigin.FILE &&
            pkg in BUILTIN_EXTENSION_PACKAGES &&
            apkSignerDigests(context, staged) !=
            setOf(SourcePackImport.PACK_SIGNER_SHA256)
        ) {
            throw java.io.IOException(
                "This file uses our source's package name " +
                    "but was not signed with our key, so it " +
                    "can't be installed. Use our sources pack."
            )
        }
        val file = apkFileFor(context, pkg)
            ?: throw java.io.IOException("Invalid extension package name: $pkg")
        if (!staged.isFile || staged.length() > MAX_APK_BYTES) {
            throw java.io.IOException("Extension APK too large")
        }
        val tmp = File(
            file.parentFile,
            "$pkg.apk.${System.nanoTime()}.tmp"
        )
        try {
            staged.inputStream().use { input ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_APK_BYTES) {
                            throw java.io.IOException("Extension APK too large")
                        }
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
            return verifyAndReplace(context, pkg, tmp, file)
        } catch (t: Throwable) {
            runCatching { tmp.setWritable(true); tmp.delete() }
            throw t
        }
    }

    /**
     * The extension's declared entry class, from its manifest
     * meta-data `tachiyomi.animeextension.class` (package-relative,
     * e.g. ".ExtensionGenerated" or ".Oneshows"). This is the real
     * Aniyomi loading contract: the entry class either IS the source
     * or is a factory whose createSources() returns the sources.
     */
    private fun entryClassName(context: Context, apkFile: File): String? = runCatching {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val info = pm.getPackageArchiveInfo(apkFile.absolutePath, android.content.pm.PackageManager.GET_META_DATA)
        val appInfo = info?.applicationInfo ?: return null
        appInfo.sourceDir = apkFile.absolutePath
        appInfo.publicSourceDir = apkFile.absolutePath
        val meta = appInfo.metaData ?: return null
        val raw = meta.getString("tachiyomi.animeextension.class") ?: return null
        val pkg = info.packageName ?: return null
        if (raw.startsWith(".")) pkg + raw else raw
    }.getOrNull()

    /** Collect sources from an instantiated entry class. */
    private fun collectFromEntry(instance: Any, out: MutableList<AnimeCatalogueSource>) {
        if (instance is AnimeCatalogueSource) {
            out += instance
            return
        }
        // Factory shape: a no-arg createSources() returning sources.
        val method = runCatching {
            instance.javaClass.methods.firstOrNull { it.name == "createSources" && it.parameterCount == 0 }
        }.getOrNull() ?: return
        val produced = runCatching { method.invoke(instance) }.getOrNull() ?: return
        (produced as? Iterable<*>)?.forEach { item ->
            if (item is AnimeCatalogueSource) out += item
        }
    }

    /**
     * Load an extension APK and instantiate its sources. Primary road:
     * the manifest-declared entry class. Fallback: scan the DEX for
     * concrete AnimeHttpSource subclasses (older extension shapes).
     * Returns the sources (usually one per APK, sometimes more).
     *
     * The APK is made read-only before loading (Android 14+ refuses to
     * load writable dex files). Classes load child-first via
     * [ChildFirstPathClassLoader] so the extension's bundled library
     * classes win over the host's; if that hits a [LinkageError], the
     * whole load is retried with the old parent-first [DexClassLoader].
     */
    fun loadApk(context: Context, apkFile: File): List<AnimeCatalogueSource> {
        runCatching {
            if (apkFile.canWrite()) apkFile.setReadOnly()
        }
        val childFirst = ChildFirstPathClassLoader(
            apkFile.absolutePath,
            null,
            ExtensionLoader::class.java.classLoader,
        )
        return try {
            loadWithLoader(context, apkFile, childFirst)
        } catch (e: LinkageError) {
            val parentFirst = DexClassLoader(
                apkFile.absolutePath,
                optimizedDir(context).absolutePath,
                null,
                ExtensionLoader::class.java.classLoader,
            )
            loadWithLoader(context, apkFile, parentFirst)
        }
    }

    private fun loadWithLoader(
        context: Context,
        apkFile: File,
        loader: ClassLoader,
    ): List<AnimeCatalogueSource> {
        val sources = mutableListOf<AnimeCatalogueSource>()

        // Primary: the declared entry class. A LinkageError here must
        // reach loadApk so it can retry with the other classloader.
        val entry = entryClassName(context, apkFile)
        if (entry != null) {
            val instance = try {
                val clazz = loader.loadClass(entry)
                clazz.getDeclaredConstructor().newInstance()
            } catch (e: LinkageError) {
                throw e
            } catch (e: Throwable) {
                null
            }
            if (instance != null) collectFromEntry(instance, sources)
        }

        // Fallback: DEX scan for source classes.
        if (sources.isEmpty()) {
            val dex = DexFile(apkFile)
            try {
                val entries = dex.entries()
                while (entries.hasMoreElements()) {
                    val className = entries.nextElement()
                    if (className.startsWith("android.") || className.startsWith("androidx.") ||
                        className.startsWith("kotlin.") || className.startsWith("java.") ||
                        className.contains('$')
                    ) continue
                    val clazz = runCatching { loader.loadClass(className) }.getOrNull() ?: continue
                    if (Modifier.isAbstract(clazz.modifiers) || Modifier.isInterface(clazz.modifiers)) continue
                    if (!AnimeHttpSource::class.java.isAssignableFrom(clazz)) continue
                    val instance = runCatching {
                        clazz.getDeclaredConstructor().newInstance() as AnimeCatalogueSource
                    }.getOrNull() ?: continue
                    sources += instance
                }
            } finally {
                runCatching { dex.close() }
            }
        }
        return sources.distinctBy { it.id }
    }

    /**
     * Load every APK already in private storage (on app start).
     * Successes come back as [InstalledExtension]s; every failure —
     * a thrown load or an APK that produced no sources — is recorded
     * in [LoadedExtensions.loadErrors] with its real reason instead of
     * being silently dropped.
     */
    fun loadAllInstalled(
        context: Context,
        originsByPkg: Map<String, String> = emptyMap()
    ): List<InstalledExtension> {
        val dir = extensionsDir(context)
        if (!dir.exists()) return emptyList()
        val apkFiles = dir.listFiles { f ->
            f.name.endsWith(".apk")
        }.orEmpty()
        // Deterministic order: our packages first, then
        // by package — with no saved twin choice the
        // copy that used to win (ours) stays the ACTIVE
        // one by registration order, never by filesystem
        // listing order. Both twins LOAD (Patch 3).
        val ordered = apkFiles.sortedWith(
            compareBy(
                { it.nameWithoutExtension !in
                    BUILTIN_EXTENSION_PACKAGES },
                { it.nameWithoutExtension }
            )
        )
        return ordered.mapNotNull { apk ->
            val pkg = apk.nameWithoutExtension
            if (!isValidPackageName(pkg)) return@mapNotNull null
            // Removed built-in quarantine (1.22.40): an
            // earlier proof build's DesiDubAnime APK in
            // private storage never loads again; the
            // upgrade migration deletes it and its row.
            if (pkg in REMOVED_EXTENSION_PACKAGES ||
                isRemovedBuiltinCopy(context, apk, pkg)
            ) {
                LoadedExtensions.recordLoadError(
                    pkg,
                    "Removed in this version",
                    "This built-in source was removed " +
                        "from Xanyme and no longer loads. " +
                        "It is uninstalled automatically " +
                        "on upgrade."
                )
                return@mapNotNull null
            }
            // Public-build quarantine FIRST (reviewer
            // P1): a quarantined builtin leftover must
            // not suppress its repo twin below, or
            // neither copy loads in a public build.
            // Only origin=builtin (or unknown origin) is
            // quarantined; pack/file/repo copies the
            // viewer chose load in any build.
            if (isQuarantinedBuiltin(pkg, originsByPkg[pkg])) {
                LoadedExtensions.recordLoadError(
                    pkg,
                    "Source needs its update to finish",
                    "Legacy built-in row awaiting migration."
                )
                return@mapNotNull null
            }
            val sources = try {
                loadApk(context, apk)
            } catch (t: Throwable) {
                // Plain words for the screens, FULL chain kept
                // alongside (1.3.0, C6): the startup caller
                // persists both to Diagnostics — until now the
                // chain was dropped here and a startup load
                // failure could never be reported exactly.
                LoadedExtensions.recordLoadError(pkg, t.userReason(), t.fullReason())
                return@mapNotNull null
            }
            if (sources.isEmpty()) {
                LoadedExtensions.recordLoadError(
                    pkg, "Loaded but produced no sources",
                    "The extension APK loaded and its entry class ran, but it produced no sources."
                )
                return@mapNotNull null
            }
            LoadedExtensions.clearLoadError(pkg)
            InstalledExtension(
                pkg = pkg,
                name = sources.joinToString(", ") { it.name },
                version = "",
                apkFile = apk,
                sources = sources,
            )
        }
    }

    /** Delete an installed extension APK (and its optimized dex). */
    fun uninstall(context: Context, pkg: String): Boolean {
        val apk = apkFileFor(context, pkg) ?: return false
        // A loaded APK is read-only (see loadApk); make it writable
        // again so the delete cannot be refused on that account.
        if (apk.exists()) runCatching { apk.setWritable(true) }
        val deleted = apk.delete()
        // Clear optimized dex for this apk
        optimizedDir(context).listFiles()?.forEach { f ->
            if (f.name.contains(pkg)) f.delete()
        }
        return deleted
    }

    /**
     * The extension APK's own manifest versionCode, read from the
     * file itself (0 when unreadable). In these repos it equals the
     * repo index's `code` for the extension — verified against a real
     * APK — which is what makes numeric update comparison possible.
     */
    fun apkVersionCode(context: Context, apkFile: File): Int {
        if (!apkFile.exists()) return 0
        return runCatching {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
                ?: return@runCatching 0
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
        }.getOrDefault(0)
    }

    /** The versionCode of the APK currently installed for [pkg]
     *  (0 when nothing is installed or it can't be read). */
    fun installedApkVersionCode(context: Context, pkg: String): Int =
        apkFileFor(context, pkg)?.let { apkVersionCode(context, it) } ?: 0

    fun isInstalled(context: Context, pkg: String): Boolean =
        apkFileFor(context, pkg)?.exists() == true

    /**
     * The extension APK's own icon (1.1.9) — what Aniyomi shows
     * beside a source on its Sources page. Read from the archive's
     * manifest the same way the entry class is; null when the APK
     * or its icon can't be read (callers fall back to a letter
     * tile, never a broken image).
     */
    fun sourceIcon(context: Context, pkg: String): android.graphics.drawable.Drawable? = runCatching {
        val apk = apkFileFor(context, pkg) ?: return null
        if (!apk.exists()) return null
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val info = pm.getPackageArchiveInfo(apk.absolutePath, 0) ?: return null
        val appInfo = info.applicationInfo ?: return null
        appInfo.sourceDir = apk.absolutePath
        appInfo.publicSourceDir = apk.absolutePath
        appInfo.loadIcon(pm)
    }.getOrNull()
}
