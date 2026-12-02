package com.xanyme.app

import com.xanyme.app.ui.screens.installedCountText
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The honest-counting contract behind the 1.3.0 uninstall fix.
 *
 * The owner's two complaints were one confusion: Manage said
 * "4 installed" (extension FILES) while the Sources tab listed
 * the same install's 11+ sections (SOURCES), and neither number
 * named its unit — so the sections read as missing and the
 * extension read as four things. Every installed count in the
 * app now goes through [installedCountText], which names both
 * units; these pins hold that wording (units always named,
 * singulars exact). The removal wiring itself — long-press
 * reachability on the rows, the shared
 * uninstallExtensionEverywhere routine clearing verdicts and
 * pairings as well as rows and picks — is structural and stays
 * box-proof, like the other focus/dispatch work in this tree.
 */
@RunWith(RobolectricTestRunner::class)
class UninstallReachabilityContractTest {

    @Test
    fun countText_namesBothUnits() {
        assertEquals("4 extensions  •  15 sources", installedCountText(4, 15))
        assertEquals("4 extensions  •  11 sources", installedCountText(4, 11))
    }

    @Test
    fun countText_singularsAreExact() {
        assertEquals("1 extension  •  1 source", installedCountText(1, 1))
        assertEquals("1 extension  •  9 sources", installedCountText(1, 9))
        assertEquals("3 extensions  •  1 source", installedCountText(3, 1))
    }

    @Test
    fun countText_zeroIsHonest() {
        assertEquals("0 extensions  •  0 sources", installedCountText(0, 0))
    }
}
