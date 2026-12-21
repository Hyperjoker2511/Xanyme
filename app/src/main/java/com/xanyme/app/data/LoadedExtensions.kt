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
// Loaded extensions registry and twin active-copy state
// Owns: which installed copies are registered/active, enabled-state application
// Must never break: both twins labelled/installable, active copy never crosses identity
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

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
