package com.xanyme.app.data

import android.content.Context
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.util.system.ChildFirstPathClassLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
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
            val tmp = File(file.parentFile, "$pkg.apk.tmp")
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
        val manifestPkg = apkPackageName(context, tmp)
        if (manifestPkg != pkg) {
            throw java.io.IOException(
                "Extension package mismatch (index says $pkg, APK says ${manifestPkg ?: "unreadable"})"
            )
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

    /** apkUrl scheme for the built-in repo (assets/builtin-repo):
     *  `asset://builtin-repo/apk/<file>.apk.enc`. Only RepoIndex's
     *  built-in rows produce it — a network index can never mint
     *  one (its apk field is forced under the repo's https base
     *  or refused), and the path is allowlist-checked below. */
    const val ASSET_APK_PREFIX = "asset://"

    private val BUNDLED_APK_PATH =
        Regex("^builtin-repo/apk/[A-Za-z0-9._-]+\\.apk(\\.enc)?$")

    // ---- Built-in bundle encryption (1.22.26) ----
    // The built-in extensions are the owner's private builds.
    // The app source must be pushed to a PUBLIC repo for CI, so
    // the bundle ships as AES-256-GCM ciphertext (.apk.enc:
    // 12-byte IV prepended, GCM tag appended) instead of plain
    // APK files anyone browsing the repo could download and
    // install. HONESTY: this is casual protection only. The
    // key material below is split and masked so it is not a
    // copy-paste string, but it IS in the app — anyone who
    // decompiles the APK (or reads this public source) can
    // reassemble it and decrypt the bundle. The point is only
    // that the private APKs are not published in plain form;
    // the bundle must still be removed before any public
    // release while these extensions stay private-only.
    private val bundledPartA = intArrayOf(0xA4, 0x47, 0x8A, 0x77, 0x71, 0xD6, 0x45, 0xF2)
    private val bundledPartB = intArrayOf(0x4F, 0x66, 0xDD, 0x86, 0x77, 0x4C, 0x96, 0xE1)
    private val bundledPartC = intArrayOf(0x64, 0x57, 0xCC, 0xB1, 0xC9, 0x1D, 0x18, 0xFF)
    private val bundledPartD = intArrayOf(0x98, 0x04, 0xCC, 0x8C, 0x44, 0xB9, 0xE6, 0x88)
    private val bundledMasks = intArrayOf(0x5A, 0xC3, 0x3F, 0x96)

    private fun bundledKey(): ByteArray {
        val parts = arrayOf(bundledPartA, bundledPartB, bundledPartC, bundledPartD)
        val key = ByteArray(32)
        for (p in parts.indices) {
            for (i in parts[p].indices) {
                key[p * 8 + i] = (parts[p][i] xor bundledMasks[p]).toByte()
            }
        }
        return key
    }

    /** Decrypt one bundled .apk.enc blob (IV prepended, GCM tag
     *  appended) back to the plain APK bytes. A tampered or
     *  truncated blob fails the GCM tag check here, before any
     *  of it reaches the manifest verification. */
    private fun decryptBundled(blob: ByteArray): ByteArray {
        if (blob.size <= 12 + 16) {
            throw java.io.IOException("Bundled extension file is damaged")
        }
        val iv = blob.copyOfRange(0, 12)
        val key = bundledKey()
        try {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE,
                javax.crypto.spec.SecretKeySpec(key, "AES"),
                javax.crypto.spec.GCMParameterSpec(128, iv)
            )
            return cipher.doFinal(blob, 12, blob.size - 12)
        } catch (e: java.security.GeneralSecurityException) {
            throw java.io.IOException("Bundled extension file is damaged", e)
        } finally {
            key.fill(0)
        }
    }

    /**
     * Install one extension APK from wherever its row points:
     * a bundled asset (built-in repo — no hosting, no link, works
     * offline and on a box that cannot sideload) or an HTTPS
     * download, through the same staging, size cap, manifest
     * check and private-storage landing either way.
     */
    suspend fun obtainApk(context: Context, pkg: String, apkUrl: String): File =
        if (apkUrl.startsWith(ASSET_APK_PREFIX)) {
            installBundledApk(context, pkg, apkUrl.removePrefix(ASSET_APK_PREFIX))
        } else {
            downloadApk(context, pkg, apkUrl)
        }

    /** Decrypt a bundled extension APK out of assets into
     *  private storage (DexClassLoader needs a real file, never
     *  an asset stream), verified exactly like a download: same
     *  staging file, same size cap, same manifest-package check
     *  in [verifyAndReplace] before it replaces anything. */
    suspend fun installBundledApk(
        context: Context,
        pkg: String,
        assetPath: String
    ): File = withContext(Dispatchers.IO) {
        val file = apkFileFor(context, pkg)
            ?: throw java.io.IOException("Invalid extension package name: $pkg")
        if (!BUNDLED_APK_PATH.matches(assetPath) || assetPath.contains("..")) {
            throw java.io.IOException("Invalid bundled extension path")
        }
        // Rows installed before 1.22.26 stored the plain
        // `...apk` asset path in the database; the bundle is
        // encrypted now, so a legacy path maps to its .enc twin
        // instead of failing a reinstall/update.
        val encPath = if (assetPath.endsWith(".enc")) assetPath else "$assetPath.enc"
        val tmp = File(file.parentFile, "$pkg.apk.tmp")
        var plain: ByteArray? = null
        try {
            // The whole blob is read (bundled extensions are
            // well under a MB) because GCM authentication must
            // pass over the complete ciphertext before any
            // plaintext is staged. The cap is the APK cap plus
            // IV/tag overhead, enforced while reading.
            val blob = java.io.ByteArrayOutputStream()
            context.assets.open(encPath).use { input ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_APK_BYTES + 12 + 16) {
                        throw java.io.IOException("Extension APK too large")
                    }
                    blob.write(buffer, 0, read)
                }
            }
            val decrypted = decryptBundled(blob.toByteArray())
            plain = decrypted
            if (decrypted.size > MAX_APK_BYTES) {
                throw java.io.IOException("Extension APK too large")
            }
            tmp.outputStream().use { out ->
                out.write(decrypted)
                out.flush()
            }
            verifyAndReplace(context, pkg, tmp, file)
        } catch (t: Throwable) {
            runCatching { tmp.setWritable(true); tmp.delete() }
            throw t
        } finally {
            plain?.fill(0)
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
    fun loadAllInstalled(context: Context): List<InstalledExtension> {
        val dir = extensionsDir(context)
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.name.endsWith(".apk") }.orEmpty().mapNotNull { apk ->
            val pkg = apk.nameWithoutExtension
            if (!isValidPackageName(pkg)) return@mapNotNull null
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
 * In-memory registry of the extension sources currently loaded in this
 * process. The Sources screen fills it on install; MainActivity fills
 * it on startup from the APKs already in private storage. The player
 * and Details screen read from it.
 */
object LoadedExtensions {
    private val sources = mutableListOf<AnimeCatalogueSource>()
    private val byId = mutableMapOf<Long, AnimeCatalogueSource>()
    private val byName = mutableMapOf<String, AnimeCatalogueSource>()

    // Which extension package each loaded source came from
    // (next-patch fix, 1.4.0 box proof). The registry used to hold
    // bare sources: a screen that needed a source's PACKAGE (the
    // Sources tab's grouping, its Uninstall target) had to borrow
    // it from a database row matched by name — and an extension
    // whose install-time check failed HAS no database row (the
    // install handler wrote the row only for a passing check), so
    // its package was unknowable on the tab and it could not be
    // uninstalled from anywhere. The loader and the installer know
    // the package at register time; it is recorded here, beside
    // the source it belongs to.
    private val pkgById = mutableMapOf<Long, String>()

    private val _loadErrors = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Per-package load failures (package name → plain reason), so a
     *  source that failed to load says why instead of just vanishing. */
    val loadErrors: StateFlow<Map<String, String>> = _loadErrors.asStateFlow()

    // The FULL technical chain behind each plain reason (1.3.0,
    // C6), kept beside it so the startup path can persist it to
    // Diagnostics — the screens keep reading the plain map.
    private val _loadErrorDetails = MutableStateFlow<Map<String, String>>(emptyMap())
    val loadErrorDetails: StateFlow<Map<String, String>> = _loadErrorDetails.asStateFlow()

    fun recordLoadError(pkg: String, reason: String, detail: String? = null) {
        _loadErrors.update { it + (pkg to reason) }
        if (detail != null) {
            _loadErrorDetails.update { it + (pkg to detail) }
        }
    }

    fun loadErrorDetail(pkg: String): String? = _loadErrorDetails.value[pkg]

    fun clearLoadError(pkg: String) {
        _loadErrors.update { it - pkg }
        _loadErrorDetails.update { it - pkg }
    }

    @Synchronized
    fun register(list: List<AnimeCatalogueSource>, pkg: String? = null) {
        for (s in list) {
            if (pkg != null && pkg.isNotBlank()) pkgById[s.id] = pkg
            if (byId.containsKey(s.id)) continue
            sources += s
            byId[s.id] = s
            byName[s.name.lowercase()] = s
            if (s.name.lowercase() in disabledNames) disabledIds += s.id
        }
    }

    @Synchronized
    fun unregister(pkgSources: List<AnimeCatalogueSource>) {
        for (s in pkgSources) {
            sources.remove(s)
            byId.remove(s.id)
            byName.remove(s.name.lowercase())
            pkgById.remove(s.id)
            disabledIds.remove(s.id)
        }
    }

    // The viewer's Enabled/Disabled switch (1.17.11, audit B1).
    // Before this round the switch wrote the DB flag and NOTHING
    // read it: a "disabled" source still matched, resolved, played
    // and self-tested. The registry now carries the disabled set —
    // applied from the installed_sources rows by name, the same
    // row↔source mapping the Sources screen itself uses — and
    // every consumption path reads [enabled] instead of [all].
    // [all] stays the full registry: the management screens (Sources,
    // Installed) must still see a disabled source to show it, test
    // it by hand and switch it back on.
    private val disabledIds = mutableSetOf<Long>()
    private var disabledNames: Set<String> = emptySet()

    /** Recompute the disabled set from the DB rows. Called at
     *  startup after registration and whenever the rows change. */
    @Synchronized
    fun applyEnabledStates(rows: List<InstalledSource>) {
        disabledNames = rows.filter { !it.enabled }
            .map { it.name.lowercase() }.toSet()
        disabledIds.clear()
        for (s in sources) {
            if (s.name.lowercase() in disabledNames) disabledIds += s.id
        }
    }

    @Synchronized
    fun isEnabled(source: AnimeCatalogueSource): Boolean = source.id !in disabledIds

    /** Loaded sources the viewer has NOT switched off — the list
     *  matching, resolution, playback, the search fan-out and the
     *  self-test sweeps consume. */
    @Synchronized
    fun enabled(): List<AnimeCatalogueSource> =
        sources.filter { it.id !in disabledIds }

    /** The extension package a loaded source came from, when the
     *  register call knew it (startup and install both do). */
    @Synchronized
    fun pkgOf(sourceId: Long): String? = pkgById[sourceId]

    /** Every loaded source of one extension package. */
    @Synchronized
    fun sourcesOfPkg(pkg: String): List<AnimeCatalogueSource> =
        sources.filter { pkgById[it.id] == pkg }

    @Synchronized
    fun all(): List<AnimeCatalogueSource> = sources.toList()

    @Synchronized
    fun byId(id: Long): AnimeCatalogueSource? = byId[id]

    @Synchronized
    fun byName(name: String): AnimeCatalogueSource? = byName[name.lowercase()]

    @Synchronized
    fun clear() {
        sources.clear()
        byId.clear()
        byName.clear()
        pkgById.clear()
        disabledIds.clear()
        disabledNames = emptySet()
        _loadErrors.value = emptyMap()
        _loadErrorDetails.value = emptyMap()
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
    // 1.22.4 diagnostic: WHO said no. A real server 429 and
    // our own background quiet must never read the same —
    // the owner could not tell them apart (AnimePahe proof).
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
        waitSeconds != null && waitSeconds > 0 ->
            "The site is rate-limiting the app (HTTP 429) — " +
                "wait about $waitSeconds seconds and try again"
        else ->
            "The site is rate-limiting the app (HTTP 429) — " +
                "try again in a little while"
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

/**
 * Per-source request gate — Aniyomi-shaped (owner order:
 * source handling SAME AS ANIYOMI; AnimePahe browse was
 * answering "rate-limited 60s" on his own tap).
 *
 * What Aniyomi actually does (researched, behaviour only):
 * the app has NO per-source gate and NO cooldown. Tapping a
 * source calls fetchPopularAnime, searching calls
 * fetchSearchAnime, scrolling paginates — the request goes
 * straight to the extension. Rate limiting, where it exists,
 * lives INSIDE the extension as an OkHttp interceptor the
 * extension opted into (sliding-window permits/period that
 * delays, never fail-fast): AnimePahe's own client carries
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
    }

    private val gates = ConcurrentHashMap<Long, Gate>()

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
    private fun classify(gate: Gate, t: Throwable): Throwable? {
        cloudflareCode(t)?.let { return SourceCloudflareChallengeException(it) }
        // cf-mitigated signal with no status anywhere: still a
        // Cloudflare check; PlainWords names it without a code
        // rather than inventing 403 (rethrown as-is here).
        if (isRateLimited(t)) return onRateLimited(gate, t)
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
        )
    )

    /** Record a real 429: background goes quiet, and a
     *  server-stated wait is remembered for background
     *  fail-fast. Returns the plain exception to throw. */
    private fun onRateLimited(gate: Gate, t: Throwable): SourceRateLimitedException {
        val wait = serverWaitSeconds(t)
        val now = System.currentTimeMillis()
        synchronized(gate) {
            gate.bgQuietUntil = maxOf(gate.bgQuietUntil, now + BG_QUIET_AFTER_429_MS)
            if (wait != null) {
                gate.serverWaitUntil = maxOf(gate.serverWaitUntil, now + wait * 1000)
            }
        }
        return SourceRateLimitedException(wait)
    }

    suspend fun <T> run(
        source: AnimeCatalogueSource,
        manual: Boolean = false,
        block: suspend () -> T
    ): T {
        val gate = gates.computeIfAbsent(source.id) { Gate() }
        if (manual) {
            // The viewer's own tap: register so background
            // yields, then go straight through. No queue, no
            // spacing, no cooldown, no retry — Aniyomi shape.
            synchronized(gate) {
                gate.manualActive++
                gate.lastStartAt = System.currentTimeMillis()
            }
            try {
                try {
                    val result = block()
                    synchronized(gate) {
                        gate.bgQuietUntil = 0L
                        gate.serverWaitUntil = 0L
                    }
                    return result
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    // A REAL 429 on the viewer's own tap
                    // retries ONCE after the server's stated
                    // wait (cap 60 s; no stated wait = 3 s).
                    // A longer stated wait is not waited out:
                    // the plain countdown line shows instead.
                    // Cloudflare/other errors never retry.
                    val retryDelay = manualRetryDelayMs(serverWaitSeconds(t))
                    if (cloudflareCode(t) == null && isRateLimited(t) &&
                        retryDelay != null
                    ) {
                        delay(retryDelay)
                        val result = block()
                        synchronized(gate) {
                            gate.bgQuietUntil = 0L
                            gate.serverWaitUntil = 0L
                        }
                        return result
                    }
                    throw t
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                classify(gate, t)?.let { throw it }
                throw t
            } finally {
                synchronized(gate) { gate.manualActive-- }
            }
        }
        // Background: serialised, spaced, yields to manual,
        // quiet after a real 429, never retries.
        return gate.bgMutex.withLock {
            while (true) {
                val now = System.currentTimeMillis()
                val waitMs = synchronized(gate) {
                    when {
                        now < gate.serverWaitUntil -> throw SourceRateLimitedException(
                            ((gate.serverWaitUntil - now) / 1000).coerceAtLeast(1),
                            fromOurGate = true
                        )
                        now < gate.bgQuietUntil -> throw SourceRateLimitedException(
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
                synchronized(gate) {
                    gate.bgQuietUntil = 0L
                    gate.serverWaitUntil = 0L
                }
                result
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                classify(gate, t)?.let { throw it }
                throw t
            }
        }
    }
}

object ExtensionBridge {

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
        block: suspend () -> T
    ): T = withTimeoutOrNull(if (manual) manualMs else 45_000L) {
        block()
    } ?: throw java.util.concurrent.TimeoutException(
        "source stage timed out"
    )

    /** Search a loaded source by title. Returns the matching shows. */
    suspend fun search(
        source: AnimeCatalogueSource,
        query: String,
        manual: Boolean = false
    ): List<SAnime> =
        bounded(manual) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) {
                    val page: AnimesPage = source.getSearchAnime(1, query, AnimeFilterList(emptyList()))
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
        bounded(manual) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) { source.getPopularAnime(1).animes }
            }
        }

    /** First page of a source's Latest catalogue (same fallback). */
    suspend fun latest(
        source: AnimeCatalogueSource,
        manual: Boolean = false
    ): List<SAnime> =
        bounded(manual) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) { source.getLatestUpdates(1).animes }
            }
        }

    /**
     * One browse page (Popular / Latest / in-source search)
     * for the source's own catalogue screen (1.22.2). That
     * screen used to call the extension directly from a
     * LaunchedEffect — the MAIN thread — so a source doing
     * synchronous network (AnimePahe-type) died with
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
        bounded(manual = true) {
            SourceRateGate.run(source, manual = true) {
                withContext(Dispatchers.IO) {
                    when {
                        !query.isNullOrBlank() ->
                            source.getSearchAnime(page, query, source.getFilterList())
                        latest -> source.getLatestUpdates(page)
                        else -> source.getPopularAnime(page)
                    }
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
        bounded(manual) {
            SourceRateGate.run(source, manual) {
                withContext(Dispatchers.IO) { source.getEpisodeList(anime) }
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
        bounded(manual) {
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
     * Resolve an episode to playable videos. Walks hosters -> videos,
     * resolves each video, and returns them best-first (by resolution).
     * Failures are not swallowed: if no video could be produced at all
     * and at least one attempt failed, the first failure is thrown so
     * the caller can show its real reason. A PARTIAL failure (some
     * hosters answered, one did not) is recorded for [takeDropped]
     * instead of vanishing (1.22.9, row 84).
     */
    suspend fun videos(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        manual: Boolean = true
    ): List<Video> =
        // Manual by default (the viewer's Play tap goes
        // straight through); prefetch, the self-test and
        // downloads pass manual = false and yield.
        bounded(manual, manualMs = 100_000L) {
        SourceRateGate.run(source, manual) {
            val result = withContext(Dispatchers.IO) {
                videosOnIo(source, episode, manual)
            }
            // Record BEFORE any throw, so the all-failed path's
            // caller can still name every hoster that died.
            if (result.dropped.isNotEmpty()) {
                // Cap: callers that never consume (downloads,
                // self-test) must not grow this without bound.
                if (droppedByKey.size > 32) droppedByKey.clear()
                droppedByKey[droppedKey(source, episode)] =
                    result.dropped
            } else {
                droppedByKey.remove(droppedKey(source, episode))
            }
            if (result.videos.isEmpty()) {
                result.firstError?.let { throw it }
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
            LocalProxyServers.startAndRewrite(
                createServer = {
                    (source as? AnimeHttpSource)?.createHttpServer()
                },
                videos = result.videos
            )
        }
        }

    private class VideosResult(
        val videos: List<Video>,
        val dropped: List<DroppedHoster>,
        val firstError: Throwable?
    )

    private suspend fun videosOnIo(
        source: AnimeCatalogueSource,
        episode: SEpisode,
        manual: Boolean
    ): VideosResult {
        val hosters = source.getHosterList(episode)
        val out = mutableListOf<Video>()
        val dropped = mutableListOf<DroppedHoster>()
        var firstError: Throwable? = null
        if (hosters.isEmpty()) {
            // Plain, named failure instead of an empty list
            // the caller can only call "no videos" (row 184).
            firstError = IllegalStateException(
                "This source gave no servers for this episode"
            )
        }
        for (hoster in hosters) {
            // A hoster that already carries its videos (the
            // NO_HOSTER_LIST shape old-style sources produce) is
            // used directly — asking the source to fetch that
            // hoster again is what threw the scheme exception on
            // 123Anime (its hosterUrl is empty by design). The
            // host's getVideoList now honours the carried list
            // too; the bridge checks first so the contract holds
            // whatever a source's own getVideoList does.
            val carried = hoster.videoList?.takeIf { it.isNotEmpty() }
            val vids = carried ?: try {
                if (hoster.hosterName ==
                    eu.kanade.tachiyomi.animesource.model.Hoster.NO_HOSTER_LIST
                ) {
                    // Empty AniSource/old-style hoster (row
                    // 184): this shape means the videos were
                    // supposed to ride in the object; there is
                    // no URL to fetch and calling getVideoList
                    // only throws scheme/unsupported noise.
                    throw IllegalStateException(
                        "This source gave no servers for this episode"
                    )
                }
                // Per-hoster bound: one hung server must not
                // eat the whole stage while later servers
                // never get asked (row 184).
                withTimeoutOrNull(if (manual) 40_000L else 25_000L) {
                    source.getVideoList(hoster)
                } ?: throw java.util.concurrent.TimeoutException(
                    "server ${hoster.hosterName} timed out"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (firstError == null) firstError = e
                // 1.22.9 (row 84): name the dropped hoster
                // instead of silently losing its servers.
                dropped += DroppedHoster(
                    hosterName = hoster.hosterName,
                    detail = e.stackTraceToString()
                )
                emptyList()
            }
            for (v in vids) {
                val resolved: Video = if (source is AnimeHttpSource) {
                    try {
                        withTimeoutOrNull(20_000L) {
                            source.resolveVideo(v)
                        } ?: v
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        if (firstError == null) firstError = e
                        v
                    }
                } else {
                    v
                }
                out += resolved
            }
        }
        return VideosResult(
            videos = out.sortedByDescending { it.resolution ?: 0 },
            dropped = dropped,
            firstError = firstError
        )
    }

}
