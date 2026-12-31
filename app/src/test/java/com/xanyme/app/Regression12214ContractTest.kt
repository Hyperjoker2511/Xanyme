package com.xanyme.app

import com.xanyme.app.ui.screens.SubtitleCandidate
import com.xanyme.app.ui.screens.canonicalLanguageName
import com.xanyme.app.ui.screens.subtitleAutoPickIndex
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.14 guards (rows 117-121): poster fallback chain,
 * Sources search height + breathing spacing, TV Home Left
 * exits to the rail gate (never Default), dub English
 * subtitle Auto pick + one row per language folding.
 * Device behaviour is owner phone+box proof.
 */
class Regression12214ContractTest {

    private fun source(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/$path"),
            File("src/main/java/$path")
        )
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun dubEnglishAutoPickBeatsHindiFirstOrder() {
        val candidates = listOf(
            SubtitleCandidate("hi", "Hindi", 0, 0, true),
            SubtitleCandidate("en", "English", 0, 0, true)
        )
        assertEquals(1, subtitleAutoPickIndex(candidates, "English"))
    }

    @Test
    fun languageVariantsFoldToOneRow() {
        assertEquals("English", canonicalLanguageName("US English"))
        assertEquals("English", canonicalLanguageName("British English"))
        assertEquals(null, canonicalLanguageName("CC"))
        assertEquals("English", canonicalLanguageName("en-US"))
    }

    @Test
    fun posterFallbackAndSourcesAndNavWiring() {
        val details = source(
            "com/xanyme/app/ui/screens/DetailsScreen.kt"
        )
        assertTrue(details.contains("private fun DetailsPoster"))
        assertTrue(details.contains("onError = { if (attempt == idx)"))
        assertTrue(details.contains("media.bannerImage"))
        val sources = source(
            "com/xanyme/app/ui/screens/SourcesScreen.kt"
        )
        assertFalse(sources.contains(".height(44.dp)"))
        val home = source(
            "com/xanyme/app/ui/screens/HomeScreen.kt"
        )
        assertTrue(home.contains("FocusDirection.Enter"))
        assertTrue(home.contains("leftTarget = LocalTvShellFocus.current"))
        val player = source(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        // Blank pref never forces English: the source
        // default wins (sentinel matches no language, so
        // no file is flagged DEFAULT by us).
        assertTrue(
            player.contains(
                "else -> prefSubLang.ifBlank {\n" +
                    "                    \"source-default\"\n" +
                    "                }"
            )
        )
        assertFalse(
            player.contains(
                "prefSubLang.ifBlank { \"English\" }"
            )
        )
        assertTrue(player.contains("val representatives = textTracks"))
    }
}
