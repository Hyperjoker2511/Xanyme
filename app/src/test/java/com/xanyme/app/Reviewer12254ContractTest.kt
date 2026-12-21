package com.xanyme.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fresh-reviewer 1.22.54 fixes: source-text contracts
 * for roads that cannot run on the JVM here
 * (deadline registry, TV focus claim, twin registry,
 * Seanime isolate, session-road resolver).
 */
class Reviewer12254ContractTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java"),
            File("../app/src/main/java")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: error("source root not found")
        return File(root, path).let { it.readText() + splitGroupText(it) }
    }

    @Test
    fun abandonedDeadlineNeverGovernsLaterRequests() {
        val net = src(
            "eu/kanade/tachiyomi/network/NetworkHelper.kt"
        )
        assertTrue(net.contains("val cancelled"))
        assertTrue(net.contains("private fun liveEntries()"))
        assertTrue(
            net.contains("!it.cancelled.get() && " +
                "it.deadlineAtMs > now")
        )
        assertTrue(net.contains("entry.cancelled.set(true)"))
        // Known app-service hosts are never attributed
        // to a resolving candidate.
        assertTrue(net.contains("\"anilist.co\""))
        assertTrue(net.contains("\"github.com\""))
    }

    @Test
    fun sessionRoadDefersMatcherAndNamesBreakerWait() {
        val player = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        val sessionRoad = player.substringAfter(
            "Source-only road is the viewer's loading"
        )
        assertTrue(sessionRoad.contains("beginManualResolve()"))
        assertTrue(sessionRoad.contains("endManualResolve()"))
        assertTrue(sessionRoad.contains("rate-limited us"))
    }

    @Test
    fun tvNeighbourClaimKeysMatchRowIdentity() {
        val sources = src(
            "com/xanyme/app/ui/screens/SourcesScreen.kt"
        )
        assertTrue(
            sources.contains(
                "installedShown.map { " +
                    "installedIdentityKey(it) }"
            )
        )
    }

    @Test
    fun twinRegistryReconcilesAfterRegisterUnregister() {
        val loader = src(
            "com/xanyme/app/data/ExtensionLoader.kt"
        )
        assertTrue(
            loader.contains(
                "private fun reconcileAfterRegistryChange()"
            )
        )
        // register + unregister both reconcile; the
        // update road (promoteTwin=false) must not.
        assertTrue(
            loader.split("reconcileAfterRegistryChange()")
                .size >= 3
        )
        assertTrue(loader.contains("if (promoteTwin) {"))
    }

    @Test
    fun seanimeManualCallGetsFreshIsolate() {
        val runtime = src(
            "com/xanyme/app/data/SeanimeRuntime.kt"
        )
        val source = src(
            "com/xanyme/app/data/SeanimeSource.kt"
        )
        assertTrue(runtime.contains("var inCall"))
        assertTrue(source.contains("manual && it.inCall"))
        assertTrue(source.contains("session(manual)"))
        // Timeout cancels only the governing entry,
        // never every candidate for the source.
        assertTrue(!source.contains("cancelSource(id)"))
    }
    // 1.22.55 code-cleaning splits: a contract that read the
    // old big file now reads its split group together.
    private fun splitGroupText(file: File): String {
        val siblings = when (file.name) {
            "PlayerScreen.kt" -> listOf(
                "PlayerLogic.kt", "PlayerPanels.kt"
            )
            "SourcesScreen.kt" -> listOf(
                "SourcesHelpers.kt", "SourcesRows.kt"
            )
            "SettingsScreen.kt" -> listOf(
                "SettingsComponents.kt", "SettingsTv.kt"
            )
            "ExtensionLoader.kt" -> listOf(
                "LoadedExtensions.kt", "TwinSwitch.kt",
                "SourceRateGate.kt", "ExtensionBridge.kt"
            )
            else -> emptyList()
        }
        return siblings.joinToString("\n") { name ->
            File(file.parentFile, name)
                .takeIf { it.isFile }?.readText().orEmpty()
        }
    }

}
