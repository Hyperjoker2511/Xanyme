package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Short, plain reason for a failure — the app shows these on screen
 * instead of swallowing errors (plan Step 0: honest errors, always).
 * Cancellation is never converted into a "reason"; it propagates.
 */
fun Throwable.userReason(): String {
    if (this is CancellationException) throw this
    val name = this::class.simpleName ?: "Error"
    val msg = message?.lineSequence()?.firstOrNull()?.trim().orEmpty()
    return if (msg.isBlank() || msg == name) name else "$name: $msg".take(140)
}

/**
 * The FULL cause chain, one line per cause — the player's error
 * surface shows this verbatim (1.1.7). The short [userReason] form
 * cost a diagnosis round in 1.1.6: the owner could only read
 * "https and http something" off the TV because the screen showed
 * a friendly summary plus an error-code name, while the real
 * exception text (which names the exact cause) stayed hidden.
 * Nothing here is truncated per-line; the chain is capped at 8
 * causes so a pathological chain can't flood the screen (the view
 * scrolls and the text is selectable regardless).
 */
fun Throwable.fullReason(): String {
    val parts = mutableListOf<String>()
    var t: Throwable? = this
    val seen = mutableSetOf<Throwable>()
    while (t != null && seen.add(t) && parts.size < 8) {
        val name = t::class.simpleName ?: "Error"
        val msg = t.message?.trim().orEmpty()
        parts += if (msg.isBlank() || msg == name) name else "$name: $msg"
        t = t.cause
    }
    return parts.joinToString("\ncaused by: ")
}

/** Proven-working state of one loaded source (plan Step 1b). */
sealed interface SourceStatus {
    data object Unknown : SourceStatus
    data object Testing : SourceStatus
    data class Working(val proof: String) : SourceStatus
    data class Failed(val reason: String) : SourceStatus
}

/**
 * Per-source health registry. A source only earns "working" by
 * completing a real catalogue call (the self-test); failures keep
 * their real reason here so every screen can show it.
 */
object SourceHealth {
    private val _statuses = MutableStateFlow<Map<Long, SourceStatus>>(emptyMap())
    val statuses: StateFlow<Map<Long, SourceStatus>> = _statuses.asStateFlow()

    fun statusOf(sourceId: Long): SourceStatus = _statuses.value[sourceId] ?: SourceStatus.Unknown

    /**
     * True only when at least one currently-loaded source has PROVEN
     * working (passed its self-test). Playback entry points check
     * this: with no working source there is nothing to play through,
     * so the viewer is routed to the Sources screen instead of
     * landing on a bare player error (1.1.1 no-source routing).
     */
    fun hasWorkingSource(): Boolean =
        LoadedExtensions.all().any { statusOf(it.id) is SourceStatus.Working }

    /** The loaded sources that have proven working right now. */
    fun workingSources(): List<AnimeCatalogueSource> =
        LoadedExtensions.all().filter { statusOf(it.id) is SourceStatus.Working }

    fun set(sourceId: Long, status: SourceStatus) {
        _statuses.update { it + (sourceId to status) }
    }

    /** Forget one source's status entirely (used on uninstall, so
     *  nothing keeps reporting the state of a removed source). */
    fun remove(sourceId: Long) {
        _statuses.update { it - sourceId }
    }

    /**
     * The Step 1b self-test: one real catalogue call. Popular is the
     * cheapest honest probe; sources that don't implement it fall
     * back to a search. Completing without throwing = working.
     */
    suspend fun selfTest(source: AnimeCatalogueSource): SourceStatus {
        set(source.id, SourceStatus.Testing)
        val status = try {
            try {
                source.getPopularAnime(1)
            } catch (e: UnsupportedOperationException) {
                source.getSearchAnime(1, "a", AnimeFilterList())
            } catch (e: NotImplementedError) {
                source.getSearchAnime(1, "a", AnimeFilterList())
            }
            SourceStatus.Working("Answered a real catalogue call")
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            SourceStatus.Failed(t.userReason())
        }
        set(source.id, status)
        return status
    }
}
