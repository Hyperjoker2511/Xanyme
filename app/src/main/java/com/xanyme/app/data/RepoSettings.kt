package com.xanyme.app.data

import android.content.Context

/**
 * The three named repositories (Patch 2, Seanime
 * connected in Patch 3): Yuzono and Salman are the
 * extension install lists; Seanime is OFF by default
 * and fetches nothing until the viewer turns it on
 * (or explicitly opens its list to browse/install).
 * Turning a repo off hides every source
 * installed from it (Sources, search, Details,
 * failover) without deleting anything: the installed
 * rows, APKs, picks and health stay on disk and come
 * back exactly as they were when the repo is turned
 * on again. Our pack/file sources and owner-added
 * custom repos are not one of these three and are
 * never hidden by these switches.
 */
enum class RepoId(
    val displayName: String,
    val repoUrl: String?,
    val defaultEnabled: Boolean,
    val note: String
) {
    YUZONO(
        "Yuzono", REPO_YUZONO, true,
        "Source list from the Yuzono repository."
    ),
    SALMAN(
        "Salman", REPO_SALMAN, true,
        "Source list from the Salman repository."
    ),
    SEANIME(
        "Seanime", REPO_SEANIME, false,
        "Streaming providers from the Seanime " +
            "marketplace. Off by default."
    );

    val prefKey: String get() = "repo_enabled_" + name.lowercase()
}

object RepoSettings {

    private fun prefs(context: Context) =
        @Suppress("DEPRECATION")
        android.preference.PreferenceManager
            .getDefaultSharedPreferences(context)

    fun isEnabled(context: Context, repo: RepoId): Boolean =
        prefs(context).getBoolean(repo.prefKey, repo.defaultEnabled)

    fun setEnabled(context: Context, repo: RepoId, enabled: Boolean) {
        prefs(context).edit().putBoolean(repo.prefKey, enabled).apply()
    }

    fun enabledRepos(context: Context): Set<RepoId> =
        RepoId.entries.filter { isEnabled(context, it) }.toSet()

    // Owner-added repos (Patch 2 Add Repo): same switch
    // road as the named three, keyed by the repo URL's
    // hash so no link/token is stored twice.
    private fun customKey(url: String): String =
        "repo_enabled_custom_" +
            Integer.toHexString(
                url.trim().lowercase().hashCode()
            )

    fun isCustomEnabled(context: Context, url: String): Boolean =
        prefs(context).getBoolean(customKey(url), true)

    fun setCustomEnabled(
        context: Context,
        url: String,
        enabled: Boolean
    ) {
        prefs(context).edit()
            .putBoolean(customKey(url), enabled).apply()
    }

    /** Row visibility including owner-added repos:
     *  a repo-origin row whose repo is a switched-off
     *  custom repo hides exactly like a named repo's. */
    fun isRowVisible(
        context: Context,
        row: InstalledSource
    ): Boolean {
        if (!isRowVisible(row, enabledRepos(context))) {
            return false
        }
        if (row.origin != SourceOrigin.REPO) return true
        val url = row.repoUrl.trim()
        if (url.isEmpty() || repoOfUrl(url) != null) {
            return true
        }
        val isCustom = CustomRepos.list(context)
            .any { it.equals(url, true) }
        return !isCustom || isCustomEnabled(context, url)
    }

    /** Which named repo a stored repo URL belongs to, or
     *  null for ours / file / custom / unknown roads. */
    fun repoOfUrl(repoUrl: String?): RepoId? {
        val url = repoUrl?.trim().orEmpty()
        if (url.isEmpty()) return null
        return when {
            url.equals(REPO_YUZONO, true) ||
                url.contains("yuzono", ignoreCase = true) ->
                RepoId.YUZONO
            url.equals(REPO_SALMAN, true) ||
                url.contains("salmanbappi", ignoreCase = true) ->
                RepoId.SALMAN
            url.contains("seanime", ignoreCase = true) ->
                RepoId.SEANIME
            else -> null
        }
    }

    /** Repo of one installed row. Only a repo-origin row
     *  can belong to a named repo: our pack/preserved/file
     *  copy of a same-named source is ours and stays. */
    fun repoOf(row: InstalledSource): RepoId? =
        if (row.origin == SourceOrigin.REPO) {
            repoOfUrl(row.repoUrl)
        } else {
            null
        }

    /** Pure visibility test (contract-tested). */
    fun isVisible(
        repo: RepoId?,
        enabled: Set<RepoId>
    ): Boolean = repo == null || repo in enabled

    fun isRowVisible(
        row: InstalledSource,
        enabled: Set<RepoId>
    ): Boolean = isVisible(repoOf(row), enabled)

    fun visibleRows(
        rows: List<InstalledSource>,
        enabled: Set<RepoId>
    ): List<InstalledSource> =
        rows.filter { isRowVisible(it, enabled) }

    /** Catalogue rows of a switched-off repo hide too,
     *  except the one repo the viewer explicitly opened
     *  from Repositories to browse/install ([openedRepo]
     *  — its installed sources still stay hidden until
     *  the repo is switched back on). */
    fun isCatalogueVisible(
        repoUrl: String?,
        enabled: Set<RepoId>,
        openedRepo: RepoId? = null
    ): Boolean {
        val repo = repoOfUrl(repoUrl) ?: return true
        return repo in enabled || repo == openedRepo
    }
}
