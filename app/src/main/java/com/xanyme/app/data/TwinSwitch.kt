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
// Twin switch
// Owns: parking/restoring a source's own settings file when the active twin copy changes
// Must never break: settings/domain/health never cross between twins
// Split out of the original big file in the 1.22.55 code-cleaning
// update. Behaviour-preserving move only — same package, same
// names, no logic change. See CODEMAP.md at the repo root.
// ============================================================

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
