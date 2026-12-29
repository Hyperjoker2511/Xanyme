package com.xanyme.app

import com.xanyme.app.ui.theme.AppearanceStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch E (final-week proof) card glow fix: glow-
 * conditional padding/spacing on TV Home rows, phone
 * Home rows and the Search / SourceBrowse / Browse
 * grids (Library pattern extended), backed-card shadow
 * outside the clip, glow OFF pixel-identical (every
 * geometry value falls back to the shipped number),
 * optional coloured ring beside Card glow (default
 * off, works alone), no row-height jump when toggling
 * (TV Home title gap becomes top content padding;
 * phone Home spacer compensates; phone grids' side
 * padding compensates the wider gaps so card size is
 * unchanged), TV focus ring drawn inside the tile so
 * it is never clipped. Pure defaults driven directly;
 * Compose wiring is source-traced. Device proof still
 * owed — nothing here claims phone/TV behaviour.
 */
class PatchECardGlowTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    @Test
    fun ringDefaultOffAndStoreWiring() {
        assertFalse(AppearanceStore.cardGlow)
        assertFalse(AppearanceStore.cardGlowRing)
        assertFalse(AppearanceStore.glowRoom)
        val store = src("ui/theme/AppearanceStore.kt")
        assertTrue(store.contains("KEY_CARD_GLOW_RING"))
        assertTrue(
            store.contains(
                "cardGlowRing = p.getBoolean(KEY_CARD_GLOW_RING, false)"
            )
        )
        assertTrue(store.contains("fun setCardGlowRing("))
        // Weak-device hard cap (1.22.72): the glow shadow
        // (and its room) is capped on Weak even when Card
        // glow is picked by hand — Common.cardGlowShadow
        // gates the same way — while the cheap ring and
        // its headroom always apply.
        assertTrue(
            store.contains(
                "val glowRoom: Boolean get() = " +
                    "cardGlowRing || (cardGlow && !DeviceTier.weak)"
            )
        )
    }

    @Test
    fun ringRowsBesideCardGlowBothFaces() {
        val phone = src("ui/screens/SettingsScreen.kt")
        val tv = src("ui/screens/SettingsTv.kt")
        assertTrue(phone.contains("\"Card glow ring\""))
        assertTrue(phone.contains("AppearanceStore.cardGlowRing"))
        assertTrue(phone.contains("setCardGlowRing(context, it)"))
        assertTrue(tv.contains("title = \"Card glow ring\""))
        assertTrue(tv.contains("checked = AppearanceStore.cardGlowRing"))
        assertTrue(tv.contains("setCardGlowRing(context, it)"))
        // Beside Card glow: ring row follows glow row.
        assertTrue(
            phone.indexOf("\"Card glow\"") <
                phone.indexOf("\"Card glow ring\"")
        )
        assertTrue(
            tv.indexOf("title = \"Card glow\"") <
                tv.indexOf("title = \"Card glow ring\"")
        )
    }

    @Test
    fun backedShadowOutsideClip() {
        val common = src("ui/components/Common.kt")
        // Backed block: shadow/ring before clip.
        val backed = common.indexOf("Patch E: the backed block")
        assertTrue(backed >= 0)
        val backedBlock = common.substring(backed, backed + 900)
        assertTrue(
            backedBlock.indexOf("cardGlowShadow") <
                backedBlock.indexOf(".clip(cardShape)")
        )
        // Ring drawn on top, inset inside the bounds.
        assertTrue(common.contains("fun Modifier.cardGlowRing("))
        assertTrue(common.contains("drawWithContent"))
        val source = src("ui/screens/SourceBrowseScreen.kt")
        val srcBacked = source.indexOf("Patch E: glow shadow + ring OUTSIDE")
        assertTrue(srcBacked >= 0)
        val srcBlock = source.substring(srcBacked, srcBacked + 700)
        assertTrue(
            srcBlock.indexOf("cardGlowShadow") <
                srcBlock.indexOf(".clip(cardShape)")
        )
    }

    @Test
    fun tvFocusRingInsideTileAndOptInOnly() {
        val focus = src("ui/tv/TvFocus.kt")
        assertTrue(focus.contains("glowRing: Boolean = false"))
        // 1.23.9 clearer inset ring: 4dp, glow ring 5dp.
        assertTrue(focus.contains("if (ring) 5.dp else 4.dp"))
        assertTrue(focus.contains("color = if (ring) glowColor else ringColor"))
        assertTrue(focus.contains(".zIndex(if (focused) 1f else 0f)"))
        // Poster cards opt in; chips/buttons do not.
        val home = src("ui/screens/HomeScreen.kt")
        assertTrue(home.split("glowRing = true").size - 1 == 2)
        val library = src("ui/screens/LibraryScreen.kt")
        assertTrue(library.split("glowRing = true").size - 1 == 2)
        assertFalse(
            src("ui/screens/SearchScreen.kt")
                .contains("glowRing = true")
        )
    }

    @Test
    fun glowRoomGeometryOffIsShipped() {
        val home = src("ui/screens/HomeScreen.kt")
        // TV rows: room from the title gap, container
        // widened by the room given back, gap widens.
        assertTrue(home.contains("SECTION_TITLE_GAP - glowPadU"))
        assertTrue(home.contains("SECTION_TITLE_PAD_L - glowPadU"))
        assertTrue(home.contains("val glowPadU = if (glowRoom) 14f else 0f"))
        // Phone rows: padding/gap widen, spacer compensates.
        assertTrue(home.contains("if (glowRoom) 22.dp else 16.dp"))
        assertTrue(home.contains("if (glowRoom) 18.dp else 12.dp"))
        val search = src("ui/screens/SearchScreen.kt")
        assertTrue(search.contains("sidePad - 6.dp"))
        assertTrue(search.contains("val gridPadU = if (tvSearchGlowRoom) 14f else 0f"))
        val browse = src("ui/screens/BrowseScreen.kt")
        assertTrue(browse.contains("browseGlowRoom"))
        assertTrue(browse.contains("ad.dp(if (browseGlowRoom) 18f else 12f)"))
        val source = src("ui/screens/SourceBrowseScreen.kt")
        assertTrue(source.contains("sourceGlowRoom"))
        assertTrue(source.contains("ad.dp(if (sourceGlowRoom) 18f else 12f)"))
        val library = src("ui/screens/LibraryScreen.kt")
        assertTrue(library.contains("AppearanceStore.glowRoom"))
    }
}
