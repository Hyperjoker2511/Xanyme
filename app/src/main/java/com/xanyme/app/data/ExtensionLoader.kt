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
        "eu.kanade.tachiyomi.animeextension.all.kickassanime"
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

/**
 * In-memory registry of loaded extension sources
 * (Patch 3 twins). Identity is origin + package +
 * name + language ([loadedIdentityKey]); the bare
 * source id is NOT identity — twins under different
 * packages (our pack KickAssAnime all.* beside
 * Yuzono en.*, Salman Miruro.tv beside ours, a
 * Seanime provider beside an APK copy) routinely
 * share it, because the id hashes name+language.
 *
 * Both twins LOAD and stay registered. Exactly one
 * copy per source id is ACTIVE: [all], [enabled],
 * [byId] and [pkgOf] speak for the active copy, so
 * every id-keyed road downstream (player, Details,
 * picks, browse) keeps working unchanged and never
 * binds to the wrong twin. The inactive copy is
 * visible in Manage as its own labelled card with a
 * plain "Use this copy" switch ([TwinSwitch]);
 * installing it is never blocked.
 *
 * Default active = first registered (load order is
 * our packages first, then package order — the copy
 * that won before Patch 3 keeps winning until the
 * viewer chooses). An explicit choice persists and
 * wins over registration order. If the active copy
 * is disabled or its repo is switched off, the
 * visible twin becomes active (settings parked /
 * restored by [TwinSwitch] reconciliation in
 * [applyEnabledStates]); turning it back on returns
 * to the viewer's chosen copy.
 */
object LoadedExtensions {

    /** One registered source copy. */
    data class Entry(
        val source: AnimeCatalogueSource,
        val pkg: String?,
        val identity: String,
        var active: Boolean
    )

    private val entries = mutableListOf<Entry>()

    // Viewer's explicit active-twin choices (identity
    // keys), persisted in "twin_active_choices".
    private val savedChoices = mutableSetOf<String>()
    private var appContext: Context? = null

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private fun bumpRevision() {
        _revision.value += 1
    }

    private val _loadErrors =
        MutableStateFlow<Map<String, String>>(emptyMap())

    /** Per-package load failures (package name → plain
     *  reason), so a source that failed to load says
     *  why instead of just vanishing. */
    val loadErrors: StateFlow<Map<String, String>> =
        _loadErrors.asStateFlow()

    private val _loadErrorDetails =
        MutableStateFlow<Map<String, String>>(emptyMap())
    val loadErrorDetails: StateFlow<Map<String, String>> =
        _loadErrorDetails.asStateFlow()

    fun recordLoadError(
        pkg: String,
        reason: String,
        detail: String? = null
    ) {
        _loadErrors.update { it + (pkg to reason) }
        if (detail != null) {
            _loadErrorDetails.update { it + (pkg to detail) }
        }
    }

    fun loadErrorDetail(pkg: String): String? =
        _loadErrorDetails.value[pkg]

    fun clearLoadError(pkg: String) {
        _loadErrors.update { it - pkg }
        _loadErrorDetails.update { it - pkg }
    }

    /** Load persisted twin choices. Called at startup
     *  before registration and from every
     *  [applyEnabledStates] with a context, so a
     *  choice made in any screen is honoured. */
    @Synchronized
    fun initTwinChoices(context: Context) {
        appContext = context.applicationContext
        val stored = context.applicationContext
            .getSharedPreferences(
                "twin_active_choices", Context.MODE_PRIVATE
            )
            .getStringSet("identities", emptySet())
            .orEmpty()
        savedChoices.clear()
        savedChoices += stored
    }

    @Synchronized
    internal fun persistTwinChoices() {
        val context = appContext ?: return
        context.getSharedPreferences(
            "twin_active_choices", Context.MODE_PRIVATE
        ).edit()
            .putStringSet("identities", savedChoices.toSet())
            .apply()
    }

    @Synchronized
    fun register(
        list: List<AnimeCatalogueSource>,
        pkg: String? = null
    ) {
        for (s in list) {
            val identity = loadedIdentityKey(
                pkg, s.name, s.lang, s.id
            )
            val existing = entries.firstOrNull {
                identityKeysMatch(it.identity, identity) &&
                    it.source.id == s.id
            }
            if (existing != null) {
                // Same identity re-registering (update /
                // reinstall of the same copy): replace
                // the instance, keep its active state.
                val at = entries.indexOf(existing)
                entries[at] = existing.copy(
                    source = s,
                    pkg = pkg ?: existing.pkg,
                    identity = identity
                )
                continue
            }
            val group = entries.filter { it.source.id == s.id }
            val active = when {
                group.none { it.active } -> true
                identity in savedChoices -> {
                    group.forEach { it.active = false }
                    true
                }
                else -> false
            }
            entries += Entry(s, pkg, identity, active)
        }
        // A newly registered copy can be the saved
        // choice yet disabled/repo-hidden, or the
        // incumbent active copy can be hidden while
        // this one is visible: reconcile now, not
        // only at the next applyEnabledStates, or
        // no copy is enabled in between (reviewer
        // P1).
        reconcileAfterRegistryChange()
        bumpRevision()
    }

    /**
     * Remove registered instances. Only the exact
     * registered instance unregisters — a twin never
     * evicts the other copy. Removing the ACTIVE copy
     * promotes the next registered twin for that id
     * (uninstalling ours lets the repo copy load at
     * once, no restart), unless [promoteTwin] is
     * false (update roads unregister-then-register
     * the same identity and must not hand active to
     * the twin in between). Returns promoted
     * identities by source id for settings restore.
     */
    @Synchronized
    fun unregister(
        pkgSources: List<AnimeCatalogueSource>,
        promoteTwin: Boolean = true
    ): Map<Long, String> {
        val promoted = mutableMapOf<Long, String>()
        for (s in pkgSources) {
            val entry = entries.firstOrNull {
                it.source === s
            } ?: continue
            val wasActive = entry.active
            entries.remove(entry)
            if (wasActive && promoteTwin) {
                val next = entries.firstOrNull {
                    it.source.id == s.id
                }
                if (next != null) {
                    next.active = true
                    promoted[s.id] = next.identity
                }
            }
        }
        if (promoteTwin) {
            // Promotion must land on a VISIBLE copy:
            // promoting a disabled/repo-hidden twin
            // left no enabled copy (reviewer P1).
            // Update roads (promoteTwin=false) skip
            // this so active never hands over mid-
            // update.
            val before = entries
                .filter { it.active }
                .associate { it.source.id to it.identity }
            reconcileAfterRegistryChange()
            for (entry in entries) {
                if (entry.active &&
                    before[entry.source.id] !=
                    entry.identity
                ) {
                    promoted[entry.source.id] =
                        entry.identity
                }
            }
        }
        bumpRevision()
        return promoted
    }

    // Enabled/Disabled + repo-off hiding, keyed by
    // IDENTITY (Patch 3): disabling or repo-hiding
    // one twin never hides the other.
    private val disabledIdentities = mutableSetOf<String>()
    private val repoHiddenIdentities = mutableSetOf<String>()
    private var disabledRows: List<InstalledSource> =
        emptyList()
    private var repoHiddenRows: List<InstalledSource> =
        emptyList()
    private var allRows: List<InstalledSource> = emptyList()

    private fun hiddenBy(
        entry: Entry,
        rows: List<InstalledSource>
    ): Boolean = RepoSettings.isHiddenByRows(
        entry.pkg, entry.source.name, rows, allRows,
        entry.source.lang
    )

    private fun isHidden(entry: Entry): Boolean =
        entry.identity in disabledIdentities ||
            entry.identity in repoHiddenIdentities

    /**
     * Re-evaluate which copy of each id is active
     * after visibility/choice changes. Preferred =
     * viewer's saved choice when visible, else first
     * visible copy, else saved choice / first copy.
     * Returns (sourceId, oldIdentity, newIdentity)
     * changes so the caller can park/restore the
     * per-copy settings file. Pure registry state;
     * no I/O here.
     */
    @Synchronized
    internal fun reconcileActive():
        List<Triple<Long, String, String>> {
        val changes =
            mutableListOf<Triple<Long, String, String>>()
        for ((id, group) in entries.groupBy {
            it.source.id
        }) {
            if (group.size < 2) {
                group.firstOrNull()?.active = true
                continue
            }
            val chosen = group.firstOrNull {
                it.identity in savedChoices
            }
            val preferred = when {
                chosen != null && !isHidden(chosen) ->
                    chosen
                else -> group.firstOrNull { !isHidden(it) }
                    ?: chosen ?: group.first()
            }
            val current = group.firstOrNull { it.active }
            if (current !== preferred) {
                group.forEach { it.active = it === preferred }
                if (current != null) {
                    changes += Triple(
                        id, current.identity,
                        preferred.identity
                    )
                }
            }
        }
        if (changes.isNotEmpty()) bumpRevision()
        return changes
    }

    /** Reconcile active twins after register/
     *  unregister, using the last known DB rows to
     *  judge the new copy's visibility too (its
     *  identity was absent when the hidden sets
     *  were computed). Settings park/restore and
     *  breaker swap ride along when a context is
     *  known. Caller holds the registry lock. */
    private fun reconcileAfterRegistryChange() {
        disabledIdentities.clear()
        repoHiddenIdentities.clear()
        for (entry in entries) {
            if (hiddenBy(entry, disabledRows)) {
                disabledIdentities += entry.identity
            }
            if (hiddenBy(entry, repoHiddenRows)) {
                repoHiddenIdentities += entry.identity
            }
        }
        val changes = reconcileActive()
        val context = appContext ?: return
        for ((id, oldIdentity, newIdentity) in changes) {
            TwinSwitch.parkAndRestoreSettings(
                context, id, oldIdentity, newIdentity
            )
            SourceRateGate.swapGate(
                id, oldIdentity, newIdentity
            )
        }
        if (changes.isNotEmpty()) {
            SourceHealth.republish()
            SourceTestStore.republish()
            SourceDomain.refreshGlobalRewrites()
        }
    }

    /** Recompute disabled/repo-hidden identity sets
     *  from the DB rows and reconcile the active twin
     *  per id (settings park/restore included). */
    @Synchronized
    fun applyEnabledStates(
        rows: List<InstalledSource>,
        context: Context
    ) {
        initTwinChoices(context)
        allRows = rows
        disabledRows = rows.filter { !it.enabled }
        repoHiddenRows = rows.filter {
            !RepoSettings.isRowVisible(context, it)
        }
        disabledIdentities.clear()
        repoHiddenIdentities.clear()
        for (entry in entries) {
            if (hiddenBy(entry, disabledRows)) {
                disabledIdentities += entry.identity
            }
            if (hiddenBy(entry, repoHiddenRows)) {
                repoHiddenIdentities += entry.identity
            }
        }
        val changes = reconcileActive()
        for ((id, oldIdentity, newIdentity) in changes) {
            TwinSwitch.parkAndRestoreSettings(
                context, id, oldIdentity, newIdentity
            )
            SourceRateGate.swapGate(
                id, oldIdentity, newIdentity
            )
        }
        // Always republish/refresh (Patch 3): at
        // startup the domain table is computed before
        // registration, so an inactive twin could
        // claim hosts until the first switch. The
        // active-copy view is the truth from here.
        SourceHealth.republish()
        SourceTestStore.republish()
        SourceDomain.refreshGlobalRewrites()
        bumpRevision()
    }

    @Synchronized
    fun isRepoHidden(source: AnimeCatalogueSource): Boolean =
        entryOf(source)?.let {
            it.identity in repoHiddenIdentities
        } ?: false

    /** Enabled = the ACTIVE copy and not switched
     *  off / repo-hidden. An inactive twin is never
     *  enabled: it does not match, resolve, play or
     *  self-test until the viewer switches to it. */
    @Synchronized
    fun isEnabled(source: AnimeCatalogueSource): Boolean {
        val entry = entryOf(source) ?: return false
        return entry.active && !isHidden(entry)
    }

    @Synchronized
    fun enabled(): List<AnimeCatalogueSource> =
        entries.filter { it.active && !isHidden(it) }
            .map { it.source }

    /** The registered entry for this exact instance. */
    @Synchronized
    fun entryOf(source: AnimeCatalogueSource): Entry? =
        entries.firstOrNull { it.source === source }

    /** Identity of this exact instance, if registered. */
    @Synchronized
    fun identityOf(source: AnimeCatalogueSource): String? =
        entryOf(source)?.identity

    /** Package of this exact instance (twin-safe). */
    @Synchronized
    fun pkgOfSource(source: AnimeCatalogueSource): String? =
        entryOf(source)?.pkg

    /** Is this exact instance the active copy? */
    @Synchronized
    fun isActive(source: AnimeCatalogueSource): Boolean =
        entryOf(source)?.active == true

    /** Every registered copy, active and inactive
     *  twins alike (Manage binding). */
    @Synchronized
    fun allRegistered(): List<Entry> = entries.toList()

    /** Registered identities for one source id. */
    @Synchronized
    fun identitiesForId(sourceId: Long): List<String> =
        entries.filter { it.source.id == sourceId }
            .map { it.identity }

    /** Active identity for one source id, if any. */
    @Synchronized
    fun activeIdentityForId(sourceId: Long): String? =
        entries.firstOrNull {
            it.source.id == sourceId && it.active
        }?.identity

    /** True when this id is twin-ambiguous: more
     *  than one registered identity shares it, so a
     *  legacy id-keyed record must not be inherited
     *  by either copy. */
    @Synchronized
    fun isTwinAmbiguous(sourceId: Long): Boolean =
        identitiesForId(sourceId).distinct().size > 1

    /** Package of the ACTIVE copy for [sourceId]. */
    @Synchronized
    fun pkgOf(sourceId: Long): String? =
        entries.firstOrNull {
            it.source.id == sourceId && it.active
        }?.pkg

    /** Every registered source of one package,
     *  inactive twins included (uninstall/update
     *  must reach them; Manage binds its row). */
    @Synchronized
    fun sourcesOfPkg(
        pkg: String
    ): List<AnimeCatalogueSource> =
        entries.filter { it.pkg == pkg }.map { it.source }

    /** Entries of one package. */
    @Synchronized
    fun entriesOfPkg(pkg: String): List<Entry> =
        entries.filter { it.pkg == pkg }

    /** ACTIVE copies only — the list every consumption
     *  road (Details, player, search, Installed page)
     *  reads. One entry per source id. */
    @Synchronized
    fun all(): List<AnimeCatalogueSource> =
        entries.filter { it.active }.map { it.source }

    /** The active copy for [id], if loaded. */
    @Synchronized
    fun byId(id: Long): AnimeCatalogueSource? =
        entries.firstOrNull {
            it.source.id == id && it.active
        }?.source

    /** Name lookup is a fallback ONLY when unique
     *  among registered copies (Patch 3): with twins
     *  present a bare name decides nothing. */
    @Synchronized
    fun byName(name: String): AnimeCatalogueSource? =
        entries.filter {
            it.source.name.equals(name, ignoreCase = true)
        }.singleOrNull()?.source

    /** Explicit viewer switch to [identity]: make it
     *  the active copy of its id and remember the
     *  choice. Settings park/restore is
     *  [TwinSwitch.switchTo]'s job; this flips
     *  registry state only. Returns the previous
     *  active identity, or null when already active /
     *  unknown. */
    @Synchronized
    internal fun activateIdentity(
        identity: String
    ): String? {
        val target = entries.firstOrNull {
            identityKeysMatch(it.identity, identity)
        } ?: return null
        if (target.active) return null
        val previous = entries.firstOrNull {
            it.source.id == target.source.id && it.active
        }
        entries.filter { it.source.id == target.source.id }
            .forEach { it.active = it === target }
        savedChoices.removeAll { saved ->
            entries.any {
                it.source.id == target.source.id &&
                    identityKeysMatch(it.identity, saved)
            }
        }
        savedChoices += target.identity
        persistTwinChoices()
        bumpRevision()
        return previous?.identity
    }

    /** Forget a saved choice (uninstall). */
    @Synchronized
    internal fun forgetChoice(identity: String) {
        if (savedChoices.removeAll {
                identityKeysMatch(it, identity)
            }
        ) {
            persistTwinChoices()
        }
    }

    /** Record [identity] as the chosen copy without
     *  flipping (promotion after uninstall). */
    @Synchronized
    internal fun rememberChoice(identity: String) {
        val entry = entries.firstOrNull {
            identityKeysMatch(it.identity, identity)
        }
        if (entry != null) {
            savedChoices.removeAll { saved ->
                entries.any {
                    it.source.id == entry.source.id &&
                        identityKeysMatch(it.identity, saved)
                }
            }
        }
        savedChoices += identity
        persistTwinChoices()
    }

    @Synchronized
    fun clear() {
        entries.clear()
        disabledIdentities.clear()
        repoHiddenIdentities.clear()
        disabledRows = emptyList()
        repoHiddenRows = emptyList()
        allRows = emptyList()
        bumpRevision()
        _loadErrors.value = emptyMap()
        _loadErrorDetails.value = emptyMap()
    }
}

/**
 * Twin switch orchestration (Patch 3): the plain
 * labelled choice Manage offers when two installed
 * copies share a source id and cannot both be the
 * active copy.
 *
 * Health, domain profile and test verdict are keyed
 * by identity in their own stores, so they never
 * cross between twins and need no swapping. The
 * one store that cannot be rekeyed is the source's
 * OWN settings file: extensions read
 * "source_<id>" themselves (the Aniyomi contract),
 * so on switch the outgoing copy's file is parked
 * under its identity and the incoming copy's parked
 * file (or a clean file — its own defaults) is
 * restored. Rate-limit breakers swap the same way.
 */
object TwinSwitch {

    private fun snapshotPrefs(
        context: Context,
        identity: String
    ) = context.applicationContext.getSharedPreferences(
        "twin_settings_" + sha256Hex(identity),
        Context.MODE_PRIVATE
    )

    private fun sha256Hex(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** Park the live "source_<id>" settings under
     *  [identity]. Typed values keep their type via a
     *  one-letter prefix; unknown shapes are dropped
     *  rather than corrupted. */
    fun parkSettings(
        context: Context,
        sourceId: Long,
        identity: String
    ) {
        val live = context.applicationContext
            .getSharedPreferences(
                "source_$sourceId", Context.MODE_PRIVATE
            ).all
        val editor = snapshotPrefs(context, identity)
            .edit().clear()
        editor.putBoolean("__parked", true)
        for ((key, value) in live) {
            when (value) {
                is String -> editor.putString("s:$key", value)
                is Boolean -> editor.putBoolean("b:$key", value)
                is Int -> editor.putInt("i:$key", value)
                is Long -> editor.putLong("l:$key", value)
                is Float -> editor.putFloat("f:$key", value)
                is Set<*> -> editor.putStringSet(
                    "t:$key",
                    value.filterIsInstance<String>().toSet()
                )
            }
        }
        editor.commit()
    }

    /** Restore [identity]'s parked settings into the
     *  live "source_<id>" file. No parked snapshot =
     *  this copy never owned the file: it starts from
     *  its own defaults, never the twin's choices. */
    fun restoreSettings(
        context: Context,
        sourceId: Long,
        identity: String
    ) {
        val snapshot = snapshotPrefs(context, identity)
        val editor = context.applicationContext
            .getSharedPreferences(
                "source_$sourceId", Context.MODE_PRIVATE
            ).edit().clear()
        if (snapshot.getBoolean("__parked", false)) {
            for ((key, value) in snapshot.all) {
                if (key.length < 3 || key[1] != ':') continue
                val realKey = key.substring(2)
                when (key[0]) {
                    's' -> (value as? String)?.let {
                        editor.putString(realKey, it)
                    }
                    'b' -> (value as? Boolean)?.let {
                        editor.putBoolean(realKey, it)
                    }
                    'i' -> (value as? Int)?.let {
                        editor.putInt(realKey, it)
                    }
                    'l' -> (value as? Long)?.let {
                        editor.putLong(realKey, it)
                    }
                    'f' -> (value as? Float)?.let {
                        editor.putFloat(realKey, it)
                    }
                    't' -> (value as? Set<*>)?.let {
                        editor.putStringSet(
                            realKey,
                            it.filterIsInstance<String>()
                                .toSet()
                        )
                    }
                }
            }
        }
        editor.commit()
    }

    fun parkAndRestoreSettings(
        context: Context,
        sourceId: Long,
        outgoingIdentity: String,
        incomingIdentity: String
    ) {
        parkSettings(context, sourceId, outgoingIdentity)
        restoreSettings(context, sourceId, incomingIdentity)
    }

    /** Delete one identity's parked settings
     *  (uninstall of that copy). */
    fun forgetSettings(context: Context, identity: String) {
        snapshotPrefs(context, identity).edit().clear()
            .commit()
    }

    /**
     * The viewer's explicit switch: [identity]
     * becomes the active copy, its settings/domain/
     * health are its own, the outgoing copy keeps
     * everything parked for when they switch back.
     * Returns true when a switch happened.
     */
    fun switchTo(context: Context, identity: String): Boolean {
        val target = LoadedExtensions.allRegistered()
            .firstOrNull {
                identityKeysMatch(it.identity, identity)
            } ?: return false
        if (target.active) return false
        val previous = LoadedExtensions
            .activateIdentity(target.identity)
            ?: return false
        parkAndRestoreSettings(
            context, target.source.id,
            previous, target.identity
        )
        SourceRateGate.swapGate(
            target.source.id, previous, target.identity
        )
        SourceHealth.republish()
        SourceTestStore.republish()
        SourceDomain.refreshGlobalRewrites()
        return true
    }

    /**
     * A twin was just installed beside the active
     * copy: legacy id-keyed state (domain profile,
     * health, verdict) belongs to the copy that was
     * active before, so claim it under that identity
     * NOW, while ownership is still known — after
     * this, id-keyed legacy records are ambiguous
     * and neither copy may inherit them. Returns the
     * (active, inactive) identity pair when a switch
     * choice should be offered, else null.
     */
    fun noteTwinInstalled(
        context: Context,
        loaded: List<AnimeCatalogueSource>
    ): Pair<String, String>? {
        var offer: Pair<String, String>? = null
        for (source in loaded) {
            val entry = LoadedExtensions.entryOf(source)
                ?: continue
            if (entry.active) continue
            val activeIdentity = LoadedExtensions
                .activeIdentityForId(source.id) ?: continue
            SourceDomain.claimLegacyForIdentity(
                context, source.id, activeIdentity
            )
            SourceHealth.claimLegacyForIdentity(
                source.id, activeIdentity
            )
            SourceTestStore.claimLegacyForIdentity(
                source.id, activeIdentity
            )
            if (offer == null) {
                offer = activeIdentity to entry.identity
            }
        }
        return offer
    }

    /**
     * Forget ONE copy's identity-keyed state on
     * uninstall (Patch 3): parked settings, saved
     * switch choice, domain profile, health,
     * verdict and parked rate breaker. Call BEFORE
     * unregistering, while the registry still knows
     * this copy was the active/ambiguous one — that
     * is what stops legacy id-keyed records passing
     * to the twin that stays. The live
     * "source_<id>" settings are NOT touched here:
     * [afterRemoval] decides who owns them next.
     */
    fun forgetIdentity(
        context: Context,
        identity: String,
        sourceId: Long
    ) {
        forgetSettings(context, identity)
        LoadedExtensions.forgetChoice(identity)
        SourceDomain.removeIdentityProfile(
            context, identity, sourceId
        )
        SourceHealth.removeIdentity(identity, sourceId)
        SourceTestStore.removeIdentity(identity, sourceId)
        SourceRateGate.forgetGateIdentity(identity)
    }

    /**
     * After the active copy was uninstalled and the
     * registry promoted its twin: the promoted copy
     * gets ITS OWN parked settings and rate breaker
     * back — never the removed copy's live ones.
     * [removed] are the entries captured before
     * unregister. No twin left = previous behaviour
     * (live settings stay for a reinstall).
     */
    fun afterRemoval(
        context: Context,
        removed: List<LoadedExtensions.Entry>
    ) {
        var changed = false
        for (entry in removed) {
            if (!entry.active) continue
            val promoted = LoadedExtensions
                .activeIdentityForId(entry.source.id)
                ?: continue
            if (identityKeysMatch(
                    promoted, entry.identity
                )
            ) {
                continue
            }
            restoreSettings(
                context, entry.source.id, promoted
            )
            SourceRateGate.swapGate(
                entry.source.id, entry.identity,
                promoted, parkOutgoing = false
            )
            LoadedExtensions.rememberChoice(promoted)
            changed = true
        }
        if (changed) {
            SourceHealth.republish()
            SourceTestStore.republish()
            SourceDomain.refreshGlobalRewrites()
        }
    }
}

/**
 * Bridge: call a loaded extension source the way Xanyme's player needs.
 * Search -> pick a show -> episodes -> hosters -> videos -> best Video.
 *
 * EVERY bridge call runs on [Dispatchers.IO] (1.1.8). A source's
 * suspend methods are not guaranteed to be non-blocking: some
 * implementations do synchronous work inside (a blocking execute(),
 * a runBlocking extractor), and when the caller is a composition
 * effect — the Details per-source probe runs in a LaunchedEffect,
 * i.e. on the main thread — that surfaces as a raw
 * NetworkOnMainThreadException (AnimeSuge's picker row on 1.1.7,
 * the owner's photo). The bridge is the one choke point every
 * source call passes through, so the dispatcher lives here, once,
 * for every source and every caller — present and future probes
 * cannot re-introduce the failure by forgetting it.
 */

/** Plain-words rate-limit failure: the message IS the sentence
 *  the viewer reads (plainUserReason passes it through). A
 *  countdown is shown ONLY when the server itself stated a
 *  wait ([waitSeconds] parsed from its own answer); when it
 *  did not, no number is invented. */
class SourceRateLimitedException(
    waitSeconds: Long? = null,
    // 1.22.45: only a wait the SITE stated is named as
    // the site's; our breaker cooldown is named as ours.
    statedBySite: Boolean = false,
    // 1.22.4 diagnostic: WHO said no. A real server 429 and
    // our own background quiet must never read the same —
    // the owner could not tell them apart.
    fromOurGate: Boolean = false
) : Exception(
    when {
        fromOurGate ->
            // Truthful gate wording: this binds BACKGROUND
            // checks only; a server-stated remaining wait is
            // named when we have one, never invented.
            "Background checks for this source are paused by " +
                "the app after it rate-limited us" +
                (if (waitSeconds != null && waitSeconds > 0) {
                    " — the site asked to wait about " +
                        "$waitSeconds seconds"
                } else {
                    ""
                }) +
                "; opening the source yourself still goes through"
        else -> StreamWalkPolicy.rateLimitedWords(
            waitSeconds, statedBySite
        )
    }
)

/** 1.22.4: the site answered with a Cloudflare check, not a
 *  rate limit. Named plainly, with the door that passes it:
 *  the WebView unlock (SourceWebUnlock) — solve once on the
 *  site's own page, cookies reused by extension HTTP. */
class SourceCloudflareChallengeException(code: Int) : Exception(
    "The site put up a Cloudflare check (HTTP $code) — " +
        "tap Unlock site on this source to pass it once"
)

/** Our own admission refusal: earlier abandoned blocking
 *  calls inside this source are still lingering, so no
 *  new call was started. This is NOT site evidence — it
 *  never classifies as a domain failure and never
 *  poisons a server group (StreamWalkPolicy
 *  .isAbandonRefusal); siblings and hand picks may
 *  still be asked. */
class AbandonCapRefusalException(what: String) : Exception(
    "$what not started (earlier calls inside this " +
        "source are still running; not starting another)"
)

/**
 * Per-source request gate — Aniyomi-shaped (owner order:
 * source handling SAME AS ANIYOMI; a source browse was
 * answering "rate-limited 60s" on his own tap).
 *
 * What Aniyomi actually does (researched, behaviour only):
 * the app has NO per-source gate and NO cooldown. Tapping a
 * source calls fetchPopularAnime, searching calls
 * fetchSearchAnime, scrolling paginates — the request goes
 * straight to the extension. Rate limiting, where it exists,
 * lives INSIDE the extension as an OkHttp interceptor the
 * extension opted into (sliding-window permits/period that
 * delays, never fail-fast): one such client carries
 * none, only its search client limits to 2 requests/second.
 * Our host already provides that interceptor API
 * (eu.kanade...RateLimitInterceptor), so an extension that
 * wants pacing paces itself exactly as in Aniyomi.
 *
 * What Xanyme adds on top is only what Aniyomi does not
 * have: background work the viewer never asked for — the
 * install/startup self-test, the Details title matcher,
 * next-episode prefetch, download re-resolve. That work
 * must never eat the limit the viewer's own tap needs, so
 * ONLY background calls are gated:
 *
 *  - MANUAL calls (browse/search the viewer typed or
 *    tapped, opening a show, Play) bypass the gate
 *    entirely: no queue behind background work, no spacing,
 *    no cooldown check. They register
 *    as active so background yields, then go straight to
 *    the extension, Aniyomi-style. If the server still
 *    answers 429, that real answer is shown plainly.
 *  - BACKGROUND calls serialise per source with a minimum
 *    spacing, wait while any manual call to that source is
 *    active, never retry a 429 (a retry spends the limit
 *    again), and go quiet for a minute after a real 429
 *    instead of hammering. The quiet binds background only.
 *  - A countdown reaches the viewer only when the server
 *    stated the wait itself (Retry-After / "try again in
 *    N seconds" in its answer). The old gate invented
 *    "wait about 60 seconds" after its own retry — that
 *    number was ours, not the server's, and it blocked the
 *    viewer's next tap. Both are gone.
 */
object SourceRateGate {
    private const val BG_MIN_SPACING_MS = 1_000L
    private const val BG_QUIET_AFTER_429_MS = 60_000L
    private const val YIELD_POLL_MS = 150L

    private class Gate {
        /** Serialises BACKGROUND calls only. Manual calls
         *  never take it, so they never queue. */
        val bgMutex = Mutex()
        var manualActive = 0
        var lastStartAt = 0L
        /** Background-only quiet after a real 429. */
        var bgQuietUntil = 0L
        /** When the server itself stated a wait, background
         *  also fails fast until then (with its countdown);
         *  manual still tries — the gate never blocks it. */
        var serverWaitUntil = 0L
        /** 1.22.45 road-separated 429 breakers: catalog
         *  and stream roads strike/clear independently —
         *  a catalog 429 never locks Play, catalog
         *  success never clears a stream breaker. The
         *  stream breaker blocks manual Play too (no
         *  hammering); the catalog breaker binds
         *  background only, manual catalog bypasses
         *  (Aniyomi shape restored). */
        var catalogUntil = 0L
        var catalogStrikes = 0
        var catalogLastStrikeAt = 0L
        var streamUntil = 0L
        var streamStrikes = 0
        var streamLastStrikeAt = 0L
        // Strike origin (universal resolver repair): a
        // background-only strike does not block the first
        // manual Play; a manual strike does. Persisted
        // honestly with the breaker line.
        var catalogManualStrike = false
        var catalogManualTryUsed = false
        var streamManualStrike = false
        var streamManualTryUsed = false
        // 1.22.46 dedupe by throwable IDENTITY (object
        // reference), never an identity hash code two
        // different failures could collide on.
        var lastStrikeThrowable: Throwable? = null
        var lastStrikeAt = 0L
        var lastStrikeRoad: Road? = null
    }

    enum class Road { CATALOG, STREAM }

    private var appContext: Context? = null

    /** Load persisted breaker cooldowns/strikes
     *  (1.22.45: a restart no longer clears them).
     *  Called once from MainActivity. */
    fun init(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(
            "source_rate_gate", Context.MODE_PRIVATE
        )
        val now = System.currentTimeMillis()
        for (line in prefs.getStringSet("breakers", emptySet())
            .orEmpty()) {
            // Patch 3: a parked twin's breakers ride as
            // "idn\t<identity>\t<breaker line>".
            val parkedIdentity = if (
                line.startsWith("idn\t")
            ) {
                line.split('\t').getOrNull(1)
            } else {
                null
            }
            val breakerLine = if (parkedIdentity != null) {
                line.split('\t', limit = 3)
                    .getOrNull(2) ?: continue
            } else {
                line
            }
            val decoded = StreamWalkPolicy.decodeBreaker(
                breakerLine, now
            ) ?: continue
            val gate = if (parkedIdentity != null) {
                parkedGates.computeIfAbsent(
                    parkedIdentity
                ) { Gate() }
            } else {
                gates.computeIfAbsent(
                    decoded[0] as Long
                ) { Gate() }
            }
            synchronized(gate) {
                // Strikes decay across restart too
                // (1.22.46): a day-old strike count no
                // longer escalates today's cooldown.
                val lastMs = decoded[4] as Long
                val strikes = StreamWalkPolicy.decayedStrikes(
                    decoded[3] as Int, lastMs, now
                )
                if (decoded[1] == "stream") {
                    gate.streamUntil = decoded[2] as Long
                    gate.streamStrikes = strikes
                    gate.streamLastStrikeAt = lastMs
                    gate.streamManualStrike =
                        decoded.getOrNull(5) as? Boolean ?: false
                    gate.streamManualTryUsed =
                        decoded.getOrNull(6) as? Boolean ?: false
                } else {
                    gate.catalogUntil = decoded[2] as Long
                    gate.catalogStrikes = strikes
                    gate.catalogLastStrikeAt = lastMs
                    gate.catalogManualStrike =
                        decoded.getOrNull(5) as? Boolean ?: false
                    gate.catalogManualTryUsed =
                        decoded.getOrNull(6) as? Boolean ?: false
                }
            }
        }
    }

    private fun persist() {
        val context = appContext ?: return
        val lines = mutableSetOf<String>()
        for ((id, gate) in gates) {
            synchronized(gate) {
                if (gate.streamStrikes > 0) {
                    lines += StreamWalkPolicy.encodeBreaker(
                        id, "stream", gate.streamUntil,
                        gate.streamStrikes,
                        gate.streamLastStrikeAt,
                        gate.streamManualStrike,
                        gate.streamManualTryUsed
                    )
                }
                if (gate.catalogStrikes > 0) {
                    lines += StreamWalkPolicy.encodeBreaker(
                        id, "catalog", gate.catalogUntil,
                        gate.catalogStrikes,
                        gate.catalogLastStrikeAt,
                        gate.catalogManualStrike,
                        gate.catalogManualTryUsed
                    )
                }
            }
        }
        for ((identity, gate) in parkedGates) {
            synchronized(gate) {
                if (gate.streamStrikes > 0) {
                    lines += "idn\t" + identity + "\t" +
                        StreamWalkPolicy.encodeBreaker(
                            0L, "stream", gate.streamUntil,
                            gate.streamStrikes,
                            gate.streamLastStrikeAt,
                            gate.streamManualStrike,
                            gate.streamManualTryUsed
                        )
                }
                if (gate.catalogStrikes > 0) {
                    lines += "idn\t" + identity + "\t" +
                        StreamWalkPolicy.encodeBreaker(
                            0L, "catalog", gate.catalogUntil,
                            gate.catalogStrikes,
                            gate.catalogLastStrikeAt,
                            gate.catalogManualStrike,
                            gate.catalogManualTryUsed
                        )
                }
            }
        }
        context.getSharedPreferences(
            "source_rate_gate", Context.MODE_PRIVATE
        // commit(), not apply() (1.22.46): a strike
        // or clear must survive process death right
        // after it — apply()'s async write could be
        // lost and a restart would silently forgive
        // the cooldown. Infrequent, tiny write.
        ).edit().putStringSet("breakers", lines).commit()
    }

    private val gates = ConcurrentHashMap<Long, Gate>()

    // Patch 3 twins: breakers of the INACTIVE copy,
    // parked by identity. The live gate (keyed by id)
    // always belongs to the active copy; a switch
    // swaps breaker state, never shares it.
    private val parkedGates =
        ConcurrentHashMap<String, Gate>()

    private fun copyBreakers(from: Gate, to: Gate) {
        to.bgQuietUntil = from.bgQuietUntil
        to.serverWaitUntil = from.serverWaitUntil
        to.catalogUntil = from.catalogUntil
        to.catalogStrikes = from.catalogStrikes
        to.catalogLastStrikeAt = from.catalogLastStrikeAt
        to.catalogManualStrike = from.catalogManualStrike
        to.catalogManualTryUsed = from.catalogManualTryUsed
        to.streamUntil = from.streamUntil
        to.streamStrikes = from.streamStrikes
        to.streamLastStrikeAt = from.streamLastStrikeAt
        to.streamManualStrike = from.streamManualStrike
        to.streamManualTryUsed = from.streamManualTryUsed
        to.lastStrikeThrowable = null
        to.lastStrikeAt = 0L
        to.lastStrikeRoad = null
    }

    /** Twin switch: park the outgoing copy's breakers
     *  under its identity, restore the incoming
     *  copy's (clean when it never earned any). */
    fun swapGate(
        sourceId: Long,
        outgoingIdentity: String,
        incomingIdentity: String,
        parkOutgoing: Boolean = true
    ) {
        val live = gates.computeIfAbsent(sourceId) { Gate() }
        synchronized(live) {
            if (parkOutgoing) {
                val parked = Gate()
                copyBreakers(live, parked)
                parkedGates[outgoingIdentity] = parked
            }
            val incoming = parkedGates.remove(
                incomingIdentity
            )
            if (incoming == null) {
                copyBreakers(Gate(), live)
            } else {
                synchronized(incoming) {
                    copyBreakers(incoming, live)
                }
            }
        }
        persist()
    }

    /** Uninstall of one copy: its parked breakers go. */
    fun forgetGateIdentity(identity: String) {
        if (parkedGates.remove(identity) != null) {
            persist()
        }
    }

    /** Domain/mirror change or reset (Patch 2): forget
     *  this source's 429 breakers and background quiet —
     *  they were earned against the old domain and must
     *  not block the mirror. Persisted state follows. */
    fun clearBreakers(sourceId: Long) {
        val gate = gates[sourceId] ?: return
        synchronized(gate) {
            gate.bgQuietUntil = 0L
            gate.serverWaitUntil = 0L
            gate.catalogUntil = 0L
            gate.catalogStrikes = 0
            gate.catalogLastStrikeAt = 0L
            gate.catalogManualStrike = false
            gate.catalogManualTryUsed = false
            gate.streamUntil = 0L
            gate.streamStrikes = 0
            gate.streamLastStrikeAt = 0L
            gate.streamManualStrike = false
            gate.streamManualTryUsed = false
            gate.lastStrikeThrowable = null
            gate.lastStrikeAt = 0L
            gate.lastStrikeRoad = null
        }
        persist()
    }

    /** The HTTP status in the chain, if any — from the typed
     *  host exception first, else an explicit "HTTP nnn" /
     *  "error nnn" shape. A bare "429" inside some other
     *  number/text is NOT a rate limit (1.22.4: the old
     *  substring match mislabelled other failures). */
    internal fun httpCode(t: Throwable): Int? {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is HttpException) return cur.code
            httpCodeInMessage(cur.message.orEmpty())?.let { return it }
            cur = cur.cause
        }
        return null
    }

    /** Bounded HTTP-code read: the code must stand alone
     *  (word-boundary HTTP/response-code shape, exactly three
     *  digits, real status range) — "HTTP 4290", "xHTTP 429"
     *  and a bare 429 inside other text are NOT a status. */
    internal fun httpCodeInMessage(msg: String): Int? {
        val m = Regex(
            """\b(?:HTTP(?:\s+error)?|response\s+code)\s*[:=]?\s*(\d{3})(?!\d)""",
            RegexOption.IGNORE_CASE
        ).find(msg) ?: return null
        return m.groupValues[1].toIntOrNull()?.takeIf { it in 100..599 }
    }

    /** Cloudflare check? ONLY the cf-mitigated: challenge
     *  signal (typed header, or that exact header text in a
     *  message). Server: cloudflare alone is just the CDN
     *  answering — a plain 403/503 refusal, named as such.
     *  Checked BEFORE rate-limit so a CF answer is never
     *  reported as 429. No code is invented: a message with
     *  the signal but no status yields null here and the
     *  plain-words line omits the code. */
    internal fun cloudflareCode(t: Throwable): Int? {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is HttpException &&
                cur.cfMitigated?.contains("challenge", ignoreCase = true) == true
            ) return cur.code
            if (isCloudflareChallengeSignal(cur.message.orEmpty())) {
                return httpCode(t)
            }
            cur = cur.cause
        }
        return null
    }

    internal fun isCloudflareChallengeSignal(msg: String): Boolean =
        Regex("""cf-mitigated\s*:\s*challenge""", RegexOption.IGNORE_CASE)
            .containsMatchIn(msg)

    /** Rate-limited only on evidence: a real HTTP 429, or a
     *  known typed rate-limit exception. "rate limit" /
     *  "too many requests" TEXT alone (a page title, a 403
     *  body) never re-labels another failure as 429. */
    internal fun isRateLimited(t: Throwable): Boolean {
        if (httpCode(t) == 429) return true
        var cur: Throwable? = t
        while (cur != null) {
            val name = cur::class.simpleName.orEmpty()
            if (name.contains("TooManyRequests") ||
                name.contains("RateLimit")
            ) return true
            cur = cur.cause
        }
        return false
    }

    /** Map a failure to its named plain cause, or null to
     *  rethrow as-is (other HTTP codes keep their own plain
     *  line via PlainWords — 403 refused, 404 gone, 5xx). */
    private fun classify(
        gate: Gate, t: Throwable,
        sourceId: Long, road: Road,
        // 1.22.46 epoch guard: a superseded/abandoned
        // child's late 429 must not strike the breaker.
        strikeAllowed: Boolean = true,
        // Strike origin: manual Play vs background work.
        manualOrigin: Boolean = false
    ): Throwable? {
        cloudflareCode(t)?.let { return SourceCloudflareChallengeException(it) }
        // cf-mitigated signal with no status anywhere: still a
        // Cloudflare check; PlainWords names it without a code
        // rather than inventing 403 (rethrown as-is here).
        if (isRateLimited(t)) {
            return onRateLimited(
                gate, t, sourceId, road, strikeAllowed,
                manualOrigin
            )
        }
        return null
    }

    /** The wait the SERVER stated, in seconds, or null when
     *  it stated none. Only explicit shapes count — a bare
     *  429 carries no number we may show. */
    private fun serverWaitSeconds(t: Throwable): Long? {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is HttpException) {
                parseRetryAfterSeconds(cur.retryAfter)
                    ?.let { return it }
            }
            val msg = cur.message.orEmpty()
            for (pattern in WAIT_PATTERNS) {
                val m = pattern.find(msg) ?: continue
                val amount = m.groupValues[1].toLongOrNull() ?: continue
                val seconds = if (m.groupValues[2].startsWith("min", ignoreCase = true)) {
                    amount * 60
                } else {
                    amount
                }
                if (seconds in 1..3600) return seconds
            }
            cur = cur.cause
        }
        return null
    }

    /** Retry-After in both its forms: delta-seconds, or an
     *  HTTP-date (IMF-fixdate / RFC 1123) read against now.
     *  Bounded 1..3600 s; anything else states no wait. */
    internal fun parseRetryAfterSeconds(
        raw: String?,
        nowMs: Long = System.currentTimeMillis()
    ): Long? {
        val v = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        v.toLongOrNull()?.let {
            return it.takeIf { s -> s in 1..3600 }
        }
        val instant = runCatching {
            java.time.ZonedDateTime.parse(
                v, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
            ).toInstant().toEpochMilli()
        }.getOrNull() ?: return null
        val seconds = (instant - nowMs + 999) / 1000
        return seconds.takeIf { it in 1..3600 }
    }

    /** Manual 429 retry delay: retry ONCE after the server's
     *  stated wait when it is sane (<= 60 s); no stated wait
     *  retries after 3 s; a longer stated wait is NOT waited
     *  out in-line — null, and the plain countdown line is
     *  shown instead (named honestly, no silent hang). */
    internal fun manualRetryDelayMs(serverWaitSeconds: Long?): Long? = when {
        serverWaitSeconds == null -> 3_000L
        serverWaitSeconds in 1..60 -> serverWaitSeconds * 1000L
        else -> null
    }

    private val WAIT_PATTERNS = listOf(
        Regex(
            """retry[- ]after[:\s]+(\d+)\s*(seconds?|secs?|s|minutes?|mins?)?""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """(?:try again|wait|retry)\s+(?:in|after)\s+(\d+)\s*(seconds?|secs?|minutes?|mins?)""",
            RegexOption.IGNORE_CASE
        ),
        // "Wait about N seconds" (that wording
        // class) states a wait too (1.22.46).
        Regex(
            """wait\s+about\s+(\d+)\s*(seconds?|secs?|minutes?|mins?)""",
            RegexOption.IGNORE_CASE
        )
    )

    /** Record a real 429: background goes quiet, and a
     *  server-stated wait is remembered for background
     *  fail-fast. Returns the plain exception to throw. */
    /** The actual 429 throwable in a chain (identity
     *  for single-strike dedupe: the walk's note and
     *  the gate's classify see the SAME failure twice
     *  and must strike once, not twice). */
    private fun rateLimitRoot(t: Throwable): Throwable {
        var cur: Throwable? = t
        while (cur != null) {
            if (httpCode(cur) == 429 ||
                cur::class.simpleName.orEmpty()
                    .contains("TooManyRequests") ||
                cur::class.simpleName.orEmpty()
                    .contains("RateLimit")
            ) return cur
            cur = cur.cause
        }
        return t
    }

    private fun onRateLimited(
        gate: Gate, t: Throwable,
        sourceId: Long, road: Road,
        strikeAllowed: Boolean = true,
        manualOrigin: Boolean = false
    ): SourceRateLimitedException {
        val stated = serverWaitSeconds(t)
        val now = System.currentTimeMillis()
        if (!strikeAllowed) {
            // Superseded epoch (1.22.46): shape the
            // plain error, change NO breaker state.
            val strikes = synchronized(gate) {
                if (road == Road.STREAM) {
                    gate.streamStrikes
                } else {
                    gate.catalogStrikes
                }
            }
            return SourceRateLimitedException(
                StreamWalkPolicy.breakerCooldownSeconds(
                    stated, strikes + 1
                ),
                statedBySite = stated != null
            )
        }
        val root = rateLimitRoot(t)
        var duplicateRemaining: Long? = null
        val cooldown = synchronized(gate) {
            val duplicate = StreamWalkPolicy
                .isDuplicateStrike(
                    sameThrowable =
                        gate.lastStrikeThrowable === root,
                    sameRoad = gate.lastStrikeRoad == road,
                    elapsedMs = now - gate.lastStrikeAt
                )
            if (duplicate) {
                // One real 429 seen twice: no second
                // strike, no cooldown extension.
                val until = if (road == Road.STREAM) {
                    gate.streamUntil
                } else {
                    gate.catalogUntil
                }
                duplicateRemaining =
                    ((until - now) / 1000).coerceAtLeast(1L)
                duplicateRemaining!!
            } else {
                gate.lastStrikeThrowable = root
                gate.lastStrikeAt = now
                gate.lastStrikeRoad = road
                val strikes = if (road == Road.STREAM) {
                    gate.streamStrikes = StreamWalkPolicy
                        .decayedStrikes(
                            gate.streamStrikes,
                            gate.streamLastStrikeAt, now
                        ) + 1
                    gate.streamLastStrikeAt = now
                    gate.streamStrikes
                } else {
                    gate.catalogStrikes = StreamWalkPolicy
                        .decayedStrikes(
                            gate.catalogStrikes,
                            gate.catalogLastStrikeAt, now
                        ) + 1
                    gate.catalogLastStrikeAt = now
                    gate.catalogStrikes
                }
                val cd = StreamWalkPolicy
                    .breakerCooldownSeconds(stated, strikes)
                if (road == Road.STREAM) {
                    gate.streamUntil = maxOf(
                        gate.streamUntil, now + cd * 1000
                    )
                    // Origin of the LATEST strike decides
                    // manual blocking; a fresh strike also
                    // re-arms the first-manual-try question
                    // for a background strike.
                    gate.streamManualStrike = manualOrigin
                    gate.streamManualTryUsed = false
                } else {
                    gate.catalogUntil = maxOf(
                        gate.catalogUntil, now + cd * 1000
                    )
                    gate.catalogManualStrike = manualOrigin
                    gate.catalogManualTryUsed = false
                }
                gate.bgQuietUntil = maxOf(
                    gate.bgQuietUntil,
                    now + BG_QUIET_AFTER_429_MS
                )
                if (stated != null) {
                    gate.serverWaitUntil = maxOf(
                        gate.serverWaitUntil,
                        now + stated * 1000
                    )
                }
                cd
            }
        }
        if (duplicateRemaining == null) persist()
        return SourceRateLimitedException(
            cooldown, statedBySite = stated != null &&
                duplicateRemaining == null
        )
    }

    /** Seconds left on this source's breaker for
     *  [road] (stream by default), or 0. */
    fun breakerRemainingSeconds(
        source: AnimeCatalogueSource,
        road: Road = Road.STREAM
    ): Long {
        val gate = gates[source.id] ?: return 0L
        val until = synchronized(gate) {
            if (road == Road.STREAM) gate.streamUntil
            else gate.catalogUntil
        }
        val left = until - System.currentTimeMillis()
        return if (left <= 0) 0L else (left + 999) / 1000
    }

    /** Seconds left on a breaker that actually BLOCKS a
     *  manual attempt (stream road): a background-only
     *  strike with its first manual try unused reads 0
     *  here, so manual surfaces do not refuse the
     *  viewer's hand for background work's 429. The
     *  try itself is consumed in [throwIfBreakerOpen]
     *  when the manual call actually starts. */
    fun manualBreakerRemainingSeconds(
        source: AnimeCatalogueSource
    ): Long {
        val gate = gates[source.id] ?: return 0L
        val now = System.currentTimeMillis()
        val blocked = synchronized(gate) {
            StreamWalkPolicy.breakerBlocksManual(
                gate.streamUntil, now,
                gate.streamManualStrike,
                gate.streamManualTryUsed
            )
        }
        if (!blocked) return 0L
        return breakerRemainingSeconds(source)
    }

    /** A stream-road failure the walk caught itself:
     *  if it is a real 429, strike the STREAM breaker
     *  once (dedupe in onRateLimited). Callers pass
     *  only failures with NO playable success beside
     *  them — a success beside a 429 video never
     *  strikes. [manualOrigin] records whose road met
     *  the 429, so a background strike cannot block the
     *  first manual Play. */
    fun notePossibleRateLimit(
        source: AnimeCatalogueSource,
        errors: List<Throwable>,
        manualOrigin: Boolean = false,
        // Epoch guard (1.22.46): superseded children
        // never strike.
        guard: () -> Boolean = { true }
    ): Long? {
        if (!guard()) return null
        val hit = errors.firstOrNull { isRateLimited(it) }
            ?: return null
        val gate = gates.computeIfAbsent(source.id) { Gate() }
        onRateLimited(
            gate, hit, source.id, Road.STREAM,
            manualOrigin = manualOrigin
        )
        return breakerRemainingSeconds(source)
    }

    /** Stream success clears only the stream breaker;
     *  catalog success only the catalog one. */
    fun noteStreamSuccess(
        source: AnimeCatalogueSource,
        guard: () -> Boolean = { true }
    ) {
        // Epoch guard (1.22.46): a superseded child's
        // late success never clears the breaker a
        // newer resolve is living under.
        if (!guard()) return
        val gate = gates[source.id] ?: return
        clearBreaker(gate, Road.STREAM)
    }

    private fun throwIfBreakerOpen(
        gate: Gate, road: Road, manual: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        var consumedFirstTry = false
        val until = synchronized(gate) {
            val u = if (road == Road.STREAM) {
                gate.streamUntil
            } else {
                gate.catalogUntil
            }
            if (manual && u > now) {
                // Background-only strike: the first manual
                // attempt goes through and consumes the
                // allowance (persisted below, so a restart
                // does not grant it again). A manual
                // strike, or a spent allowance, blocks.
                val manualStrike = if (road == Road.STREAM) {
                    gate.streamManualStrike
                } else {
                    gate.catalogManualStrike
                }
                val tryUsed = if (road == Road.STREAM) {
                    gate.streamManualTryUsed
                } else {
                    gate.catalogManualTryUsed
                }
                if (!StreamWalkPolicy.breakerBlocksManual(
                        u, now, manualStrike, tryUsed
                    )
                ) {
                    if (road == Road.STREAM) {
                        gate.streamManualTryUsed = true
                    } else {
                        gate.catalogManualTryUsed = true
                    }
                    consumedFirstTry = true
                    return@synchronized 0L
                }
            }
            u
        }
        if (consumedFirstTry) persist()
        val left = until - now
        if (left > 0) {
            throw SourceRateLimitedException(
                ((left + 999) / 1000).coerceAtLeast(1),
                statedBySite = false
            )
        }
    }

    private fun clearBreaker(gate: Gate, road: Road) {
        synchronized(gate) {
            if (road == Road.STREAM) {
                gate.streamUntil = 0L
                gate.streamStrikes = 0
                gate.streamLastStrikeAt = 0L
                gate.streamManualStrike = false
                gate.streamManualTryUsed = false
            } else {
                gate.catalogUntil = 0L
                gate.catalogStrikes = 0
                gate.catalogLastStrikeAt = 0L
                gate.catalogManualStrike = false
                gate.catalogManualTryUsed = false
                gate.bgQuietUntil = 0L
                gate.serverWaitUntil = 0L
            }
        }
        persist()
    }

    suspend fun <T> run(
        source: AnimeCatalogueSource,
        manual: Boolean = false,
        road: Road = Road.CATALOG,
        // Swallowed-outcome roads (drain / self-test
        // next-server) must NOT clear the breaker just
        // because no exception escaped — they clear
        // explicitly on a real playable answer.
        clearOnSuccess: Boolean = true,
        // Epoch guard (1.22.46): breaker clear/strike
        // side-effects apply only while live.
        sideEffectGuard: () -> Boolean = { true },
        // Quality-open drain (1.22.54): the viewer's
        // hand opened the panel, so a BACKGROUND-origin
        // breaker does not block the drain (the first
        // manual try is consumed); a manual-strike
        // breaker still refuses — no hammering.
        breakerManualTry: Boolean = false,
        block: suspend () -> T
    ): T {
        val gate = gates.computeIfAbsent(source.id) { Gate() }
        if (manual) {
            // Stream breaker blocks manual Play (plain
            // wait, no hammering). Catalog breaker never
            // blocks a manual catalog tap (Aniyomi).
            if (road == Road.STREAM) {
                throwIfBreakerOpen(gate, road, manual = true)
            }
            synchronized(gate) {
                gate.manualActive++
                gate.lastStartAt = System.currentTimeMillis()
            }
            try {
                val result = block()
                if (clearOnSuccess && sideEffectGuard()) {
                    clearBreaker(gate, road)
                }
                return result
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                classify(
                    gate, t, source.id, road,
                    strikeAllowed = sideEffectGuard(),
                    manualOrigin = true
                )?.let { throw it }
                throw t
            } finally {
                synchronized(gate) { gate.manualActive-- }
            }
        }
        // Background: serialised, spaced, yields to manual,
        // quiet after a real 429, never retries. Both
        // road breakers bind background work.
        return gate.bgMutex.withLock {
            if (breakerManualTry &&
                road == Road.STREAM
            ) {
                // Once, before the wait loop: throws
                // only when the breaker truly blocks a
                // manual attempt; consumes the
                // background strike's first try.
                throwIfBreakerOpen(
                    gate, road, manual = true
                )
            }
            while (true) {
                val now = System.currentTimeMillis()
                val waitMs = synchronized(gate) {
                    val until = if (road == Road.STREAM) {
                        gate.streamUntil
                    } else {
                        gate.catalogUntil
                    }
                    when {
                        now < until && !breakerManualTry ->
                            throw SourceRateLimitedException(
                            ((until - now) / 1000)
                                .coerceAtLeast(1),
                            statedBySite = false
                        )
                        now < gate.serverWaitUntil &&
                            !breakerManualTry -> throw SourceRateLimitedException(
                            ((gate.serverWaitUntil - now) / 1000).coerceAtLeast(1),
                            fromOurGate = true
                        )
                        now < gate.bgQuietUntil &&
                            !breakerManualTry -> throw SourceRateLimitedException(
                            fromOurGate = true
                        )
                        gate.manualActive > 0 -> YIELD_POLL_MS
                        else -> gate.lastStartAt + BG_MIN_SPACING_MS - now
                    }
                }
                if (waitMs <= 0) break
                delay(minOf(waitMs, YIELD_POLL_MS))
            }
            synchronized(gate) { gate.lastStartAt = System.currentTimeMillis() }
            try {
                val result = block()
                if (clearOnSuccess && sideEffectGuard()) {
                    clearBreaker(gate, road)
                }
                result
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                classify(
                    gate, t, source.id, road,
                    strikeAllowed = sideEffectGuard(),
                    manualOrigin = false
                )?.let { throw it }
                throw t
            }
        }
    }
}

object ExtensionBridge {

    /**
     * Stage message while a stream resolves (1.22.44):
     * what it is waiting on — fetching servers, resolving
     * a named server, verifying security, rate-limited
     * wait — so Loading never sits silent. One line,
     * latest wins; the player shows it only while its
     * own loading state is up, so a stale line after a
     * finished resolve is never displayed.
     */
    private val _resolveStage = MutableStateFlow<String?>(null)
    val resolveStage: StateFlow<String?> =
        _resolveStage.asStateFlow()

    // Stage ownership (1.22.45 P2): a background resolve
    // (prefetch/self-test) never overwrites the manual
    // stage the viewer is watching, and the stage is
    // cleared when its resolve ends instead of lingering
    // into the next loading screen.
    private var stageOwnerManual = true

    @Synchronized
    fun setResolveStage(stage: String?, manual: Boolean = true) {
        if (stage == null) {
            if (manual || !stageOwnerManual) {
                _resolveStage.value = null
            }
            return
        }
        if (!manual && stageOwnerManual &&
            _resolveStage.value != null
        ) {
            return
        }
        stageOwnerManual = manual
        _resolveStage.value = stage
    }

    @Synchronized
    fun clearResolveStage(manual: Boolean = true) {
        if (manual || !stageOwnerManual) {
            _resolveStage.value = null
            stageOwnerManual = true
        }
    }

    // Abandoned blocking calls (1.22.45 P1-1): a source
    // on a blocking execute()/latch cannot be
    // interrupted by coroutine cancellation, and a
    // coroutineScope/withTimeout JOIN would hold the
    // walk return hostage until it finishes (source
    // callTimeout ~45s). The call therefore runs as a
    // detached supervisor child: on budget expiry the
    // walk returns at once with a plain bounded error,
    // the child is cancelled (cooperative sources stop)
    // and generation-invalidated (a late answer is
    // discarded, never parked/played). Residual, honest:
    // the blocking thread itself may linger until its
    // own socket timeout — capped per source below so
    // lingering threads cannot pile up unbounded.
    // 1.22.46: admission counts in-flight +
    // abandoned-lingering in ONE atomic decision
    // (AbandonCap) — concurrent starts can no
    // longer all pass a check-then-abandon count
    // and linger past the cap together.
    private val abandonCaps =
        ConcurrentHashMap<Long, StreamWalkPolicy.AbandonCap>()

    // Manual resolve activity (1.22.54): the Source-
    // door matcher fan-out defers while this is > 0,
    // so background matching never competes with the
    // viewer's loading Play/switch.
    private val manualResolveActiveCount =
        java.util.concurrent.atomic.AtomicInteger(0)

    fun isManualResolveActive(): Boolean =
        manualResolveActiveCount.get() > 0

    /** Hold manual-resolve activity across a whole
     *  multi-source resolve (probe alternatives ride
     *  the background lane but are still the viewer's
     *  loading Play — matcher fan-out stays deferred). */
    fun beginManualResolve() {
        manualResolveActiveCount.incrementAndGet()
    }

    fun endManualResolve() {
        manualResolveActiveCount.decrementAndGet()
    }

    /** Breaker wait that blocks a manual attempt
     *  (background-origin first try reads 0). */
    fun manualBreakerWaitSeconds(
        source: AnimeCatalogueSource
    ): Long = SourceRateGate
        .manualBreakerRemainingSeconds(source)

    fun breakerWaitSeconds(
        source: AnimeCatalogueSource
    ): Long = SourceRateGate
        .breakerRemainingSeconds(source)

    // Per-attempt timing notes for Diagnostics
    // (source/stage/ms/outcome), drained by the
    // resolver into its record. Bounded, no URLs.
    private val attemptTimingNotes =
        java.util.Collections.synchronizedList(
            mutableListOf<String>()
        )

    fun noteAttemptTiming(
        sourceName: String, stage: String,
        elapsedMs: Long, outcome: String
    ) {
        synchronized(attemptTimingNotes) {
            attemptTimingNotes += StreamWalkPolicy
                .attemptTimingLine(
                    sourceName, stage, elapsedMs, outcome
                )
            while (attemptTimingNotes.size > 48) {
                attemptTimingNotes.removeAt(0)
            }
        }
    }

    fun drainAttemptTimingNotes(): List<String> =
        synchronized(attemptTimingNotes) {
            val out = attemptTimingNotes.toList()
            attemptTimingNotes.clear()
            out
        }

    // Resolve epochs (1.22.46 P1-E): keyed by
    // source+episode; a newer resolve or an
    // abandonment supersedes the old epoch and its
    // late side-effects are rejected at each site.
    private val resolveEpochs =
        StreamWalkPolicy.KeyedEpochs()

    private fun epochLive(key: String, epoch: Long): Boolean =
        resolveEpochs.accept(key, epoch)

    private suspend fun <T> abandonable(
        sourceId: Long,
        budgetMs: Long,
        what: String,
        onAbandon: () -> Unit = {},
        // Manual road tolerates more lingering calls
        // (3/6) than background (2/4).
        manual: Boolean = false,
        block: suspend () -> T
    ): T {
        val cap = abandonCaps.computeIfAbsent(sourceId) {
            StreamWalkPolicy.AbandonCap()
        }
        if (!cap.tryReserve(manual)) {
            throw AbandonCapRefusalException(what)
        }
        // One deadline road (1.22.54): register the
        // candidate deadline so every host client shape
        // shrinks to it and abandonment cancels the
        // actual HTTP calls this candidate started.
        val deadlineEntry = eu.kanade.tachiyomi.network
            .RequestDeadline.begin(
                sourceId, budgetMs, manual
            )
        if (manual) {
            manualResolveActiveCount.incrementAndGet()
        }
        val guard = StreamWalkPolicy.GenerationGuard()
        val generation = guard.begin()
        val abandoned =
            java.util.concurrent.atomic.AtomicBoolean(false)
        val child = CoroutineScope(
            SupervisorJob() + Dispatchers.IO
        ).async { block() }
        child.invokeOnCompletion {
            cap.onComplete(abandoned.get(), manual)
            eu.kanade.tachiyomi.network.RequestDeadline
                .end(deadlineEntry)
            if (manual) {
                manualResolveActiveCount.decrementAndGet()
            }
        }
        fun abandon() {
            if (child.isCompleted) return
            if (!abandoned.compareAndSet(false, true)) {
                return
            }
            guard.invalidate()
            // Kill this candidate's HTTP now: timeout ->
            // next server immediately, abandoned calls
            // never poison siblings.
            eu.kanade.tachiyomi.network.RequestDeadline
                .cancel(deadlineEntry)
            // Supersede the resolve epoch BEFORE the
            // child can finish late: its pending
            // store / health / breaker side-effects
            // then fail their epoch checks.
            onAbandon()
            cap.onAbandon(manual)
            child.cancel()
        }
        try {
            val result = withTimeoutOrNull(
                budgetMs.coerceAtLeast(1L)
            ) { child.await() }
            if (result == null && !child.isCompleted) {
                abandon()
                throw java.util.concurrent.TimeoutException(
                    "$what timed out (cancellation sent; " +
                        "a blocking call inside the source " +
                        "may still be running, its result " +
                        "will be discarded)"
                )
            }
            if (!guard.accept(generation)) {
                throw java.util.concurrent.TimeoutException(
                    "$what timed out (late result discarded)"
                )
            }
            @Suppress("UNCHECKED_CAST")
            return result as T
        } catch (e: CancellationException) {
            if (!child.isCompleted) abandon()
            throw e
        }
    }

    /**
     * Stage bound (row 184, source endless loading): every
     * bridge call — the one choke point search/browse/
     * details/episodes/videos all pass — is hard-bounded,
     * so a source that hangs in its own code (own client,
     * parse loop, sequential calls) fails with a plain
     * timeout instead of spinning forever. Manual gets
     * longer (a real 429 wait may ride inside); the
     * source client's callTimeout kills the actual HTTP
     * call underneath. Timeout surfaces as
     * TimeoutException -> "The site took too long to
     * answer" (PlainWords).
     */
    private suspend fun <T> bounded(
        manual: Boolean,
        manualMs: Long = 60_000L,
        backgroundMs: Long = 45_000L,
        sourceId: Long = 0L,
        onAbandon: () -> Unit = {},
        block: suspend () -> T
    ): T = abandonable(
        sourceId,
        if (manual) manualMs else backgroundMs,
        "source stage",
        onAbandon,
        manual = manual
    ) { block() }

    /** Patch 4: learn the real website host from
     *  catalog result URLs (placeholder-baseUrl
     *  sources state no site). Identity-keyed in
     *  SourceDomain; poster URLs never passed. */
    private fun learnWebsite(
        source: AnimeCatalogueSource,
        animes: List<SAnime>
    ) {
        if (animes.isEmpty()) return
        runCatching {
            SourceDomain.learnWebsiteFromCatalog(
                source.id, animes.map { it.url }
            )
        }
    }

    /** Search a loaded source by title. Returns the matching shows. */
    suspend fun search(
        source: AnimeCatalogueSource,
        query: String,
        manual: Boolean = false
    ): List<SAnime> =
        bounded(manual, sourceId = source.id) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) {
                    val page: AnimesPage = source.getSearchAnime(1, query, AnimeFilterList(emptyList()))
                    learnWebsite(source, page.animes)
                    page.animes
                }
            }
        }

    /** First page of a source's Popular catalogue. Used by the
     *  self-test's fairness fallback (an empty probe search is not
     *  proof a source is broken) — see SourceSelfTest. */
    suspend fun popular(
        source: AnimeCatalogueSource,
        manual: Boolean = false
    ): List<SAnime> =
        bounded(manual, sourceId = source.id) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) {
                    source.getPopularAnime(1).animes
                        .also { learnWebsite(source, it) }
                }
            }
        }

    /** First page of a source's Latest catalogue (same fallback). */
    suspend fun latest(
        source: AnimeCatalogueSource,
        manual: Boolean = false
    ): List<SAnime> =
        bounded(manual, sourceId = source.id) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) {
                    source.getLatestUpdates(1).animes
                        .also { learnWebsite(source, it) }
                }
            }
        }

    /**
     * One browse page (Popular / Latest / in-source search)
     * for the source's own catalogue screen (1.22.2). That
     * screen used to call the extension directly from a
     * LaunchedEffect — the MAIN thread — so a source doing
     * synchronous network died with
     * NetworkOnMainThreadException ("app tried to load this
     * the wrong way") and also bypassed the rate gate.
     * Aniyomi always calls catalogue methods off-main; now
     * browse does too, manual: straight to the extension
     * like Aniyomi, never queued or cooldown-blocked.
     */
    suspend fun browsePage(
        source: AnimeCatalogueSource,
        page: Int,
        query: String?,
        latest: Boolean
    ): AnimesPage =
        bounded(manual = true, sourceId = source.id) {
            SourceRateGate.run(source, manual = true) {
                withContext(Dispatchers.IO) {
                    when {
                        !query.isNullOrBlank() ->
                            source.getSearchAnime(page, query, source.getFilterList())
                        latest -> source.getLatestUpdates(page)
                        else -> source.getPopularAnime(page)
                    }.also { learnWebsite(source, it.animes) }
                }
            }
        }

    /** Episodes for a show the caller already holds as an [SAnime].
     *  [manual] when the viewer opened the show; background
     *  (matcher, self-test, downloads) leaves it false and yields. */
    suspend fun episodes(
        source: AnimeCatalogueSource,
        anime: SAnime,
        manual: Boolean = false
    ): List<SEpisode> =
        bounded(manual, sourceId = source.id) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) {
                    // Season-aware dedupe at the one choke
                    // point (AnimeNest listed the same
                    // episode more than once; only the
                    // AniList-anchored Details list deduped,
                    // so the source's own episode page and
                    // the player's next-episode walk still
                    // saw the duplicates). Identity is
                    // season + number + stated language/type
                    // variant — see dedupeEpisodes.
                    dedupeEpisodes(source.getEpisodeList(anime))
                }
            }
        }

    /** Episodes for a show (by its source URL). */
    suspend fun episodes(source: AnimeCatalogueSource, animeUrl: String): List<SEpisode> {
        val anime = SAnime.create().apply { url = animeUrl }
        return episodes(source, anime)
    }

    /** Full details for a show, from the source itself.
     *  [manual] when the viewer opened the show. */
    suspend fun details(
        source: AnimeCatalogueSource,
        anime: SAnime,
        manual: Boolean = false
    ): SAnime =
        bounded(manual, sourceId = source.id) {
        SourceRateGate.run(source, manual) {
        withContext(Dispatchers.IO) {
            val detailed = source.getAnimeDetails(anime)
            // Same guard as the host's getAnimeDetails, at the
            // bridge choke point: a source that OVERRIDES
            // getAnimeDetails (bypassing the host default) can
            // still hand back a url-less result, and the caller's
            // next step (episodes) would build from an empty url.
            if (detailed.url.isBlank()) detailed.url = anime.url
            detailed
        }
        }
        }

    /**
     * One hoster whose video fetch failed while others answered
     * (1.22.9, row 84): before this, a partial failure was
     * silently dropped — if the soft-sub hoster timed out on
     * the TV, hard-sub simply became the first link and nothing
     * anywhere said why. [hosterName] is the source's own name
     * for that server (often carries SUB / DUB / H-SUB, which
     * the player parses to name the type); [detail] is the
     * full failure text for Diagnostics.
     */
    data class DroppedHoster(
        val hosterName: String,
        val detail: String
    )

    // Dropped hosters from the most recent videos() call per
    // source+episode, consumed once by the caller that asked
    // (the player's resolver / session loader) so it can name
    // them in the on-screen note + Diagnostics. Keyed, not a
    // single slot: a next-episode prefetch resolving beside a
    // manual play must not steal or overwrite its record.
    private val droppedByKey =
        ConcurrentHashMap<String, List<DroppedHoster>>()

    private fun droppedKey(
        source: AnimeCatalogueSource,
        episode: SEpisode
    ): String = "${source.id}|${episode.url}"

    /** Take (and clear) the dropped-hosters record the last
     *  [videos] call for this source+episode left behind. */
    fun takeDropped(
        source: AnimeCatalogueSource,
        episode: SEpisode
    ): List<DroppedHoster> =
        droppedByKey.remove(droppedKey(source, episode)).orEmpty()

    /**
     * Every hoster failed: ONE error naming ALL of them with
     * each one's plain reason (the old road threw only the
     * first failure, so a Hindi-Dub hoster dying behind a
     * hard-sub timeout was invisible). Causes ride as
     * suppressed for Diagnostics' full chain.
     */
    class AllHostersFailedException(
        message: String,
        causes: List<Throwable>
    ) : Exception(message, causes.firstOrNull()) {
        init {
            causes.drop(1).forEach { addSuppressed(it) }
        }
    }

    // Background drain for Quality-on-open: pending hosters
    // extract serially here (never in parallel, never
    // upfront) and park their videos in [lateByKey]; the
    // next resolve of the same episode (retry, switch back)
    // merges them instead of refetching, and [lateArrivals]
    // lets the playing screen merge them into Quality LIVE,
    // so a lazy-only Dub is reachable by hand the moment
    // Quality opens.
    private val fillScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Parked answers live 5 minutes (reviewer P1): a signed
     *  URL parked indefinitely is a dead link waiting to be
     *  merged as if fresh. */
    private const val LATE_TTL_MS = 5 * 60_000L

    private class Parked(
        val videos: List<Video>,
        val dropped: List<DroppedHoster>,
        val atMs: Long
    )

    private val lateByKey = ConcurrentHashMap<String, Parked>()

    /** Dedupe keys of videos a resolve already RETURNED, per
     *  source+episode (reviewer P1): a pending hoster drained
     *  for Quality must not park a copy of what the viewer
     *  already has. Same 5-minute life. */
    private val returnedByKey =
        ConcurrentHashMap<String, Pair<Set<String>, Long>>()

    /** One hoster's late answer, for the playing screen's
     *  live Quality merge. [seq] is monotone so a collector
     *  can tell a replayed arrival from a new one. */
    data class LateArrival(
        val seq: Long,
        val sourceId: Long,
        val sourceName: String,
        val episodeUrl: String,
        val hosterName: String,
        val videos: List<Video>,
        val dropped: List<DroppedHoster> = emptyList(),
        val atMs: Long
    )

    private val lateSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val _lateArrivals = MutableSharedFlow<LateArrival>(
        replay = 16, extraBufferCapacity = 16
    )
    val lateArrivals: SharedFlow<LateArrival> =
        _lateArrivals.asSharedFlow()

    /** Bridge dedupe identity (reviewer P1): URL + title is
     *  not enough — the same stream carrying Hindi subs and
     *  the same stream carrying none (or a different dub
     *  audio file) are different choices, so the subtitle/
     *  audio track signature rides in the key. */
    internal fun videoDedupeKey(video: Video): String {
        fun tracks(list: List<eu.kanade.tachiyomi.animesource.model.Track>) =
            list.map { "${it.lang.lowercase()}=${it.url}" }
                .sorted().joinToString(",")
        return video.videoUrl + "|" + video.videoTitle +
            "|sub:" + tracks(video.subtitleTracks) +
            "|aud:" + tracks(video.audioTracks)
    }

    private fun pruneLate(now: Long = System.currentTimeMillis()) {
        lateByKey.entries.removeIf { now - it.value.atMs > LATE_TTL_MS }
        returnedByKey.entries.removeIf { now - it.value.second > LATE_TTL_MS }
        if (lateByKey.size > 32) {
            // Oldest out first, never a wholesale clear that
            // drops the answer just parked for this episode.
            lateByKey.entries.sortedBy { it.value.atMs }
                .take(lateByKey.size - 32)
                .forEach { lateByKey.remove(it.key) }
        }
    }

    private fun parkLate(
        key: String,
        source: AnimeCatalogueSource,
        episode: SEpisode,
        outcome: HosterOutcome
    ) {
        val now = System.currentTimeMillis()
        pruneLate(now)
        val returned = returnedByKey[key]
            ?.takeIf { now - it.second <= LATE_TTL_MS }?.first
            .orEmpty()
        // Local-proxy placeholder URLs are rewritten BEFORE
        // parking/publishing, exactly as the resolve road
        // does — a late link merged live must play, not
        // carry a placeholder into the player.
        val fresh = outcome.videos
            .filter { videoDedupeKey(it) !in returned }
            .let { candidates ->
                if (candidates.isEmpty()) candidates else
                    LocalProxyServers.startAndRewrite(
                        createServer = {
                            (source as? AnimeHttpSource)
                                ?.createHttpServer()
                        },
                        videos = candidates
                    )
            }
            .filter { videoDedupeKey(it) !in returned }
        if (fresh.isNotEmpty() || outcome.dropped.isNotEmpty()) {
            lateByKey.merge(
                key, Parked(fresh, outcome.dropped, now)
            ) { old, add ->
                Parked(
                    (old.videos + add.videos)
                        .distinctBy { videoDedupeKey(it) },
                    (old.dropped + add.dropped).distinctBy {
                        it.hosterName + "|" + it.detail
                    },
                    add.atMs
                )
            }
        }
        if (fresh.isNotEmpty() || outcome.dropped.isNotEmpty()) {
            _lateArrivals.tryEmit(
                LateArrival(
                    seq = lateSeq.incrementAndGet(),
                    sourceId = source.id,
                    sourceName = source.name,
                    episodeUrl = episode.url,
                    hosterName = outcome.hosterName,
                    videos = fresh,
                    dropped = outcome.dropped,
                    atMs = now
                )
            )
        }
    }

    /**
     * Hosters a serial resolve did NOT extract yet (lazy
     * on-demand extraction): playback starts on the first
     * server that answers, and the rest wait here — unfetched,
     * so no parallel extraction hammers the source (the
     * AnimeX-proven serial shape) and no signed link ages
     * while it waits. They are extracted one by one, in
     * order, only when the viewer opens Quality
     * ([fetchRemaining]) or the self-test walks past a dead
     * server ([fetchNextPending]); each answer parks +
     * publishes through [parkLate], so Quality merges it
     * live and the failover ladder gains it. 30-minute life:
     * nothing here is a fetched link yet, only the source's
     * own server list for this episode.
     */
    private class PendingHosters(
        val source: AnimeCatalogueSource,
        val episode: SEpisode,
        hosters: List<Hoster>,
        val atMs: Long,
        val primaryType: String = ""
    ) {
        private val queue =
            StreamWalkPolicy.PendingQueue(hosters)
        val draining = java.util.concurrent.atomic.AtomicBoolean(false)
        @Volatile var drainJob: kotlinx.coroutines.Job? = null
        // Quality opened while the behind-playback auto
        // drain was still in its start delay: expedite.
        @Volatile var drainExpedite: Boolean = false
        @Volatile var drainManualOpen: Boolean = false

        fun pop(): Hoster? = queue.pop()

        fun remove(hoster: Hoster): Boolean =
            queue.remove(hoster)

        /** Take one named pending server for a hand
         *  pick (first match; duplicate names stay
         *  pending one by one). */
        fun removeByName(name: String): Hoster? {
            val hoster = queue.snapshot().firstOrNull {
                it.hosterName.equals(name, ignoreCase = true)
            } ?: return null
            return if (queue.remove(hoster)) hoster else null
        }

        /** Cancel-before-outcome restore (1.22.46):
         *  the in-flight server goes back pending,
         *  never lost; extracted/dropped servers are
         *  consumed and never restored. */
        fun restoreFront(hoster: Hoster) =
            queue.restoreFront(hoster)

        fun snapshot(): List<Hoster> = queue.snapshot()

        fun isEmpty(): Boolean = queue.isEmpty()
    }

    private val pendingByKey =
        ConcurrentHashMap<String, PendingHosters>()

    private const val PENDING_TTL_MS = 30 * 60_000L

    /** Per-server budget when Quality asks for the rest:
     *  generous (a proven-slow server answers ~35 s) but
     *  serial, so one dead server delays only the rows
     *  behind it, never playback. */
    private const val REMAINING_HOSTER_BUDGET_MS =
        StreamWalkPolicy.REMAINING_HOSTER_MS

    private fun storePending(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        remaining: List<Hoster>,
        primaryType: String = ""
    ) {
        val key = droppedKey(source, episode)
        if (remaining.isEmpty()) {
            pendingByKey.remove(key)
            return
        }
        if (pendingByKey.size > 32) {
            pendingByKey.entries
                .sortedBy { it.value.atMs }
                .take(pendingByKey.size - 32)
                .forEach { pendingByKey.remove(it.key, it.value) }
        }
        pendingByKey[key] = PendingHosters(
            source, episode,
            interleaveByKind(remaining),
            System.currentTimeMillis(),
            primaryType
        )
    }

    private fun livePending(key: String): PendingHosters? {
        val pending = pendingByKey[key] ?: return null
        if (System.currentTimeMillis() - pending.atMs >
            PENDING_TTL_MS
        ) {
            pendingByKey.remove(key, pending)
            return null
        }
        return pending
    }

    /** One hoster, failures as an outcome (never thrown):
     *  the serial walk and the Quality drain both continue
     *  past a dead server instead of dying with it. Caller
     *  cancellation still propagates. */
    private suspend fun fetchHosterGuarded(
        source: AnimeCatalogueSource,
        hoster: Hoster,
        budgetMs: Long,
        expandAuto: Boolean = false,
        manual: Boolean = false,
        abandonManual: Boolean = manual
    ): HosterOutcome = try {
        fetchHoster(
            source, hoster, budgetMs, expandAuto, manual,
            abandonManual
        )
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        HosterOutcome(
            hoster.hosterName, emptyList(),
            listOf(
                DroppedHoster(hoster.hosterName, t.stackTraceToString())
            ),
            listOf(t)
        )
    }

    /**
     * The viewer opened Quality: extract the servers the
     * serial resolve left pending, ONE at a time, merging
     * each answer live through [lateArrivals] (and parking
     * it for a re-resolve). No-op when nothing is pending
     * or a drain is already running — reopening Quality
     * never restarts extraction.
     */
    fun fetchRemaining(
        sourceId: Long, episodeUrl: String,
        preferredType: String? = null,
        // Show identity for a door this drain records
        // (reviewer P1): the player adopts only its
        // own show's door.
        mediaId: Int? = null,
        // Quality-open drain (viewer's hand): not
        // blocked by a background-origin breaker.
        manualOpen: Boolean = false,
        // Behind-playback auto drain starts after a
        // short delay so first playback is stable;
        // opening Quality expedites it.
        autoDelayMs: Long = 0L
    ) {
        val key = "$sourceId|$episodeUrl"
        val pending = livePending(key) ?: return
        if (manualOpen) {
            pending.drainExpedite = true
            pending.drainManualOpen = true
        }
        if (!pending.draining.compareAndSet(false, true)) return
        pending.drainJob = fillScope.launch {
            try {
                if (autoDelayMs > 0 && !manualOpen) {
                    var waited = 0L
                    while (waited < autoDelayMs &&
                        !pending.drainExpedite
                    ) {
                        delay(500L)
                        waited += 500L
                    }
                }
                // Lane isolation: the automatic drain
                // rides the BACKGROUND lane — any open
                // breaker stops it instantly, strikes
                // are background origin, and it never
                // consumes the first manual try. The
                // Quality-open drain is the viewer's
                // hand: a background-origin breaker does
                // not block it (manual-strike still
                // does). Pending rows stay tappable.
                val breakerBlocks = if (
                    pending.drainManualOpen
                ) {
                    SourceRateGate
                        .manualBreakerRemainingSeconds(
                            pending.source
                        ) > 0
                } else {
                    SourceRateGate.breakerRemainingSeconds(
                        pending.source
                    ) > 0
                }
                if (breakerBlocks) {
                    return@launch
                }
                // Drain bounds: 60s total, at most 8
                // hosters, 18s each; stops when Quality
                // closes (cancelDrain — a hand pick in
                // flight is NOT the drain and is not
                // stopped by it). Only challenge/429
                // siblings are RETAINED pending; every
                // other failure's siblings drain and get
                // their try. Same-side servers first;
                // other-side rows still arrive for a hand
                // pick, after same-side — no auto road
                // plays them.
                var roundStartedAt =
                    System.currentTimeMillis()
                var drainRound = 1
                // Epoch at drain start (1.22.46): a
                // newer resolve for this episode
                // supersedes this drain — its late
                // park/breaker side-effects are then
                // rejected and the drain stops.
                val epoch = resolveEpochs.current(key)
                fun live(): Boolean =
                    epoch == 0L || epochLive(key, epoch)
                val wantSide = StreamWalkPolicy.sideOf(
                    preferredType ?: pending.primaryType
                )
                val retainedDomains = mutableSetOf<String>()
                var extracted = 0
                while (true) {
                    if (!live()) break
                    val elapsed =
                        System.currentTimeMillis() -
                            roundStartedAt
                    val ordered = pending.snapshot()
                        .withIndex()
                        .sortedWith(
                            compareBy<IndexedValue<Hoster>> {
                                val side = StreamWalkPolicy
                                    .sideOf(statedTypeOf(it.value))
                                if (wantSide.isBlank() ||
                                    side.isBlank() ||
                                    side == wantSide
                                ) 0 else 1
                            }.thenBy { it.index }
                        ).map { it.value }
                    val next = ordered.firstOrNull { hoster ->
                        StreamWalkPolicy.drainDecision(
                            domainKeyOf(pending.source, hoster),
                            retainedDomains, elapsed, extracted
                        ) == StreamWalkPolicy.DrainDecision.TRY
                    }
                    if (next == null) {
                        // The 8-hoster / 60s cap CONTINUES
                        // into another bounded round, it
                        // never hides the rest (1.22.54):
                        // Gotaku's several servers all
                        // arrive behind playback. Retained
                        // challenge/429 siblings and an
                        // empty queue still stop plainly.
                        val capHit = extracted >=
                            StreamWalkPolicy.DRAIN_MAX_HOSTERS ||
                            elapsed >=
                            StreamWalkPolicy.DRAIN_TOTAL_MS
                        if (capHit && ordered.isNotEmpty() &&
                            drainRound <
                            StreamWalkPolicy.DRAIN_MAX_ROUNDS &&
                            ordered.any { hoster ->
                                domainKeyOf(
                                    pending.source, hoster
                                ) !in retainedDomains
                            }
                        ) {
                            drainRound++
                            extracted = 0
                            roundStartedAt =
                                System.currentTimeMillis()
                            continue
                        }
                        break
                    }
                    if (!pending.remove(next)) continue
                    val budget = minOf(
                        REMAINING_HOSTER_BUDGET_MS,
                        StreamWalkPolicy.DRAIN_TOTAL_MS - elapsed
                    ).coerceAtLeast(1_000L)
                    // Restore-on-cancel (1.22.46 P1-D):
                    // the in-flight server was removed
                    // above; if the drain is cancelled
                    // (Quality closed) or the gate
                    // throws before an outcome exists,
                    // it goes BACK pending — the old
                    // shape lost it for good. An
                    // outcome (extracted or dropped
                    // for cause) consumes it.
                    val drainAttemptStartedAt =
                        System.currentTimeMillis()
                    val outcome = try {
                        SourceRateGate.run(
                            pending.source, manual = false,
                            road = SourceRateGate.Road.STREAM,
                            clearOnSuccess = false,
                            sideEffectGuard = { live() },
                            breakerManualTry =
                                pending.drainManualOpen
                        ) {
                            fetchHosterGuarded(
                                pending.source, next, budget,
                                expandAuto = true,
                                manual = true,
                                abandonManual = false
                            )
                        }
                    } catch (e: CancellationException) {
                        pending.restoreFront(next)
                        throw e
                    } catch (t: Throwable) {
                        // Gate refusal (breaker) before an
                        // outcome: restore and stop the
                        // drain plainly — pending rows stay
                        // tappable for a hand pick.
                        pending.restoreFront(next)
                        break
                    }
                    extracted++
                    noteAttemptTiming(
                        pending.source.name,
                        "Quality drain ${next.hosterName}",
                        System.currentTimeMillis() -
                            drainAttemptStartedAt,
                        if (outcome.videos.isNotEmpty()) {
                            "ok ${outcome.videos.size} videos"
                        } else {
                            "no videos"
                        }
                    )
                    if (outcome.videos.isNotEmpty()) {
                        // Success beside a 429 video never
                        // strikes and never retains siblings.
                        SourceRateGate.noteStreamSuccess(
                            pending.source
                        ) { live() }
                    } else {
                        if (drainRetainsOf(outcome.errors)) {
                            retainedDomains +=
                                domainKeyOf(pending.source, next)
                        }
                        SourceRateGate.notePossibleRateLimit(
                            pending.source, outcome.errors,
                            manualOrigin = false
                        ) { live() }
                    }
                    // Quality-drain door: a pending server
                    // (the Dub side a viewer came to pick)
                    // failing on a second domain's check
                    // records the same Unlock video server
                    // door as the play road; it surfaces
                    // when the panel closes, beside the
                    // still-playing picture. 429 = no door:
                    // judged over the WHOLE outcome before
                    // any door is recorded — one error's
                    // marker must not earn a door while a
                    // sibling error is the rate limit that
                    // says stop (reviewer P1).
                    val drainDoor = unlockDoorCandidate(
                        next, outcome.errors,
                        outcome.dropped.map { it.detail }
                    )
                    if (live() && drainDoor != null) {
                        val facts = doorFactsOf(next)
                        SourceWebUnlock.noteVideoServerDoor(
                            pending.source,
                            pending.episode.episode_number
                                .toInt(),
                            evidence = null,
                            rateLimited = false,
                            mediaId = mediaId,
                            episodeUrl = pending.episode.url,
                            hosterType = facts.first,
                            hosterLanguage = facts.second,
                            resolution = facts.third,
                            targetUrl = drainDoor.second,
                            hostOverride = drainDoor.first
                        )
                    }
                    if (live()) {
                        parkLate(
                            key, pending.source,
                            pending.episode, outcome
                        )
                    }
                    if (outcome.videos.isEmpty() &&
                        SourceRateGate.breakerRemainingSeconds(
                            pending.source
                        ) > 0
                    ) {
                        break
                    }
                }
            } finally {
                pending.draining.set(false)
                pending.drainJob = null
                if (pending.isEmpty()) {
                    pendingByKey.remove(key, pending)
                }
            }
        }
    }

    /** Quality panel closed: stop the DRAIN between
     *  servers (an in-flight drain extraction is
     *  cancelled/abandoned, its late answer discarded,
     *  the server restored pending). A manual pending
     *  pick ([fetchPendingManual]) is not the drain:
     *  closing the panel does not stop it. Pending
     *  servers stay pending for the next open. */
    fun cancelDrain(sourceId: Long, episodeUrl: String) {
        livePending("$sourceId|$episodeUrl")
            ?.drainJob?.cancel()
    }

    /** Names of the servers still pending for this
     *  episode (skipped/untried by the walk, retained
     *  behind the Quality drain) — the Quality panel
     *  shows them as tappable rows. Order is pending
     *  order; duplicates collapse to one row (picking
     *  it takes the first, the next same-named row
     *  reappears on refresh). */
    fun pendingServerNames(
        sourceId: Long, episodeUrl: String
    ): List<String> =
        livePending("$sourceId|$episodeUrl")
            ?.snapshot()
            ?.map { it.hosterName.trim() }
            ?.filter { it.isNotBlank() }
            ?.distinctBy { it.lowercase() }
            .orEmpty()

    /**
     * The viewer's hand pick of ONE pending/skipped
     * server from Quality: a real manual extraction of
     * exactly that server, 18s budget, bypassing the
     * walk's domain gate and the Sub/Dub non-crossing
     * gate entirely (the hand pick always works). The
     * drain yields to it (cancelled first, its
     * in-flight server restored pending — extraction
     * stays serial, never parallel against one source);
     * closing the panel stops the drain, never this
     * pick. A manual-strike breaker still refuses
     * plainly; a background-only strike does not block
     * this first manual try. Returns the server's
     * videos (empty when it failed — the failure parks
     * as a dropped row through [lateArrivals]), or null
     * when the named server is no longer pending.
     */
    suspend fun fetchPendingManual(
        sourceId: Long,
        episodeUrl: String,
        hosterName: String,
        mediaId: Int? = null
    ): List<Video>? {
        val key = "$sourceId|$episodeUrl"
        val pending = livePending(key) ?: return null
        // Drain yields: serial extraction, hand pick
        // first. The drain's in-flight server is
        // restored pending by its cancel path.
        pending.drainJob?.let { job ->
            job.cancel()
            withTimeoutOrNull(5_000L) { job.join() }
        }
        val epoch = resolveEpochs.current(key)
        fun live(): Boolean =
            epoch == 0L || epochLive(key, epoch)
        var taken: Hoster? = null
        val outcome = try {
            SourceRateGate.run(
                pending.source, manual = true,
                road = SourceRateGate.Road.STREAM,
                clearOnSuccess = false,
                sideEffectGuard = { live() }
            ) {
                val hoster = pending.removeByName(hosterName)
                    ?: return@run null
                taken = hoster
                withContext(Dispatchers.IO) {
                    fetchHosterGuarded(
                        pending.source, hoster,
                        StreamWalkPolicy.MANUAL_PENDING_MS,
                        manual = true
                    )
                }
            }
        } catch (t: Throwable) {
            // Breaker refusal / cancellation before an
            // outcome: the server goes back pending,
            // never lost.
            taken?.let { pending.restoreFront(it) }
            throw t
        } ?: return null
        if (outcome.videos.isEmpty()) {
            SourceRateGate.notePossibleRateLimit(
                pending.source, outcome.errors,
                manualOrigin = true
            ) { live() }
            // Challenge evidence on a hand pick records
            // the same Unlock-video-server door shape as
            // the drain: marker road first, else
            // host-synthesised from this server's exact
            // embed/file URL. 429 = no door.
            val pickDoor = unlockDoorCandidate(
                taken!!, outcome.errors,
                outcome.dropped.map { it.detail }
            )
            if (live() && pickDoor != null) {
                val facts = doorFactsOf(taken!!)
                SourceWebUnlock.noteVideoServerDoor(
                    pending.source,
                    pending.episode.episode_number.toInt(),
                    evidence = null,
                    rateLimited = false,
                    mediaId = mediaId,
                    episodeUrl = pending.episode.url,
                    hosterType = facts.first,
                    hosterLanguage = facts.second,
                    resolution = facts.third,
                    targetUrl = pickDoor.second,
                    hostOverride = pickDoor.first
                )
            }
        } else {
            // Success beside a 429 video never strikes.
            SourceRateGate.noteStreamSuccess(
                pending.source
            ) { live() }
        }
        val rewritten = if (outcome.videos.isEmpty()) {
            outcome.videos
        } else {
            LocalProxyServers.startAndRewrite(
                createServer = {
                    (pending.source as? AnimeHttpSource)
                        ?.createHttpServer()
                },
                videos = outcome.videos
            )
        }
        if (live()) {
            parkLate(
                key, pending.source, pending.episode,
                HosterOutcome(
                    outcome.hosterName, rewritten,
                    outcome.dropped, outcome.errors
                )
            )
        }
        if (pending.isEmpty()) {
            pendingByKey.remove(key, pending)
        }
        return rewritten
    }

    /**
     * Extract exactly the NEXT pending server, serially —
     * the self-test's walk past a dead link (one server,
     * one language at a time, short budget, stop at the
     * first playable stream). Returns that server's videos
     * (empty when it failed — the caller may ask for the
     * next), or null when no pending server remains. The
     * answer also parks/publishes like a Quality drain, so
     * a coincidentally playing episode gains it too.
     */
    suspend fun fetchNextPending(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        budgetMs: Long = 12_000L,
        manual: Boolean = false
    ): List<Video>? {
        val key = droppedKey(source, episode)
        val pending = livePending(key) ?: return null
        // The self-test road respects the stream breaker
        // BEFORE popping a server (background lane: the
        // full cooldown binds, the manual first try is
        // never consumed here), and notes a real 429 it
        // meets as a background-origin strike.
        SourceRateGate.breakerRemainingSeconds(source)
            .takeIf { it > 0 }
            ?.let {
                throw SourceRateLimitedException(
                    it, statedBySite = false
                )
            }
        val epoch = resolveEpochs.current(key)
        fun live(): Boolean =
            epoch == 0L || epochLive(key, epoch)
        // Restore-on-cancel (1.22.46 P1-D): pop is
        // not consumption until an outcome exists.
        var taken: Hoster? = null
        val outcome = try {
            // Self-test road: background lane always —
            // never consumes the manual first try.
            SourceRateGate.run(
                source, manual = false,
                road = SourceRateGate.Road.STREAM,
                clearOnSuccess = false,
                sideEffectGuard = { live() }
            ) {
                val hoster = pending.pop()
                    ?: return@run null
                taken = hoster
                withContext(Dispatchers.IO) {
                    fetchHosterGuarded(
                        source, hoster, budgetMs,
                        manual = false
                    )
                }
            }
        } catch (t: Throwable) {
            taken?.let { pending.restoreFront(it) }
            throw t
        } ?: run {
            pendingByKey.remove(key, pending)
            return null
        }
        if (outcome.videos.isEmpty()) {
            // Self-test road: background-origin strike,
            // never blocks the first manual Play.
            SourceRateGate.notePossibleRateLimit(
                source, outcome.errors,
                manualOrigin = false
            ) { live() }
        } else {
            // Success beside a 429 video never strikes.
            SourceRateGate.noteStreamSuccess(source) { live() }
        }
        val rewritten = if (outcome.videos.isEmpty()) {
            outcome.videos
        } else {
            LocalProxyServers.startAndRewrite(
                createServer = {
                    (source as? AnimeHttpSource)?.createHttpServer()
                },
                videos = outcome.videos
            )
        }
        if (live()) {
            parkLate(
                key, source, episode,
                HosterOutcome(
                    outcome.hosterName, rewritten,
                    outcome.dropped, outcome.errors
                )
            )
        }
        if (pending.isEmpty()) pendingByKey.remove(key, pending)
        return rewritten
    }

    /**
     * Resolve an episode to playable videos — SERIAL, lazy
     * on-demand server extraction. Servers are tried ONE at
     * a time, preferred/first first (a carried preferred
     * video, then the viewer's preferred type/language,
     * non-lazy ahead of lazy, source order otherwise); the
     * first server that answers playable videos ends the
     * resolve and playback starts. The servers behind it
     * are NOT extracted upfront or in parallel — they wait
     * pending ([PendingHosters]) until the viewer opens
     * Quality ([fetchRemaining] merges them live) or the
     * self-test walks to the next one ([fetchNextPending]).
     * A failed server is named in [takeDropped] and the
     * walk moves to the next; only when every tried server
     * failed (or the deadline cut the walk) does this throw
     * [AllHostersFailedException] naming each tried server
     * and its plain reason. This is the AnimeX-proven shape:
     * one extraction at a time never hammers a source into
     * rate-limiting or a challenge page.
     */
    suspend fun videos(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        manual: Boolean = true,
        // Extended budget without manual gate treatment:
        // the self-test (background, yields) still owes a
        // proven-slow hoster its full floor before judging.
        extendedBudget: Boolean = manual,
        // What the viewer prefers, when the caller knows
        // (Settings sub-type / intent language): that
        // server is tried first in the serial walk.
        preferredType: String? = null,
        preferredLanguage: String? = null,
        // Self-test probe: a short total budget for the
        // first walk; untried servers stay pending for
        // fetchNextPending's one-at-a-time continuation.
        probeBudgetMs: Long? = null,
        // Auto-failover type gate (1.22.46): when true
        // and every hoster states the other Sub/Dub
        // side, extraction is skipped BEFORE any
        // server is tried (hoster-name evidence, not
        // only extracted video titles). Manual
        // exclusive picks pass false — hand pick
        // always works.
        autoTypeGate: Boolean = false,
        // Unlock-door road (reviewer P1): ONLY the
        // player's own play/switch roads record a
        // video-server door. Downloads (manual=true
        // for the rate gate) and the source self-test
        // pass false — their failure must never surface
        // as a door in whatever episode is playing.
        recordDoor: Boolean = false,
        // Show identity carried into the door so the
        // player adopts only its own show's door.
        doorMediaId: Int? = null
    ): List<Video> {
        // Resolve epoch (1.22.46 P1-E): this resolve
        // supersedes any earlier one for the same
        // source+episode; abandonment supersedes
        // this one. Late side-effects check it.
        val epochKey = droppedKey(source, episode)
        val epoch = resolveEpochs.begin(epochKey)
        fun live(): Boolean = epochLive(epochKey, epoch)
        // Manual by default (the viewer's Play tap goes
        // straight through); prefetch, the self-test and
        // downloads pass manual = false and yield.
        // Lane isolation: the self-test probe road rides
        // the background lane even when viewer-tapped —
        // it never consumes the first manual try and
        // never starves manual foreground headroom.
        return bounded(
            manual && probeBudgetMs == null,
            // Budgets fit: manual walk total 60s <
            // bridge 63s < player attempt 64s; background
            // walk 24s < bridge 27s < player 28s; the
            // self-test probe keeps its own short budget
            // plus merge room on either road.
            manualMs = probeBudgetMs?.plus(3_000L)
                ?: StreamWalkPolicy.BRIDGE_MANUAL_MS,
            backgroundMs = probeBudgetMs?.plus(3_000L)
                ?: StreamWalkPolicy.BRIDGE_BACKGROUND_MS,
            sourceId = source.id,
            onAbandon = { resolveEpochs.invalidate(epochKey) }
        ) {
        try {
        // Stage words only when this road is actually
        // blocked: a background strike does not block
        // the first manual Play, so no rate-limited
        // line is shown for it.
        (if (manual && probeBudgetMs == null) {
            SourceRateGate.manualBreakerRemainingSeconds(source)
        } else {
            SourceRateGate.breakerRemainingSeconds(source)
        }).takeIf { it > 0 }
            ?.let {
                setResolveStage(
                    StreamWalkPolicy.stageRateLimited(it),
                    manual
                )
            }
        SourceRateGate.run(
            source, manual && probeBudgetMs == null,
            road = SourceRateGate.Road.STREAM,
            // Breaker clear is explicit below, only
            // on a playable answer from a live epoch
            // (an empty result must not clear it, and
            // a superseded child must not either).
            clearOnSuccess = false,
            sideEffectGuard = { live() }
        ) {
            val result = withContext(Dispatchers.IO) {
                videosOnIo(
                    source, episode, manual, extendedBudget,
                    preferredType, preferredLanguage,
                    probeBudgetMs, epochKey, epoch,
                    autoTypeGate
                )
            }
            val key = epochKey
            // Merge anything an earlier Quality drain parked —
            // only inside its 5-minute life.
            pruneLate()
            val parked = lateByKey.remove(key)
                ?.takeIf {
                    System.currentTimeMillis() - it.atMs <= LATE_TTL_MS
                }
            val late = parked?.videos.orEmpty()
            val lateDropped = parked?.dropped.orEmpty()
            val allVideos = (result.videos + late)
                .distinctBy { videoDedupeKey(it) }
                // Source order is the truth (1.22.34 fast
                // restore): only the source's own preferred
                // flag leads; resolution must not reorder
                // what the source handed out. Preferred
                // type/language is a tie-break among these
                // EXTRACTED videos in the player, never a
                // reason to extract a later server first.
                .sortedWith(
                    compareByDescending<Video> { it.preferred }
                )
            val allDropped = (result.dropped + lateDropped)
                .distinctBy { it.hosterName + "|" + it.detail }
            // Second-domain Unlock door: a stream failure
            // whose evidence carries a valid marker host
            // (and is not a 429) records a non-blocking
            // "Unlock video server" door for the player.
            // This is the one choke point every player
            // play/switch road resolves through, so the
            // door survives the domain short-circuit and
            // the failover to the next source that follow
            // — neither is changed by recording it. A
            // dropped server beside a playing one counts
            // too. Player roads only ([recordDoor]:
            // downloads/self-test/prefetch never surface
            // a door), epoch-guarded like every other
            // side effect here. The 429 judgement is
            // computed ONCE over the whole failure and
            // gates BOTH roads in: the dropped-server
            // fallback must not record the door the
            // rate-limited failure just refused
            // (reviewer P1).
            if (recordDoor && live() && !result.typeSkip) {
                val episodeNumber =
                    episode.episode_number.toInt()
                val failure = result.failure
                val failureEvidence = failure?.let {
                    UnlockHostMarker.evidenceOf(it)
                }
                val rateLimited = failure != null &&
                    SourceRateGate.isRateLimited(failure)
                val evidence = UnlockHostMarker.doorEvidence(
                    failureEvidence = failureEvidence,
                    droppedDetails =
                        allDropped.map { it.detail },
                    rateLimited = rateLimited
                )
                if (evidence != null) {
                    // A dropped server beside a playing
                    // one (incl. a parked drain answer)
                    // names its own side in its hoster
                    // name; that stated side wins over
                    // the resolve's facts, so a Dub drain
                    // door is never rewritten as the Sub
                    // default.
                    val dropped = if (
                        evidence == failureEvidence
                    ) {
                        null
                    } else {
                        allDropped.firstOrNull {
                            it.detail == evidence
                        }
                    }
                    val droppedType = dropped?.let {
                        StreamWalkPolicy.statedType(
                            it.hosterName
                        )
                    }.orEmpty()
                    SourceWebUnlock.noteVideoServerDoor(
                        source, episodeNumber, evidence,
                        rateLimited = false,
                        mediaId = doorMediaId,
                        episodeUrl = episode.url,
                        hosterType = droppedType.ifBlank {
                            result.doorHosterType
                        },
                        hosterLanguage = dropped?.let {
                            languageOfText(it.hosterName)
                        } ?: result.doorHosterLanguage,
                        resolution = dropped?.let {
                            Regex(
                                """(\d{3,4})\s*p\b""",
                                RegexOption.IGNORE_CASE
                            ).find(it.hosterName)
                                ?.groupValues?.get(1)
                                ?.toIntOrNull()
                        } ?: result.doorResolution,
                        // Exact failing page when the walk
                        // validated one onto this door's
                        // host (re-validated in the note;
                        // an off-host target is dropped).
                        targetUrl = result.doorTargetUrl
                    )
                } else if (!rateLimited &&
                    result.doorHost != null
                ) {
                    // Host-synthesised door: no marker
                    // was emitted, but a tried hoster
                    // failed on challenge evidence and
                    // its exact embed/file URL names the
                    // video-server page where the check
                    // stands. 429 earns nothing (judged
                    // in the candidate and above).
                    SourceWebUnlock.noteVideoServerDoor(
                        source, episodeNumber,
                        evidence = null,
                        rateLimited = false,
                        mediaId = doorMediaId,
                        episodeUrl = episode.url,
                        hosterType = result.doorHosterType,
                        hosterLanguage =
                            result.doorHosterLanguage,
                        resolution = result.doorResolution,
                        targetUrl = result.doorTargetUrl,
                        hostOverride = result.doorHost
                    )
                } else if (!rateLimited &&
                    UnlockHostMarker.isSessionGateEvidence(
                        listOfNotNull(failureEvidence)
                            .plus(allDropped.map { it.detail })
                            .joinToString("\n")
                    )
                ) {
                    // Watch-session door (1.22.53 Patch
                    // 2, automatic recovery): the
                    // extension says its servers need a
                    // session earned in a WebView on the
                    // site (AniChan shape). That failure
                    // earned no door before — the viewer
                    // hunted Source Settings by hand.
                    // Now the exact door stands in the
                    // player: episode page on the
                    // EFFECTIVE domain (main/mirror/
                    // clone), session earned there,
                    // same episode retried after. 429
                    // earns nothing (judged above and in
                    // the classifier); recording opens
                    // nothing by itself, so no loop.
                    val declared = runCatching {
                        (source as? AnimeHttpSource)
                            ?.getHomeUrl()
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: runCatching {
                            (source as? AnimeHttpSource)
                                ?.baseUrl
                        }.getOrNull()
                    val effective = SourceDomain
                        .effectiveBase(source.id, declared)
                    val sessionTarget = UnlockHostMarker
                        .sessionDoorTarget(
                            effective, episode.url
                        )
                    if (sessionTarget != null) {
                        SourceWebUnlock.noteVideoServerDoor(
                            source, episodeNumber,
                            evidence = null,
                            rateLimited = false,
                            mediaId = doorMediaId,
                            episodeUrl = episode.url,
                            hosterType = result.doorHosterType,
                            hosterLanguage =
                                result.doorHosterLanguage,
                            resolution = result.doorResolution,
                            targetUrl = sessionTarget.second,
                            hostOverride = sessionTarget.first,
                            sessionDoor = true
                        )
                    }
                }
            }
            // Record BEFORE any throw, so the all-failed path's
            // caller can still name every hoster that died.
            // Epoch-guarded (1.22.46): a superseded
            // child's dropped/returned/health writes
            // never overwrite the newer resolve's.
            if (!live()) {
                // fall through to throw/return below
                // with no side-effects applied
            } else if (allDropped.isNotEmpty()) {
                // Cap: callers that never consume (downloads,
                // self-test) must not grow this without bound.
                if (droppedByKey.size > 32) droppedByKey.clear()
                droppedByKey[key] = allDropped
            } else {
                droppedByKey.remove(key)
            }
            if (allVideos.isEmpty()) {
                // Stream health separate from catalog
                // (1.22.44): extraction failing marks the
                // stream road, never the catalog verdict.
                // A type-gate skip is not a stream
                // failure, and a superseded epoch marks
                // nothing (1.22.46).
                if (live() && !result.typeSkip) {
                    SourceHealth.markStreamFailing(
                        source.id,
                        result.failure?.let { plainReason(it) }
                            ?: "no playable videos"
                    )
                }
                result.failure?.let { throw it }
                throw IllegalStateException(
                    "This source gave no playable videos for this episode"
                )
            }
            // Local proxy (HttpServer contract): a source that
            // emitted PLACEHOLDER_URL video/subtitle/audio URLs
            // gets its createHttpServer() started here — the one
            // choke point every road (player, prefetch,
            // downloads, self-test) resolves through — and the
            // placeholder rewritten to the live server URL.
            // No placeholder (every direct-URL source) or no
            // server offered: the list passes through unchanged.
            // The lease lives until the caller releases it by
            // URL (player dispose / source switch / prefetch
            // overwrite; downloads keep theirs — see
            // LocalProxyServers).
            val rewritten = LocalProxyServers.startAndRewrite(
                createServer = {
                    (source as? AnimeHttpSource)?.createHttpServer()
                },
                videos = allVideos
            )
            // What this resolve handed out: a hoster landing
            // a breath later must not park/publish a copy of
            // it as if it were new (reviewer P1).
            if (live()) {
                returnedByKey[key] =
                    rewritten.map { videoDedupeKey(it) }
                        .toSet() to
                        System.currentTimeMillis()
                // Playable answer from the live epoch
                // clears the stream breaker (explicit,
                // epoch-guarded).
                SourceRateGate.noteStreamSuccess(source) {
                    live()
                }
                SourceHealth.markStreamReady(source.id)
                // Pending servers drain automatically
                // behind playback (1.22.54), serial and
                // bounded, same-side first — Quality is
                // complete without waiting in the panel.
                // Other episodes' auto drains stop: one
                // drain road at a time.
                if (recordDoor) {
                    for ((otherKey, other) in pendingByKey) {
                        if (otherKey != key) {
                            other.drainJob?.cancel()
                        }
                    }
                    fetchRemaining(
                    source.id, episode.url,
                    preferredType = preferredType,
                    mediaId = doorMediaId,
                        autoDelayMs = StreamWalkPolicy
                            .DRAIN_AUTO_DELAY_MS
                    )
                }
            }
            rewritten
        }
        } finally {
            // Stage cleared at resolve end (owner only).
            clearResolveStage(manual)
        }
        }
    }

    private class VideosResult(
        val videos: List<Video>,
        val dropped: List<DroppedHoster>,
        val failure: Throwable?,
        // Auto type-gate skip: not a stream failure.
        val typeSkip: Boolean = false,
        // The marker-carrying hoster's stated type /
        // language / resolution (reviewer P1): carried
        // into the Unlock door so the post-unlock retry
        // asks for the same side/quality that failed,
        // never the viewer's Sub default for a Dub door.
        val doorHosterType: String = "",
        val doorHosterLanguage: String = "",
        val doorResolution: Int? = null,
        // Unlock door candidate from the walk itself:
        // marker host, or host-synthesised from the
        // failed hoster's exact embed/file URL on
        // challenge evidence, plus that exact target
        // page when one validated. Null = no door.
        val doorHost: String? = null,
        val doorTargetUrl: String? = null
    )

    private class HosterOutcome(
        val hosterName: String,
        val videos: List<Video>,
        val dropped: List<DroppedHoster>,
        val errors: List<Throwable>
    )

    /** Crude type read of a server/video name — ordering
     *  only; the player's own parse stays the display
     *  truth. */
    private fun typeOfText(text: String): String =
        StreamWalkPolicy.statedType(text)

    // Hoster-name type wins; mixed carried titles
    // read unstated (1.22.46, policy statedTypeOf).
    private fun statedTypeOf(hoster: Hoster): String =
        StreamWalkPolicy.statedTypeOf(
            hoster.hosterName,
            hoster.videoList.orEmpty().map { it.videoTitle }
        )

    /** Stated type / language / resolution of one
     *  hoster, from its name and carried titles — the
     *  facts an Unlock door remembers for its retry.
     *  Unstated stays unstated; nothing is invented. */
    private fun doorFactsOf(
        hoster: Hoster
    ): Triple<String, String, Int?> {
        val titles = hoster.videoList.orEmpty()
            .map { it.videoTitle }
        val hay = hoster.hosterName + " " +
            titles.joinToString(" ")
        val resolution = Regex(
            """(\d{3,4})\s*p\b""", RegexOption.IGNORE_CASE
        ).find(hay)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 144..4320 }
        return Triple(
            statedTypeOf(hoster),
            languageOfText(hay).orEmpty(),
            resolution
        )
    }

    /** Unlock-video-server door candidate for one failed
     *  hoster: (host, exact target page or null), or null
     *  for no door. Marker road first — a source-emitted
     *  marker names the host, and the hoster's own URL
     *  rides as the exact target when it sits on that
     *  host. Otherwise the door is host-synthesised from
     *  the failed hoster's embed/file URL, on CHALLENGE
     *  evidence only (never a 429, a timeout, or a plain
     *  refusal — [UnlockHostMarker.synthesisedDoor]
     *  judges). A 429 anywhere in this hoster's outcome
     *  earns nothing through either road. */
    private fun unlockDoorCandidate(
        hoster: Hoster,
        errors: List<Throwable>,
        droppedDetails: List<String> = emptyList()
    ): Pair<String, String?>? {
        if (errors.any { SourceRateGate.isRateLimited(it) }) {
            return null
        }
        val evidence = (errors.map {
            UnlockHostMarker.evidenceOf(it)
        } + droppedDetails).joinToString("\n")
        val marker = UnlockHostMarker.doorHost(evidence)
        if (marker != null) {
            return marker to
                UnlockHostMarker.unlockTargetForDoor(
                    marker, hoster.hosterUrl
                )
        }
        val synth = UnlockHostMarker.synthesisedDoor(
            hoster.hosterUrl, evidence
        ) ?: return null
        return synth.host to synth.targetUrl
    }

    private fun domainKeyOf(
        source: AnimeCatalogueSource,
        hoster: Hoster
    ): String = StreamWalkPolicy.domainKey(
        source.id, hoster.hosterName, hoster.hosterUrl,
        hoster.videoList.orEmpty().map { it.videoUrl },
        hoster.videoList.orEmpty().map { it.videoTitle },
        // Generic/unnamed hosters never collapse: their
        // own URL separates them, and instance identity
        // separates blank/placeholder-URL rows. The same
        // hoster object rides walk -> pending -> drain,
        // so its key is stable for the episode.
        uniqueId = hoster.hosterUrl.trim()
            .takeIf {
                it.isNotBlank() &&
                    it != Hoster.NO_HOSTER_LIST
            }
            ?: "instance:" +
                System.identityHashCode(hoster)
    )

    private fun errorTriples(
        errors: List<Throwable>
    ): List<Triple<String, String, Int?>> =
        errors.map { t ->
            Triple(
                t::class.simpleName.orEmpty(),
                (t.message.orEmpty() + " " +
                    (t.cause?.message.orEmpty())),
                SourceRateGate.httpCode(t)
            )
        }

    private fun failureKindOf(
        errors: List<Throwable>
    ): StreamWalkPolicy.FailureKind =
        StreamWalkPolicy.classifyOutcome(errorTriples(errors))

    /** Drain retention: challenge/429 siblings only. */
    private fun drainRetainsOf(
        errors: List<Throwable>
    ): Boolean =
        StreamWalkPolicy.drainRetains(errorTriples(errors))

    private val KNOWN_LANGUAGES = listOf(
        "hindi", "english", "telugu", "tamil", "malayalam",
        "kannada", "bengali", "marathi", "punjabi", "urdu",
        "gujarati", "japanese", "korean", "chinese", "spanish",
        "portuguese", "french", "german", "arabic"
    )

    private fun languageOfText(text: String): String? {
        val tokens = text.lowercase().split(Regex("[^a-z]+")).toSet()
        return KNOWN_LANGUAGES.firstOrNull { it in tokens }
    }

    /**
     * Serial order: preferred/first first. A server
     * carrying a preferred video leads; then the viewer's
     * preferred type, then preferred language; non-lazy
     * ahead of lazy (the source's own "expensive" flag);
     * source order breaks every tie, so a source with no
     * stated preference (AnimeX's good flow) is walked in
     * exactly its own order.
     */
    private fun orderHosters(
        hosters: List<Hoster>,
        preferredType: String?,
        preferredLanguage: String?
    ): List<Hoster> {
        // Extraction walks the SOURCE's own order, first
        // server first — the stable shape. Two narrow,
        // viewer-stated exceptions, each applied only
        // when it actually separates the list:
        //  - preferred type: when at least two hosters
        //    state DIFFERENT types, the viewer's
        //    preferred side leads (source order kept
        //    inside each type);
        //  - preferred language: when some hoster states
        //    the viewer's preferred language and some
        //    does not, the stated-language rows lead
        //    inside their type rank — the walk's budget
        //    is spent on the language the viewer asked
        //    for, not on whichever language the source
        //    listed first.
        // With neither separation, exact source order.
        val pref = preferredType?.lowercase()
            ?.takeIf { it in setOf("hard", "soft", "dub") }
        val types = hosters.map { statedTypeOf(it) }
        val typeSeparates = pref != null &&
            types.filter { it.isNotEmpty() }
                .distinct().size >= 2
        val langRanks = hosters.map {
            StreamWalkPolicy.languageRank(
                it.hosterName,
                it.videoList.orEmpty().map { v -> v.videoTitle },
                preferredLanguage
            )
        }
        val languageSeparates =
            StreamWalkPolicy.canonicalLanguage(
                preferredLanguage
            ).isNotBlank() &&
                langRanks.any { it == 0 } &&
                langRanks.any { it != 0 }
        if (!typeSeparates && !languageSeparates) {
            return hosters
        }
        return hosters.withIndex()
            .sortedWith(
                compareBy<IndexedValue<Hoster>> {
                    if (typeSeparates) {
                        StreamWalkPolicy.typeRank(
                            types[it.index], pref
                        )
                    } else {
                        0
                    }
                }.thenBy {
                    if (languageSeparates) {
                        langRanks[it.index]
                    } else {
                        0
                    }
                }.thenBy { it.index }
            )
            .map { it.value }
    }

    /**
     * Pending order: round-robin by kind (stated language,
     * else type), so the Quality drain and the self-test
     * reach a DIFFERENT language/type early instead of
     * walking five Hindi servers before the first English
     * one. The first pending server stays first.
     */
    private fun interleaveByKind(hosters: List<Hoster>): List<Hoster> {
        if (hosters.size < 3) return hosters
        val groups = linkedMapOf<String, ArrayDeque<Hoster>>()
        for (hoster in hosters) {
            val hay = hoster.hosterName + " " +
                hoster.videoList.orEmpty()
                    .joinToString(" ") { it.videoTitle }
            val kind = languageOfText(hay)
                ?: statedTypeOf(hoster).ifBlank { "other" }
            groups.getOrPut(kind) { ArrayDeque() } += hoster
        }
        if (groups.size < 2) return hosters
        val out = mutableListOf<Hoster>()
        var progressed = true
        while (progressed) {
            progressed = false
            for (queue in groups.values) {
                if (queue.isNotEmpty()) {
                    out += queue.removeFirst()
                    progressed = true
                }
            }
        }
        return out
    }

    private suspend fun videosOnIo(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        manual: Boolean,
        extendedBudget: Boolean = manual,
        preferredType: String? = null,
        preferredLanguage: String? = null,
        probeBudgetMs: Long? = null,
        epochKey: String = "",
        epoch: Long = 0L,
        autoTypeGate: Boolean = false
    ): VideosResult {
        fun live(): Boolean =
            epoch == 0L || epochLive(epochKey, epoch)
        val startedAt = System.currentTimeMillis()
        // Serial deadline: the walk stops at the first
        // success, so the deadline only bounds a run of
        // dead/slow servers. Manual Play gets the
        // restored room — list 12s + first 18s + later
        // 15s + later 15s inside a 60s total (48s
        // extraction walk, at least three full tries).
        // Background (prefetch) and the self-test probe
        // keep their short budgets unchanged.
        val deadlineMs = probeBudgetMs
            ?: if (manual) {
                StreamWalkPolicy.WALK_EXTENDED_MS
            } else {
                StreamWalkPolicy.WALK_BACKGROUND_MS
            }
        fun remainingMs(): Long =
            deadlineMs - (System.currentTimeMillis() - startedAt)
        setResolveStage(
            StreamWalkPolicy.stageFetchingServers(source.name),
            manual
        )
        val hosterListStartedAt =
            System.currentTimeMillis()
        val hosters = try {
            abandonable(
                source.id,
                minOf(
                    StreamWalkPolicy.hosterListMs(
                        manual && probeBudgetMs == null
                    ),
                    remainingMs()
                ).coerceAtLeast(1_000L),
                "server list",
                manual = manual && probeBudgetMs == null
            ) {
                source.getHosterList(episode)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // No fresh server list: a previous resolve's
            // pending set must not drain as if current.
            // Epoch-guarded (1.22.46): a superseded
            // child removes/notes nothing.
            if (live()) {
                pendingByKey.remove(
                    droppedKey(source, episode)
                )
            }
            SourceRateGate.notePossibleRateLimit(
                source, listOf(t),
                // Self-test probe strikes are background
                // origin even on a viewer-tapped check:
                // they never block the first manual Play.
                manualOrigin = manual &&
                    probeBudgetMs == null
            ) { live() }
            // Catalog-leg failure: no hoster was reached,
            // so the door remembers the type this resolve
            // was asked for — the retry asks for that
            // same side, not a default (reviewer P1).
            return VideosResult(
                emptyList(), emptyList(), t,
                doorHosterType = preferredType.orEmpty()
            )
        }
        noteAttemptTiming(
            source.name, "server list",
            System.currentTimeMillis() -
                hosterListStartedAt,
            "${hosters.size} servers"
        )
        if (hosters.isEmpty()) {
            if (live()) {
                pendingByKey.remove(
                    droppedKey(source, episode)
                )
            }
            return VideosResult(
                emptyList(), emptyList(),
                IllegalStateException(
                    "This source gave no servers for this episode"
                )
            )
        }
        val ordered = orderHosters(
            hosters, preferredType, preferredLanguage
        )
        // Pre-extraction failover type gate (1.22.46
        // P1-C): type known from HOSTER NAMES (not
        // only extracted video titles) — an auto
        // failover source stating only the other
        // Sub/Dub side is skipped before any server
        // is tried, plainly named, servers left
        // pending for a manual pick. Manual
        // exclusive picks never set autoTypeGate.
        if (autoTypeGate &&
            !StreamWalkPolicy.failoverTypeAllowed(
                preferredType,
                ordered.map { statedTypeOf(it) }
            )
        ) {
            if (live()) {
                storePending(
                    source, episode, ordered,
                    StreamWalkPolicy.primaryTypeOf(
                        preferredType,
                        ordered.firstOrNull()
                            ?.let { statedTypeOf(it) }
                            .orEmpty()
                    )
                )
            }
            val side = if (
                StreamWalkPolicy.sideOf(
                    preferredType.orEmpty()
                ) == "dub"
            ) "Sub" else "Dub"
            return VideosResult(
                emptyList(), emptyList(),
                IllegalStateException(
                    "${source.name} only has the $side " +
                        "side for this episode — not " +
                        "auto-played; pick that source " +
                        "yourself to watch it"
                ),
                typeSkip = true
            )
        }

        /** Per-server budget in the serial walk, scaled
         *  by what the deadline still holds. Manual:
         *  first 18s, later 15s (three full tries inside
         *  the 48s extraction walk). Background/probe:
         *  first 12.5s, later 11s, unchanged. One
         *  candidate at a time, serially — no fan-out. */
        fun budgetFor(index: Int, hoster: Hoster): Long {
            val foreground = manual && probeBudgetMs == null
            val cap = if (index == 0) {
                StreamWalkPolicy.firstCandidateMs(foreground)
            } else {
                StreamWalkPolicy.laterCandidateMs(foreground)
            }
            return minOf(cap, remainingMs()).coerceAtLeast(1_000L)
        }

        val outcomes = mutableListOf<HosterOutcome>()
        // Domain short-circuit + Sub/Dub non-crossing:
        // only a PROVEN domain failure (timeout/connect/
        // 403/419/429/5xx/challenge, all-proven outcome)
        // skips the rest of its root|family|language|side
        // group; a plain extraction error is an item
        // failure and the sibling server gets its try —
        // the pre-regression shape every source worked
        // under. The auto walk never crosses Sub/Dub
        // silently (manual Quality pick bypasses both
        // gates). Primary side comes from the viewer's
        // preference, not the first hoster's ordering.
        // Skipped hosters stay pending for Quality/manual
        // pick; they are named in the failure line below.
        val gate = StreamWalkPolicy.WalkGate(
            StreamWalkPolicy.primaryTypeOf(
                preferredType,
                ordered.firstOrNull()?.let { statedTypeOf(it) }
                    .orEmpty()
            )
        )
        val skipped = mutableListOf<Pair<Hoster, String>>()
        var untried: List<Hoster> = ordered
        var triedCount = 0
        val triedHosters = mutableListOf<Hoster>()
        for ((index, hoster) in ordered.withIndex()) {
            if (remainingMs() <= 1_000L) break
            val key = domainKeyOf(source, hoster)
            when (gate.decide(key, statedTypeOf(hoster))) {
                StreamWalkPolicy.Decision.SKIP_DOMAIN -> {
                    skipped += hoster to
                        "skipped — its server domain already failed"
                    continue
                }
                StreamWalkPolicy.Decision.SKIP_OTHER_TYPE -> {
                    skipped += hoster to
                        "not auto-tried — different Sub/Dub side, " +
                        "pick it in Quality"
                    continue
                }
                StreamWalkPolicy.Decision.TRY -> Unit
            }
            setResolveStage(
                StreamWalkPolicy.stageResolving(hoster.hosterName),
                manual
            )
            val attemptStartedAt =
                System.currentTimeMillis()
            val outcome = fetchHosterGuarded(
                source, hoster, budgetFor(triedCount, hoster),
                // Probe road: short share + background
                // abandon lane, even when viewer-tapped.
                manual = manual && probeBudgetMs == null
            )
            triedCount++
            triedHosters += hoster
            outcomes += outcome
            noteAttemptTiming(
                source.name,
                "server ${hoster.hosterName}",
                System.currentTimeMillis() -
                    attemptStartedAt,
                if (outcome.videos.isNotEmpty()) {
                    "ok ${outcome.videos.size} videos"
                } else {
                    outcome.errors.firstOrNull()
                        ?.let { plainReason(it) }
                        ?: "no videos"
                }
            )
            if (outcome.videos.isNotEmpty()) {
                untried = ordered.drop(index + 1) +
                    skipped.map { it.first }
                break
            }
            gate.recordFailure(key, failureKindOf(outcome.errors))
            // A real 429 with no playable success beside
            // it strikes the breaker with this road's
            // origin (manual strike blocks manual Play;
            // background strike does not block the first
            // manual Play).
            SourceRateGate.notePossibleRateLimit(
                source, outcome.errors,
                manualOrigin = manual &&
                    probeBudgetMs == null
            ) { live() }
            untried = ordered.drop(index + 1)
        }
        if (outcomes.none { it.videos.isNotEmpty() }) {
            // Everything not extracted (domain-skipped,
            // other-type, deadline-cut) stays pending.
            untried = ordered.filter { h ->
                triedHosters.none { it === h }
            }
        }
        // Whatever was not extracted waits pending — after
        // a success for Quality-on-open, after a deadline
        // cut for the self-test's next-server walk. Never
        // extracted upfront, never silently dropped.
        // Epoch-guarded (1.22.46 P1-E): an abandoned
        // child's late pending store must never
        // overwrite a newer resolve's pending set.
        if (live()) {
            storePending(
                source, episode, untried, gate.primaryType
            )
        }

        val videos = outcomes.flatMap { it.videos }
        val dropped = outcomes.flatMap { it.dropped }
        val errors = outcomes.flatMap { it.errors }
        val failure = if (videos.isEmpty()) {
            val named = outcomes.joinToString("; ") { outcome ->
                val why = outcome.errors.firstOrNull()
                    ?.let { plainReason(it) }
                    ?: "no playable videos"
                "${outcome.hosterName.ifBlank { "(unnamed server)" }}: $why"
            }
            val skippedWords = skipped.joinToString("; ") {
                "${it.first.hosterName.ifBlank { "(unnamed server)" }}: ${it.second}"
            }
            val deadlineCut = untried.filter { h ->
                skipped.none { it.first === h }
            }
            val unasked = listOf(
                skippedWords,
                if (deadlineCut.isEmpty()) {
                    ""
                } else {
                    "${deadlineCut.size} more server" +
                        (if (deadlineCut.size == 1) "" else "s") +
                        " not tried in time"
                }
            ).filter { it.isNotBlank() }.joinToString("; ")
            val all = listOf(named, unasked)
                .filter { it.isNotBlank() }.joinToString("; ")
            if (errors.isEmpty() && all.isBlank()) {
                IllegalStateException(
                    "This source gave no playable videos for this episode"
                )
            } else {
                AllHostersFailedException(
                    "No server answered — $all",
                    errors.ifEmpty {
                        listOf(
                            java.util.concurrent.TimeoutException(
                                "servers timed out"
                            )
                        )
                    }
                )
            }
        } else {
            null
        }
        // Door candidate + facts: the first tried hoster
        // earning a door (marker road, or host-synthesised
        // from its exact embed/file URL on challenge
        // evidence) names the host, the exact target page,
        // and the side / language / quality the retry must
        // ask for. A 429 outcome earns nothing.
        val doorCandidate = triedHosters.zip(outcomes)
            .firstNotNullOfOrNull { (hoster, outcome) ->
                unlockDoorCandidate(
                    hoster, outcome.errors,
                    outcome.dropped.map { it.detail }
                )?.let { candidate ->
                    Triple(hoster, candidate.first, candidate.second)
                }
            }
        val doorFacts = doorCandidate?.let {
            doorFactsOf(it.first)
        }
        return VideosResult(
            videos, dropped, failure,
            doorHosterType = doorFacts?.first
                ?.ifBlank { preferredType.orEmpty() }
                ?: preferredType.orEmpty(),
            doorHosterLanguage = doorFacts?.second.orEmpty(),
            doorResolution = doorFacts?.third,
            doorHost = doorCandidate?.second,
            doorTargetUrl = doorCandidate?.third
        )
    }

    /** One hoster: fetch (or use carried) videos, resolve each
     *  under a share of the hoster budget, drop what fails. */
    private suspend fun fetchHoster(
        source: AnimeCatalogueSource,
        hoster: eu.kanade.tachiyomi.animesource.model.Hoster,
        budgetMs: Long,
        // Auto-rendition expansion fetches the master again;
        // it must NEVER sit on the play path (1.22.34).
        // Only the Quality drain (fetchRemaining) asks.
        expandAuto: Boolean = false,
        // Manual road: 8s resolve share. Background/
        // self-test keep the short 5s share.
        manual: Boolean = false,
        // AbandonCap lane: foreground manual work gets
        // its own headroom; the Quality drain (manual
        // panel, automatic extraction) rides the
        // background lane so it can never starve a
        // hand pick.
        abandonManual: Boolean = manual
    ): HosterOutcome {
        val startedAt = System.currentTimeMillis()
        fun remainingMs(): Long =
            budgetMs - (System.currentTimeMillis() - startedAt)
        val carried = hoster.videoList?.takeIf { it.isNotEmpty() }
        val vids = carried ?: try {
            if (hoster.hosterName ==
                eu.kanade.tachiyomi.animesource.model.Hoster.NO_HOSTER_LIST
            ) {
                throw IllegalStateException(
                    "This source gave no servers for this episode"
                )
            }
            // Cancellable extraction (1.22.44): the fetch
            // runs as a child job; the budget timeout
            // cancels it, and cancellation propagates into
            // the source (a source on suspending/cancellable
            // calls actually
            // stops its socket/WebView). Honesty: a source
            // still on a blocking execute() cannot be
            // interrupted by coroutine cancellation; that
            // thread may run on, its late result is
            // discarded, and the domain short-circuit stops
            // the walk stacking more work on that road.
            // Detached supervisor child (abandonable):
            // budget expiry returns at once even when
            // the source blocks; late answers are
            // generation-discarded. Extraction leaves
            // the post-processing reserve inside the
            // same candidate budget.
            // Reserve only when post-processing will
            // run: drain auto-expansion always; a lazy
            // walk extraction gets the whole candidate
            // leg and post-processing uses what remains
            // under its shared deadline, skipping when
            // spent.
            abandonable(
                source.id,
                StreamWalkPolicy.extractionLegMs(
                    remainingMs(), expandAuto
                ),
                "server ${hoster.hosterName}",
                manual = abandonManual
            ) {
                source.getVideoList(hoster)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return HosterOutcome(
                hoster.hosterName, emptyList(),
                listOf(
                    DroppedHoster(hoster.hosterName, t.stackTraceToString())
                ),
                listOf(t)
            )
        }
        if (vids.isEmpty()) {
            val err = IllegalStateException(
                "Server ${hoster.hosterName} gave no videos"
            )
            return HosterOutcome(
                hoster.hosterName, emptyList(),
                listOf(
                    DroppedHoster(hoster.hosterName, err.stackTraceToString())
                ),
                listOf(err)
            )
        }
        val out = mutableListOf<Video>()
        val resolveFailures = mutableListOf<String>()
        val errors = mutableListOf<Throwable>()
        for (v in vids) {
            kotlinx.coroutines.currentCoroutineContext()
                .let {
                    if (!it.isActive) {
                        throw CancellationException(
                            "extraction cancelled"
                        )
                    }
                }
            if (source !is AnimeHttpSource) {
                if (!StreamWalkPolicy
                        .isBlankPlaceholderUrl(v.videoUrl)
                ) {
                    out += v
                }
                continue
            }
            // Resolve share: what is left of this hoster's
            // budget, at most 8s per video on the manual
            // road (5s background/self-test). A resolve
            // that cannot answer in its share keeps the
            // original link below instead of dying. The
            // share leaves the post-processing reserve.
            val share = minOf(
                StreamWalkPolicy.resolveShareMs(manual),
                remainingMs() -
                    StreamWalkPolicy.POST_PROCESS_RESERVE_MS
            ).coerceAtLeast(0L)
            var resolveError: Throwable? = null
            val resolved: Video? = try {
                if (share <= 0L) {
                    throw java.util.concurrent.TimeoutException(
                        "resolving ${v.videoTitle} ran out of its time share"
                    )
                }
                abandonable(
                    source.id, share,
                    "resolving ${v.videoTitle}",
                    manual = abandonManual
                ) { source.resolveVideo(v) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                resolveError = t
                null
            }
            // A usable original address (a local-proxy
            // placeholder URL counts — the rewrite makes
            // it playable; blank/about:blank/null does
            // not) is kept when resolve fails, and that
            // resolve error is then EXCLUDED from the
            // outcome: a kept link beside a resolve 429/
            // timeout must not poison the group, strike
            // the breaker, or name the hoster dropped.
            val originalUsable = !StreamWalkPolicy
                .isBlankPlaceholderUrl(v.videoUrl)
            val resolvedUsable = resolved != null &&
                !StreamWalkPolicy
                    .isBlankPlaceholderUrl(resolved.videoUrl)
            when {
                !resolvedUsable && originalUsable -> out += v
                resolved == null && resolveError == null -> {
                    // resolveVideo answered null: the source
                    // itself says this video is not playable.
                    val err = IllegalStateException(
                        "Server ${hoster.hosterName} could not resolve ${v.videoTitle}"
                    )
                    errors += err
                    resolveFailures +=
                        "${v.videoTitle.ifBlank { "(untitled video)" }}: resolveVideo returned nothing"
                }
                resolved != null && !resolvedUsable -> {
                    val err = IllegalStateException(
                        "Server ${hoster.hosterName} resolved ${v.videoTitle} to no address"
                    )
                    errors += err
                    resolveFailures +=
                        "${v.videoTitle.ifBlank { "(untitled video)" }}: resolved to a blank address"
                }
                resolved != null -> out += resolved
                else -> {
                    // Resolve threw and no usable original
                    // link exists: the error is the outcome.
                    val t = resolveError!!
                    errors += t
                    resolveFailures +=
                        "${v.videoTitle.ifBlank { "(untitled video)" }}: ${t.stackTraceToString()}"
                }
            }
        }
        val dropped = if (resolveFailures.isEmpty()) {
            emptyList()
        } else {
            listOf(
                DroppedHoster(
                    hoster.hosterName,
                    resolveFailures.joinToString("\n\n")
                )
            )
        }
        // Post-processing inside the candidate budget:
        // one shared deadline, skipped when spent.
        val postDeadline = startedAt + budgetMs
        return HosterOutcome(
            hoster.hosterName,
            stripVerifiedInStreamAudio(
                recoverMissingTracks(
                    if (expandAuto) {
                        expandAutoRenditions(
                            hoster.hosterName, out, postDeadline
                        )
                    } else {
                        out
                    },
                    postDeadline
                ),
                postDeadline
            ),
            dropped, errors
        )
    }

    // Universal track recovery (1.22.37): app-level and
    // shape-based for every source/title (TrackRecovery).
    // A video missing an audio or subtitle leg (embedded-
    // only included; hard-sub rows only ever gain audio)
    // gets its master candidates tried serially, bounded
    // (<=4 candidates, <=3 needy server groups per hoster,
    // one shared time budget), and only a VERIFIED master
    // (stream URI resolves to the handed variant) donates
    // its renditions. Positive results cache; an empty /
    // unverified result is NEVER cached, so a later retry
    // (unlock, next episode, another server) can succeed.
    // Siblings on the same host inherit the missing leg.
    // Any failure returns videos as-is: recovery never
    // blocks or breaks playback.
    private val masterTrackCache =
        ConcurrentHashMap<String, TrackRecovery.Recovered>()

    /** Negative recovery cache (10 min): an embedded-only
     *  source must not pay the recovery tax every episode
     *  (protected fast playback). */
    private val recoveryNegativeCache =
        ConcurrentHashMap<String, Long>()

    /** Recovery result words per link shape, drained into
     *  Diagnostics by the player's link-list record. No
     *  signed URLs or secrets: host + redacted path shape. */
    val trackRecoveryNotes =
        java.util.Collections.synchronizedList(mutableListOf<String>())

    fun drainTrackRecoveryNotes(): List<String> =
        synchronized(trackRecoveryNotes) {
            val out = trackRecoveryNotes.toList()
            trackRecoveryNotes.clear()
            out
        }

    private fun fetchPlaylistText(
        url: okhttp3.HttpUrl,
        video: Video,
        timeoutMs: Long
    ): String? = try {
        val client = eu.kanade.tachiyomi.network.NetworkHelper.get()
            .client.newBuilder()
            .callTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .connectTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder().url(url).apply {
            var hasUa = false
            video.headers?.forEach { (n, v) ->
                header(n, v)
                if (n.equals("User-Agent", true)) hasUa = true
            }
            if (!hasUa) header("User-Agent", "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36")
        }.build()
        client.newCall(request).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val stream = res.body?.byteStream() ?: return@use null
            val buf = ByteArray(262_144); var read = 0
            while (read < buf.size) {
                val n = stream.read(buf, read, buf.size - read)
                if (n < 0) break; read += n
            }
            String(buf, 0, read, Charsets.UTF_8).takeIf { it.isNotBlank() }
        }
    } catch (t: Throwable) {
        null
    }

    /** Verified in-stream audio cache: handed master
     *  host+path -> (checked-at, rendition host+paths).
     *  Only a successful fetch is cached (10 min); a
     *  failed check keeps the separate track and may
     *  retry next load. */
    private val inStreamAudioCache =
        ConcurrentHashMap<String, Pair<Long, Set<String>>>()

    /**
     * Drop separate-audio entries that are VERIFIED
     * EXT-X-MEDIA renditions of the handed-over master
     * itself (AniHub/KickAssAnime master-only shape):
     * they already play in-stream and the player's
     * embedded-track selection owns them, so prepare()
     * must never merge master + own rendition. The
     * check is a bounded fetch of the handed URL
     * (<=3 distinct masters per hoster, one shared
     * 3.5 s budget, cached) and an exact rendition
     * host+path match — never a directory guess
     * (reviewer P0, 1.22.40: same-directory killed a
     * genuine separate dub; another directory bypassed
     * it). Unverified (fetch failed, variant handed
     * over, rendition not listed) keeps the track:
     * separate dub merges exactly as before.
     */
    private fun stripVerifiedInStreamAudio(
        videos: List<Video>,
        deadlineMs: Long = Long.MAX_VALUE
    ): List<Video> {
        fun playlistish(url: String): Boolean {
            val path = url.trim().toHttpUrlOrNull()
                ?.encodedPath?.lowercase() ?: return false
            return path.endsWith(".m3u8") ||
                !path.substringAfterLast('/').contains('.')
        }
        val candidates = videos.filter { v ->
            v.videoUrl.startsWith("http", true) &&
                v.audioTracks.any { playlistish(it.url) }
        }
        if (candidates.isEmpty()) return videos
        val groups = candidates.groupBy { v ->
            TrackRecovery.hostPath(v.videoUrl) ?: v.videoUrl
        }.values.take(3)
        val deadline = minOf(
            System.currentTimeMillis() + 3_500L, deadlineMs
        )
        var result = videos
        for (group in groups) {
            try {
                val probe = group.first()
                val key = TrackRecovery.hostPath(probe.videoUrl)
                    ?: continue
                val cached = inStreamAudioCache[key]
                val hostPaths = if (cached != null &&
                    System.currentTimeMillis() - cached.first <
                    600_000L
                ) {
                    cached.second
                } else {
                    val left = deadline -
                        System.currentTimeMillis()
                    if (left <= 400) break
                    val url = probe.videoUrl.trim()
                        .toHttpUrlOrNull() ?: continue
                    val text = fetchPlaylistText(
                        url, probe, minOf(2_500L, left)
                    ) ?: continue
                    val found = TrackRecovery
                        .inStreamAudioHostPaths(
                            text, probe.videoUrl
                        )
                    if (inStreamAudioCache.size > 64) {
                        inStreamAudioCache.clear()
                    }
                    inStreamAudioCache[key] =
                        System.currentTimeMillis() to found
                    found
                }
                if (hostPaths.isEmpty()) continue
                var stripped = 0
                result = result.map { video ->
                    if (TrackRecovery.hostPath(video.videoUrl) !=
                        key
                    ) {
                        video
                    } else {
                        val kept = video.audioTracks
                            .filterNot { track ->
                                TrackRecovery.isInStreamAudio(
                                    track.url,
                                    video.videoUrl,
                                    hostPaths
                                )
                            }
                        stripped +=
                            video.audioTracks.size - kept.size
                        if (kept.size == video.audioTracks.size) {
                            video
                        } else {
                            video.copy(audioTracks = kept)
                        }
                    }
                }
                if (stripped > 0) {
                    synchronized(trackRecoveryNotes) {
                        trackRecoveryNotes +=
                            TrackRecovery.redactedShape(
                                probe.videoUrl
                            ) + " verified master as handed " +
                            "over — $stripped audio " +
                            "rendition(s) stay in-stream, " +
                            "separate merge skipped"
                        while (trackRecoveryNotes.size > 24) {
                            trackRecoveryNotes.removeAt(0)
                        }
                    }
                }
            } catch (t: Throwable) {
                // Best-effort only: unverified keeps the
                // separate track, playback never blocks.
            }
        }
        return result
    }

    private fun recoverMissingTracks(
        videos: List<Video>,
        deadlineMs: Long = Long.MAX_VALUE
    ): List<Video> {
        fun isHard(v: Video) = v.videoTitle.contains("hard", true)
        val needy = videos.filter { v ->
            val path = v.videoUrl.trim().toHttpUrlOrNull()
                ?.encodedPath?.lowercase().orEmpty()
            // Universal (1.22.38): extension-less and
            // query-typed stream URLs count too — only
            // plain media files are exempt. Gating on
            // .m3u8 meant some sources never recovered
            // and left no diagnostics evidence at all.
            !(path.endsWith(".mp4") || path.endsWith(".mkv") ||
                path.endsWith(".webm") || path.endsWith(".ts") ||
                path.endsWith(".avi") || path.endsWith(".mov") ||
                path.endsWith(".flv") || path.endsWith(".wmv") ||
                path.endsWith(".3gp") || path.endsWith(".m4v")) &&
                v.videoUrl.startsWith("http", true) &&
                (v.audioTracks.isEmpty() ||
                    (v.subtitleTracks.isEmpty() && !isHard(v)))
        }
        if (needy.isEmpty()) return videos
        // Up to 3 needy server groups (host + directory):
        // other servers in the same hoster still get their
        // own chance instead of one server eating the budget.
        val groups = needy.groupBy { v ->
            val u = v.videoUrl.trim().toHttpUrlOrNull()
            (u?.host ?: "") + "|" +
                (u?.pathSegments?.dropLast(1)?.joinToString("/") ?: "")
        }.values.take(3)
        val deadline = minOf(
            System.currentTimeMillis() + 3_500L, deadlineMs
        )
        var result = videos
        for (group in groups) {
          try {
            val probe = group.first()
            val negKey = probe.videoUrl.trim()
                .toHttpUrlOrNull()?.let { it.host + it.encodedPath } ?: ""
            val negAt = recoveryNegativeCache[negKey]
            if (negAt != null &&
                System.currentTimeMillis() - negAt < 600_000L
            ) {
                continue
            }
            val shape = TrackRecovery.redactedShape(probe.videoUrl)
            var found: TrackRecovery.Recovered? = null
            var note = "no verified master found"
            val isDash = probe.videoUrl.trim().toHttpUrlOrNull()
                ?.encodedPath?.endsWith(".mpd", true) == true
            if (isDash) {
                val cached = masterTrackCache[probe.videoUrl]
                if (cached != null) {
                    found = cached; note = cached.result + " (cached)"
                } else {
                    val left = deadline - System.currentTimeMillis()
                    val text = if (left > 400) {
                        probe.videoUrl.trim().toHttpUrlOrNull()?.let {
                            fetchPlaylistText(it, probe, minOf(3_000L, left))
                        }
                    } else {
                        null
                    }
                    val parsed = text?.let {
                        TrackRecovery.parseDashTracks(it, probe.videoUrl)
                    }
                    if (parsed != null &&
                        (parsed.audio.isNotEmpty() || parsed.subs.isNotEmpty())
                    ) {
                        found = parsed; note = parsed.result
                        if (masterTrackCache.size > 64) masterTrackCache.clear()
                        masterTrackCache[probe.videoUrl] = parsed
                    } else if (parsed != null) {
                        note = parsed.result
                    }
                }
            } else {
                for (candidate in TrackRecovery.masterCandidates(probe.videoUrl)) {
                    val cached = masterTrackCache[candidate]
                    if (cached != null) {
                        // Cached positive still must verify
                        // against THIS variant before donating.
                        val variantHp = probe.videoUrl.trim()
                            .toHttpUrlOrNull()
                            ?.let { it.host + it.encodedPath } ?: ""
                        if (variantHp in cached.streamHostPaths &&
                            !TrackRecovery.sameHostPath(
                                candidate, probe.videoUrl
                            )
                        ) {
                            found = cached
                            note = cached.result + " (cached)"
                            break
                        }
                        // Re-verify failed: fall through and
                        // fetch this candidate fresh.
                    }
                    val left = deadline - System.currentTimeMillis()
                    if (left <= 400) {
                        note = "recovery time budget spent"
                        break
                    }
                    val candUrl = candidate.toHttpUrlOrNull() ?: continue
                    val text = fetchPlaylistText(
                        candUrl, probe, minOf(2_500L, left)
                    ) ?: continue
                    val parsed = TrackRecovery.parseVerifiedMaster(
                        text, candidate, probe.videoUrl
                    ) ?: continue
                    if (TrackRecovery.sameHostPath(
                            candidate, probe.videoUrl
                        )
                    ) {
                        // The handed URL IS the master
                        // (AniHub/KickAssAnime master-only
                        // shape, 1.22.34): its EXT-X-MEDIA
                        // renditions already play in-stream.
                        // Donating them back as separate
                        // audio/subtitle files made prepare()
                        // merge master + its own rendition
                        // playlist — the split-merge that
                        // broke AniHub ("link format wasn't
                        // recognised", 1.22.39). Recovery is
                        // only for a DERIVED master whose
                        // renditions the extension dropped.
                        note = "master as handed over — " +
                            "renditions stay in-stream"
                        break
                    }
                    note = parsed.result
                    if (parsed.audio.isNotEmpty() ||
                        parsed.subs.isNotEmpty()
                    ) {
                        found = parsed
                        if (masterTrackCache.size > 64) {
                            masterTrackCache.clear()
                        }
                        masterTrackCache[candidate] = parsed
                        break
                    }
                    // Verified but empty: keep looking at
                    // remaining candidates.
                    continue
                }
            }
            synchronized(trackRecoveryNotes) {
                trackRecoveryNotes +=
                    "$shape audio=${probe.audioTracks.size} " +
                    "subs=${probe.subtitleTracks.size} -> $note"
                while (trackRecoveryNotes.size > 24) {
                    trackRecoveryNotes.removeAt(0)
                }
            }
            if (found == null && negKey.isNotBlank()) {
                if (recoveryNegativeCache.size > 128) {
                    recoveryNegativeCache.clear()
                }
                recoveryNegativeCache[negKey] =
                    System.currentTimeMillis()
            }
            val tracks = found ?: continue
            fun hostDir(u: String): String =
                u.trim().toHttpUrlOrNull()?.let {
                    it.host + it.encodedPath.substringBeforeLast('/')
                } ?: ""
            val probeDir = hostDir(probe.videoUrl)
            result = result.map { video ->
                if (hostDir(video.videoUrl) != probeDir) {
                    video
                } else {
                    video.copy(
                        audioTracks = if (video.audioTracks.isEmpty()) {
                            tracks.audio
                        } else {
                            video.audioTracks
                        },
                        subtitleTracks = if (
                            video.subtitleTracks.isEmpty() && !isHard(video)
                        ) {
                            tracks.subs
                        } else {
                            video.subtitleTracks
                        }
                    )
                }
            }
          } catch (t: Throwable) {
            // Recovery is best-effort only.
          }
        }
        return result
    }

    /**
     * Honest Quality for an "Auto" HLS master (WatchAnimeWorld
     * shape): the source hands back ONE video titled Auto (or
     * untitled) pointing at a master playlist, so Quality
     * showed a single blurry-by-default Auto row and no real
     * choice. When that master actually lists renditions,
     * they become real rows — best first and preferred, so
     * playback starts at the best rendition instead of ABR's
     * low first segment — with the Auto master kept last as
     * its own honest row.
     *
     * Deliberately narrow, to protect working flows (AnimeX):
     * only a video with NO stated resolution whose title is
     * blank or says Auto and whose URL is an .m3u8 is even
     * looked at; a titled/resolution-stated video (AnimeX's
     * soft-sub rows) passes through untouched, with no extra
     * fetch. A master declaring separate audio/subtitle
     * renditions (EXT-X-MEDIA) is NOT expanded — playing a
     * variant directly would lose those tracks. Any failure
     * (fetch, parse, no variants) returns the video as-is:
     * Auto stays, never a dead row.
     */
    private fun expandAutoRenditions(
        hosterName: String,
        videos: List<Video>,
        deadlineMs: Long = Long.MAX_VALUE
    ): List<Video> {
        if (videos.isEmpty()) return videos
        val out = mutableListOf<Video>()
        for (video in videos) {
            val expanded = try {
                if (System.currentTimeMillis() >
                    deadlineMs - 400L
                ) {
                    null
                } else {
                    expandAutoMaster(
                        hosterName, video, deadlineMs
                    )
                }
            } catch (t: Throwable) {
                null
            }
            if (expanded.isNullOrEmpty()) out += video
            else out += expanded
        }
        return out
    }

    private fun expandAutoMaster(
        hosterName: String,
        video: Video,
        deadlineMs: Long = Long.MAX_VALUE
    ): List<Video>? {
        if (video.resolution != null) return null
        val title = video.videoTitle.trim()
        // 1.22.54: any master with NO stated resolution
        // expands in the drain (Gotaku's single 360p /
        // unstated master shape), not only "Auto"-titled
        // ones. Drain-only road: playback never waits
        // for this fetch, and a master carrying separate
        // audio/subtitle renditions still never expands
        // (below).
        if (Regex("""\d{3,4}\s?p\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(title)
        ) {
            return null
        }
        val masterUrl = video.videoUrl.trim().toHttpUrlOrNull()
            ?: return null
        if (!masterUrl.encodedPath.endsWith(".m3u8", ignoreCase = true)) {
            return null
        }
        // DoH client (same resolver as extension HTTP),
        // never a bare system-DNS client.
        val expandTimeoutMs = minOf(
            6_000L,
            deadlineMs - System.currentTimeMillis()
        ).coerceAtLeast(400L)
        val client = eu.kanade.tachiyomi.network.NetworkHelper.get()
            .client.newBuilder()
            .callTimeout(expandTimeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .connectTimeout(expandTimeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(expandTimeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder().url(masterUrl).apply {
            var hasUa = false
            video.headers?.forEach { (name, value) ->
                header(name, value)
                if (name.equals("User-Agent", ignoreCase = true)) {
                    hasUa = true
                }
            }
            if (!hasUa) {
                header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 10; K) " +
                        "AppleWebKit/537.36 (KHTML, like Gecko) " +
                        "Chrome/135.0.0.0 Mobile Safari/537.36"
                )
            }
        }.build()
        val text = client.newCall(request).execute().use { res ->
            if (!res.isSuccessful) return null
            val stream = res.body?.byteStream() ?: return null
            val buf = ByteArray(262_144)
            var read = 0
            while (read < buf.size) {
                val n = stream.read(buf, read, buf.size - read)
                if (n < 0) break
                read += n
            }
            String(buf, 0, read, Charsets.UTF_8)
        }
        if ("#EXT-X-STREAM-INF" !in text) return null
        // Separate audio/subtitle renditions live only in
        // the master; a bare variant would lose them.
        if (Regex(
                """#EXT-X-MEDIA:[^\n]*TYPE=(AUDIO|SUBTITLES)""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(text)
        ) {
            return null
        }
        data class Rendition(
            val height: Int,
            val bandwidth: Long,
            val url: String
        )
        val renditions = mutableListOf<Rendition>()
        val lines = text.lineSequence().map { it.trim() }.toList()
        for (i in lines.indices) {
            val line = lines[i]
            if (!line.startsWith("#EXT-X-STREAM-INF")) continue
            val height = Regex(
                """RESOLUTION=\d+x(\d+)""", RegexOption.IGNORE_CASE
            ).find(line)?.groupValues?.get(1)?.toIntOrNull()
                ?: continue
            val bandwidth = Regex(
                """BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE
            ).find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val uri = lines.drop(i + 1)
                .firstOrNull { it.isNotBlank() && !it.startsWith("#") }
                ?: continue
            var resolved = masterUrl.resolve(uri) ?: continue
            // Signed masters: carry the master's query onto a
            // query-less variant (the common token shape);
            // a variant with its own query keeps it.
            if (resolved.query == null && masterUrl.query != null) {
                resolved = resolved.newBuilder()
                    .query(masterUrl.query).build()
            }
            renditions += Rendition(height, bandwidth, resolved.toString())
        }
        if (renditions.isEmpty()) return null
        // One row per height (highest bandwidth wins), best
        // first; the best is preferred so it is the default,
        // not blurry Auto.
        val byHeight = renditions
            .groupBy { it.height }
            .mapValues { (_, same) -> same.maxByOrNull { it.bandwidth }!! }
            .values.sortedByDescending { it.height }
        val cleanTitle = title.replace(
            Regex("""\bauto\b""", RegexOption.IGNORE_CASE), " "
        ).replace(Regex("""\s+"""), " ").trim()
        val hosterPart = hosterName.trim()
            .takeIf {
                it.isNotBlank() &&
                    it != Hoster.NO_HOSTER_LIST
            }.orEmpty()
        val baseName = listOf(hosterPart, cleanTitle)
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .joinToString(" ")
            .ifBlank { "Server" }
        val best = byHeight.first().height
        val rows = byHeight.map { rendition ->
            video.copy(
                videoUrl = rendition.url,
                videoTitle = listOf(baseName, "${rendition.height}p")
                    .filter { it.isNotBlank() }.joinToString(" "),
                resolution = rendition.height,
                bitrate = rendition.bandwidth
                    .takeIf { it > 0 }?.toInt(),
                preferred = rendition.height == best
            )
        }
        val auto = video.copy(
            videoTitle = listOf(baseName, "Auto")
                .filter { it.isNotBlank() }.joinToString(" "),
            preferred = false
        )
        return rows + auto
    }

}
