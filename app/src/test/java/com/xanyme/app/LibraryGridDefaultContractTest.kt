package com.xanyme.app

import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.migrateLibraryView
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L1 Library poster-grid default (1.23.20 fix).
 *
 * The defect: the grid was claimed as the phone Library
 * default, but the phone face rendered it only when
 * `libraryView == "grid"` while the stored default was
 * "" (documented "phone list, TV grid"). Every fresh and
 * existing phone install therefore saw the vertical list
 * — the same rows as History — unless the viewer had
 * manually picked Grid in Settings. The TV face had the
 * opposite, correct rule (`== "list"` or grid).
 *
 * Pinned here: the one-time migration decision (existing
 * installs included), that a List pick made AFTER the
 * migration sticks, the phone rendering decision, all
 * seven status tabs, and that no History section or
 * history-table read remains inside Library.
 */
class LibraryGridDefaultContractTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    // ---- (a) The migration decision, exactly ----

    @Test
    fun existingInstalls_migrateToGridOnce_whateverWasStored() {
        // Unset (fresh), "" (the old phone-list default),
        // a stored "list" from the old era, "grid", and
        // garbage all land on the poster grid on the
        // first launch under the fixed build.
        for (stored in listOf(null, "", "list", "grid", "junk")) {
            assertEquals(
                "stored=$stored",
                AppearanceStore.LIBRARY_VIEW_GRID,
                migrateLibraryView(stored, gridDefaultApplied = false)
            )
        }
    }

    @Test
    fun afterMigration_explicitPicksStick_defaultIsGrid() {
        // A List picked after the migration is a real
        // choice and must survive every later init.
        assertEquals(
            AppearanceStore.LIBRARY_VIEW_LIST,
            migrateLibraryView("list", gridDefaultApplied = true)
        )
        assertEquals(
            AppearanceStore.LIBRARY_VIEW_GRID,
            migrateLibraryView("grid", gridDefaultApplied = true)
        )
        // "" = Default, and Default is the grid (the
        // libraryGrid decision below), never the list.
        assertEquals(
            "",
            migrateLibraryView("", gridDefaultApplied = true)
        )
        // Unset/garbage after migration: grid, not list.
        assertEquals(
            AppearanceStore.LIBRARY_VIEW_GRID,
            migrateLibraryView(null, gridDefaultApplied = true)
        )
        assertEquals(
            AppearanceStore.LIBRARY_VIEW_GRID,
            migrateLibraryView("junk", gridDefaultApplied = true)
        )
    }

    @Test
    fun storeDefaultsAndWiring_gridUnlessExplicitList() {
        val store = src("ui/theme/AppearanceStore.kt")
        // Pre-init state is grid: no list frame can paint
        // before init runs.
        assertTrue(
            store.contains(
                "var libraryView by mutableStateOf(LIBRARY_VIEW_GRID)"
            )
        )
        // The single decision both faces read.
        assertTrue(store.contains("val libraryGrid: Boolean"))
        assertTrue(
            store.contains("get() = libraryView != LIBRARY_VIEW_LIST")
        )
        // Init runs the migration and writes value + flag
        // together, once.
        assertTrue(store.contains("migrateLibraryView("))
        assertTrue(
            store.contains(
                "putBoolean(KEY_LIBRARY_VIEW_GRID_DEFAULT_V1, true)"
            )
        )
        // Every explicit pick also sets the flag, so a
        // post-migration List can never be force-migrated.
        val setter = store.substringAfter("fun setLibraryView")
            .substringBefore("fun setLibrarySort")
        assertTrue(
            setter.contains("KEY_LIBRARY_VIEW_GRID_DEFAULT_V1")
        )
        // The old face-default contract is gone.
        assertFalse(store.contains("phone list, TV grid"))
    }

    // ---- (b) Phone rendering + tabs + no History ----

    @Test
    fun phoneLibrary_rendersPosterGridByDefault_allTabs_noHistory() {
        val lib = src("ui/screens/LibraryScreen.kt")
        // Phone decision routes through libraryGrid; the
        // inverted `== "grid"` check (default = list) is
        // gone from the rendering code.
        assertTrue(
            lib.contains(
                "val phoneGrid =\n" +
                    "            com.xanyme.app.ui.theme" +
                    ".AppearanceStore.libraryGrid"
            )
        )
        assertFalse(
            lib.contains("AppearanceStore.libraryView == \"grid\"")
        )
        // The grid branch is the chunked poster grid.
        assertTrue(lib.contains("if (phoneGrid) {"))
        assertTrue(lib.contains("shownEntries.chunked(phoneGridCols)"))
        assertTrue(lib.contains("PosterCard("))
        // All seven status tabs, phone chips and counts.
        for (tab in listOf(
            "\"ALL\" to \"All\"",
            "\"WATCHING\" to \"Watching\"",
            "\"PLANNING\" to \"Watchlist\"",
            "\"COMPLETED\" to \"Completed\"",
            "\"REPEATING\" to \"Rewatching\"",
            "\"ON_HOLD\" to \"On hold\"",
            "\"DROPPED\" to \"Dropped\""
        )) {
            assertTrue("missing tab $tab", lib.contains(tab))
        }
        for (status in listOf(
            "ALL", "WATCHING", "PLANNING", "COMPLETED",
            "REPEATING", "ON_HOLD", "DROPPED"
        )) {
            assertTrue(
                "missing count $status",
                lib.contains("\"$status\" to")
            )
        }
        // No History section inside Library, and Library
        // no longer even reads the history table (History
        // is its own screen; history rows alone must not
        // keep an empty Library looking populated).
        assertFalse(lib.contains("db.history()"))
        assertFalse(lib.contains("history.take(20)"))
        assertFalse(lib.contains("MobileSectionTitle(\n                        \"History\""))
        assertFalse(lib.contains("history.isNotEmpty()"))
        assertTrue(lib.contains("if (library.isEmpty()) {"))
    }

    @Test
    fun settingsLabelsSayDefaultIsGrid_bothFaces() {
        val phone = src("ui/screens/SettingsScreen.kt")
        val tv = src("ui/screens/SettingsTv.kt")
        assertTrue(phone.contains("\"\" to \"Default (Grid)\""))
        assertTrue(tv.contains("\"\" to \"Default (Grid)\""))
        assertTrue(tv.contains("else -> \"Default (Grid)\""))
    }
}
