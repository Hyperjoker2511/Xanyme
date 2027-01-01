package com.xanyme.app

import com.xanyme.app.data.StreamWalkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.22.44 architecture contracts: domain-failure
 * short-circuit, Sub/Dub non-crossing, budget arithmetic.
 * Pure policy driven directly — the walk wiring in
 * ExtensionBridge is traced, device proof owed.
 */
class StreamWalkPolicyTest {

    private fun key(name: String, url: String = "https://source.example/play/x") =
        StreamWalkPolicy.domainKey(7L, name, url)

    @Test
    fun sameFamilyQualitiesShareOneDomainGroup() {
        val sub1080 = key("Soft sub · 1080p · Yameii")
        val sub720 = key("Soft sub · 720p · Yameii")
        val dub = key("Dub · English · 1080p · Yameii")
        assertEquals(sub1080, sub720)
        // Side is part of the key: a Sub failure never
        // skips the Dub sibling of the same provider.
        assertTrue(sub1080 != dub)
    }

    @Test
    fun languageAndSideSeparateDomainGroups() {
        val site = "https://site.example/ep"
        // Abyss Hindi != Abyss Japanese.
        assertTrue(
            key("Hindi Dub - Abyss", site) !=
                key("Japanese Dub - Abyss", site)
        )
        assertEquals(
            key("Hindi Dub - Abyss", site),
            key("Hindi Dub - Abyss 720p", site)
        )
        // AnimeX shape: Sub and Dub of one provider
        // (hosterUrl slug|ep|type|provider) separate.
        assertTrue(
            StreamWalkPolicy.domainKey(
                7L, "ProviderA (Sub)", "slug|1|sub|providera"
            ) != StreamWalkPolicy.domainKey(
                7L, "ProviderA (Dub)", "slug|1|dub|providera"
            )
        )
        // Repo shape: Filemoon per language separates.
        assertTrue(
            key("Filemoon - Hindi", site) !=
                key("Filemoon - English", site)
        )
        // Unnamed/generic never collapse unrelated rows.
        assertTrue(
            StreamWalkPolicy.domainKey(
                7L, "", "https://a.example/embed/1"
            ) != StreamWalkPolicy.domainKey(
                7L, "", "https://b.example/embed/2"
            )
        )
        assertTrue(
            key("Server", "https://site.example/embed/1") !=
                key("Server", "https://site.example/embed/2")
        )
        assertTrue(
            key("Default", "https://site.example/embed/1") !=
                key("Mirror", "https://site.example/embed/2")
        )
    }

    @Test
    fun differentServerFamiliesStaySeparate() {
        val vid = StreamWalkPolicy.domainKey(
            7L, "Vid · Soft sub", "https://kickassanime.example/ep"
        )
        val bird = StreamWalkPolicy.domainKey(
            7L, "Bird · Hard sub", "https://kickassanime.example/ep"
        )
        assertTrue(vid != bird)
    }

    @Test
    fun domainFailureSkipsRemainingSameDomainQualities() {
        val gate = StreamWalkPolicy.WalkGate("soft")
        val k = key("Soft sub · 1080p · Yameii")
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            gate.decide(k, "soft")
        )
        // 1.23.28: a timeout is ITEM — it poisons NO
        // sibling; the other qualities keep their
        // serial try inside the one deadline.
        gate.recordFailure(
            k,
            StreamWalkPolicy.classifyFailure(
                "TimeoutException", "server timed out", null
            )
        )
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            gate.decide(key("Soft sub · 720p · Yameii"), "soft")
        )
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            gate.decide(key("Soft sub · 360p · Yameii"), "soft")
        )
        // Only a 429 / bot-challenge is DOMAIN and
        // skips the remaining same-domain qualities.
        gate.recordFailure(
            k,
            StreamWalkPolicy.classifyFailure(
                "HttpException", "HTTP 429", 429
            )
        )
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_DOMAIN,
            gate.decide(key("Soft sub · 720p · Yameii"), "soft")
        )
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_DOMAIN,
            gate.decide(key("Soft sub · 360p · Yameii"), "soft")
        )
    }

    @Test
    fun itemFailureTriesSiblingQuality() {
        val gate = StreamWalkPolicy.WalkGate("soft")
        val k = key("Soft sub · 1080p · Yameii")
        gate.recordFailure(
            k,
            StreamWalkPolicy.classifyFailure(
                "HttpException", "HTTP 404", 404
            )
        )
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            gate.decide(key("Soft sub · 720p · Yameii"), "soft")
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            StreamWalkPolicy.classifyFailure(
                "IllegalStateException",
                "Server X gave no videos", null
            )
        )
    }

    @Test
    fun domainSignalsClassifyDomain() {
        // ONLY 429 / bot-challenge stops siblings
        // (DOMAIN). Everything else is ITEM: timeout,
        // connect, DNS, 403/419/5xx poison no sibling.
        for ((name, msg, code) in listOf(
            Triple("HttpException", "HTTP 429", 429),
            Triple(
                "HttpException",
                "cf-mitigated: challenge", 403
            )
        )) {
            assertEquals(
                "$name $msg",
                StreamWalkPolicy.FailureKind.DOMAIN,
                StreamWalkPolicy.classifyFailure(name, msg, code)
            )
        }
        for ((name, msg, code) in listOf(
            Triple("TimeoutException", "timed out", null),
            Triple(
                "ConnectException", "failed to connect", null
            ),
            Triple(
                "UnknownHostException", "no host", null
            ),
            Triple("HttpException", "HTTP 403", 403),
            Triple("HttpException", "HTTP 419", 419),
            Triple("HttpException", "HTTP 503", 503)
        )) {
            assertEquals(
                "$name $msg",
                StreamWalkPolicy.FailureKind.ITEM,
                StreamWalkPolicy.classifyFailure(name, msg, code)
            )
        }
    }

    @Test
    fun walkNeverCrossesSubDubSilently() {
        val softGate = StreamWalkPolicy.WalkGate("soft")
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_OTHER_TYPE,
            softGate.decide(key("Dub · English · 1080p · Yameii"), "dub")
        )
        val dubGate = StreamWalkPolicy.WalkGate("dub")
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_OTHER_TYPE,
            dubGate.decide(key("Soft sub · 1080p · Yameii"), "soft")
        )
        // Unstated type is never a crossing.
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            softGate.decide(key("Yameii 1080p"), "")
        )
    }

    @Test
    fun budgetsFitInsideEachOther() {
        val p = StreamWalkPolicy
        // Manual room: list 12 + first 18 + later 15 +
        // later 15 = 60 total, 48 extraction walk — at
        // least three full tries.
        // Shortened walk (1.23.29): list 8 + first 12
        // + later 10 inside a ~35s walk; slow servers
        // cut to pending sooner, hand tap keeps full.
        assertEquals(8_000L, p.HOSTER_LIST_MS)
        assertEquals(12_000L, p.FIRST_CANDIDATE_MS)
        assertEquals(10_000L, p.LATER_CANDIDATE_MS)
        assertEquals(27_000L, p.WALK_MANUAL_MS)
        assertEquals(35_000L, p.WALK_EXTENDED_MS)
        assertTrue(
            p.HOSTER_LIST_MS + p.FIRST_CANDIDATE_MS +
                p.LATER_CANDIDATE_MS <= p.WALK_EXTENDED_MS
        )
        assertTrue(p.WALK_EXTENDED_MS < p.BRIDGE_MANUAL_MS)
        assertTrue(p.BRIDGE_MANUAL_MS < p.PLAYER_VIDEO_ATTEMPT_MS)
        assertTrue(
            p.TITLE_MATCH_MS + p.PLAYER_VIDEO_ATTEMPT_MS <
                p.RESOLVE_TOTAL_MANUAL_MS
        )
        // Background/self-test stays short, unchanged.
        assertEquals(8_000L, p.HOSTER_LIST_BACKGROUND_MS)
        assertEquals(10_000L, p.FIRST_CANDIDATE_BACKGROUND_MS)
        assertEquals(8_000L, p.LATER_CANDIDATE_BACKGROUND_MS)
        assertEquals(24_000L, p.WALK_BACKGROUND_MS)
        assertTrue(p.WALK_BACKGROUND_MS < p.BRIDGE_BACKGROUND_MS)
        assertTrue(
            p.BRIDGE_BACKGROUND_MS <
                p.PLAYER_VIDEO_ATTEMPT_BACKGROUND_MS
        )
        // Resolve share: 8s manual, 5s background.
        assertEquals(8_000L, p.resolveShareMs(true))
        assertEquals(5_000L, p.resolveShareMs(false))
        // Manual pending pick: fresh full 18s budget.
        assertEquals(18_000L, p.MANUAL_PENDING_MS)
        assertEquals(18_000L, p.REMAINING_HOSTER_MS)
        assertTrue(p.CLEARANCE_FAST_BAIL_MS < p.FIRST_CANDIDATE_MS)
    }

    @Test
    fun statedTypesReadPlainly() {
        assertEquals("soft", StreamWalkPolicy.statedType("Soft sub · 1080p"))
        assertEquals("dub", StreamWalkPolicy.statedType("Dub · English"))
        assertEquals("hard", StreamWalkPolicy.statedType("Hard sub"))
        assertEquals("", StreamWalkPolicy.statedType("Yameii 1080p"))
        // Generic Sub is its OWN type, never soft.
        assertEquals("sub", StreamWalkPolicy.statedType("Sub · 1080p"))
        assertEquals("sub", StreamWalkPolicy.statedType("Vid Subbed"))
        // Both sides stated is MULTI (dual hoster):
        // neutral, carrying both sides — never
        // unstated and never word-order Dub/Sub.
        assertEquals(
            "multi", StreamWalkPolicy.statedType("Sub/Dub · Vid")
        )
        assertEquals(
            "multi",
            StreamWalkPolicy.statedType("Dub Soft sub · Vid")
        )
        assertEquals(
            "sub", StreamWalkPolicy.sideOf("sub")
        )
        assertEquals(
            "dub", StreamWalkPolicy.sideOf("dub")
        )
        // Multi is neutral: no gate skips it.
        assertEquals("", StreamWalkPolicy.sideOf("multi"))
    }

    @Test
    fun opaqueInternalDataAndMemoNeverMinedForType() {
        val p = StreamWalkPolicy
        // 1.23.27: internalData / memo are opaque
        // extension state — even a literal type key
        // in them states nothing to the host.
        assertEquals(
            "",
            p.statedTypeOf("Vid", emptyList(), "type=dub")
        )
        assertEquals(
            "",
            p.statedTypeOf(
                "Vid", emptyList(), "",
                "{\"type\":\"soft-sub\"}"
            )
        )
        assertEquals(
            "",
            p.statedTypeOf(
                "Vid", emptyList(), "kind: subtitle"
            )
        )
        assertEquals(
            "",
            p.statedTypeOf(
                "Vid", emptyList(), "slug|1|sub|provider"
            )
        )
        assertEquals("", p.statedTypeFromKeyedText("type=dub"))
        // Name and carried titles still state type.
        assertEquals(
            "dub",
            p.statedTypeOf(
                "Vid Dub", emptyList(), "type=soft-sub"
            )
        )
        assertEquals(
            "soft",
            p.statedTypeOf(
                "Vid", listOf("Soft sub 1080p"),
                "type=dub", "{\"type\":\"dub\"}"
            )
        )
        // Status: name/status field only, never
        // mined out of opaque memo/internalData.
        assertEquals(
            "",
            p.hosterStatusText(
                "Vid", "", "{\"status\":\"working\"}"
            )
        )
        assertEquals(
            "Working", p.hosterStatusText("Vid [Working]")
        )
        assertEquals(
            "Error",
            p.hosterStatusText("Vid", "", "", "ERROR")
        )
        assertEquals(
            "", p.hosterStatusText("Vid", "", "", "IDLE")
        )
    }

    @Test
    fun sameNameTwinsKeepDistinctPendingKeys() {
        val p = StreamWalkPolicy
        fun key(
            index: Int, internal: String, memo: String = ""
        ) = p.hosterPendingKey(
            "Vid", "https://embed.example/v/1", internal,
            emptyList(), hosterIndex = index,
            memoText = memo
        )
        val sub = key(1, "type=sub")
        val soft = key(2, "type=soft-sub")
        val dub = key(3, "type=dub")
        assertEquals(3, setOf(sub, soft, dub).size)
        // Same type, same address: index alone separates.
        assertTrue(key(1, "type=sub") != key(4, "type=sub"))
        // Opaque identity carried whole separates
        // same-index twins without being parsed.
        assertTrue(
            key(1, "", "{\"type\":\"sub\"}") !=
                key(1, "", "{\"type\":\"dub\"}")
        )
        // Identical facts + index: same slot.
        assertEquals(sub, key(1, "type=sub"))
        // Identical twins: index alone separates,
        // every listed slot exactly once.
        val twins = (0..2).map { key(it, "same") }
        assertEquals(3, twins.toSet().size)
        // Carried titles (filled by extraction)
        // never move the slot.
        assertEquals(
            p.hosterPendingKey(
                "Vid", "https://embed.example/v/1",
                "same", emptyList(), hosterIndex = 1
            ),
            p.hosterPendingKey(
                "Vid", "https://embed.example/v/1",
                "same", listOf("Dub 1080p"),
                hosterIndex = 1
            )
        )
    }

    @Test
    fun breakerCooldownStatedWaitWinsClamped() {
        assertEquals(30L, StreamWalkPolicy.breakerCooldownSeconds(30, 1))
        assertEquals(600L, StreamWalkPolicy.breakerCooldownSeconds(9_999, 1))
        assertEquals(1L, StreamWalkPolicy.breakerCooldownSeconds(0, 1))
    }

    @Test
    fun breakerCooldownEscalatesWithoutStatedWait() {
        assertEquals(60L, StreamWalkPolicy.breakerCooldownSeconds(null, 1))
        assertEquals(180L, StreamWalkPolicy.breakerCooldownSeconds(null, 2))
        assertEquals(600L, StreamWalkPolicy.breakerCooldownSeconds(null, 3))
        assertEquals(600L, StreamWalkPolicy.breakerCooldownSeconds(null, 9))
    }

    @Test
    fun stageWordsAreCleanLoading() {
        // Patch A (owner: clean loading): no server/
        // source/resolving names and no verifying
        // jargon in player UI — names live in
        // Diagnostics / Copy report only.
        assertEquals(
            "",
            StreamWalkPolicy.stageFetchingServers("ExampleSource")
        )
        assertEquals(
            "",
            StreamWalkPolicy.stageResolving("Soft sub 1080p")
        )
        assertEquals(
            "",
            StreamWalkPolicy.stageVerifying("Yameii")
        )
        // The rate-limited wait stays plain and named-free.
        assertTrue(
            StreamWalkPolicy.stageRateLimited(45)
                .contains("45")
        )
        // Still-loading timing rides the existing 9s bar
        // (inside the owner's ~8-10s), caps unchanged.
        assertEquals(8_000L, StreamWalkPolicy.CLEARANCE_FAST_BAIL_MS)
    }

    @Test
    fun streamHealthSeparateFromCatalog() {
        val h = com.xanyme.app.data.SourceHealth
        h.set(4242L, com.xanyme.app.data.SourceStatus.Working("catalog"))
        h.markStreamFailing(4242L, "timed out")
        assertTrue(
            h.statusOf(4242L) is
                com.xanyme.app.data.SourceStatus.Working
        )
        assertTrue(
            h.streamStatusOf(4242L) is
                com.xanyme.app.data.StreamStatus.Failing
        )
        assertTrue(
            h.streamFailingWords(4242L)!!.contains("stream failing")
        )
        h.markStreamReady(4242L)
        assertEquals(null, h.streamFailingWords(4242L))
        h.remove(4242L)
    }

    @Test
    fun genericNamesDoNotFalseGroup() {
        // Server 1 failing must not skip Server 2.
        val s1 = key("Server 1", "https://site.example/ep")
        val s2 = key("Server 2", "https://site.example/ep")
        assertTrue(s1 != s2)
        assertEquals(s1, key("Server 1", "https://site.example/ep"))
        // Quality-only generic names stay distinct too.
        assertTrue(
            key("1080p", "https://site.example/ep") !=
                key("720p", "https://site.example/ep")
        )
    }

    @Test
    fun mirrorAndQualityNamesGroup() {
        val base = key("Yameii · Soft sub · 1080p")
        assertEquals(base, key("Yameii mirror · Soft sub · FHD"))
        assertEquals(base, key("Yameii2 · Soft sub · HD"))
        // Dub side and unstated side are other groups.
        assertTrue(base != key("Yameii2 · Dub · HD"))
        assertTrue(base != key("Mirror Yameii · SD"))
        // cdn subdomain is the same road.
        assertEquals(
            StreamWalkPolicy.domainKey(
                7L, "Yameii 1080p", "https://cdn.source.example/x"
            ),
            StreamWalkPolicy.domainKey(
                7L, "Yameii 720p", "https://source.example/x"
            )
        )
    }

    @Test
    fun classificationDomainSignalsBeatItemWords() {
        // Challenge page containing "not found" = DOMAIN.
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN,
            StreamWalkPolicy.classifyFailure(
                "HttpException",
                "cf-mitigated: challenge — page not found",
                403
            )
        )
        // A timeout is ITEM even with item words
        // beside it: it stops no sibling.
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            StreamWalkPolicy.classifyFailure(
                "TimeoutException",
                "timed out, video not found", null
            )
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN,
            StreamWalkPolicy.classifyFailure(
                "HttpException",
                "HTTP 429 too many requests, not found", 429
            )
        )
        // Plain item still item.
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            StreamWalkPolicy.classifyFailure(
                "HttpException", "HTTP 404 not found", 404
            )
        )
    }

    @Test
    fun failoverTypeGateSides() {
        val p = StreamWalkPolicy
        // Soft viewer, Dub-only source: skipped in auto.
        assertTrue(!p.failoverTypeAllowed("soft", listOf("dub", "dub")))
        assertTrue(!p.failoverTypeAllowed("hard", listOf("dub")))
        // Dub viewer, sub-only: skipped.
        assertTrue(!p.failoverTypeAllowed("dub", listOf("soft", "hard")))
        // Same side / unstated / mixed: allowed.
        assertTrue(p.failoverTypeAllowed("soft", listOf("hard")))
        assertTrue(p.failoverTypeAllowed("soft", listOf("")))
        assertTrue(p.failoverTypeAllowed("soft", listOf("dub", "soft")))
        assertTrue(p.failoverTypeAllowed(null, listOf("dub")))
        assertTrue(p.failoverTypeAllowed("dub", emptyList()))
    }

    @Test
    fun drainBoundsAndRetain() {
        val p = StreamWalkPolicy
        assertEquals(
            StreamWalkPolicy.DrainDecision.TRY,
            p.drainDecision("a|b", emptySet(), 0L, 0)
        )
        assertEquals(
            StreamWalkPolicy.DrainDecision.RETAIN_FAILED_DOMAIN,
            p.drainDecision("a|b", setOf("a|b"), 0L, 0)
        )
        // Explicit Load-all asks every listed slot
        // exactly once, serially: NO elapsed/count cap
        // hides the rest (1.23.28) — at and far past
        // the old 60s / 8-hoster bounds it still tries.
        assertEquals(
            StreamWalkPolicy.DrainDecision.TRY,
            p.drainDecision("a|b", emptySet(), p.DRAIN_TOTAL_MS, 0)
        )
        assertEquals(
            StreamWalkPolicy.DrainDecision.TRY,
            p.drainDecision(
                "a|b", emptySet(), 0L, p.DRAIN_MAX_HOSTERS
            )
        )
        assertEquals(
            StreamWalkPolicy.DrainDecision.TRY,
            p.drainDecision(
                "a|b", emptySet(),
                p.DRAIN_TOTAL_MS * 10, p.DRAIN_MAX_HOSTERS * 10
            )
        )
        // Legacy bound constants stay stated for the
        // per-hoster cap; they no longer stop a drain.
        assertEquals(60_000L, p.DRAIN_TOTAL_MS)
        assertEquals(8, p.DRAIN_MAX_HOSTERS)
        assertEquals(18_000L, p.REMAINING_HOSTER_MS)
        assertTrue(
            p.RESOLVE_TOTAL_MANUAL_MS >
                p.TITLE_MATCH_MS + p.PLAYER_VIDEO_ATTEMPT_MS
        )
        assertTrue(p.POST_PROCESS_RESERVE_MS < p.FIRST_CANDIDATE_MS)
    }

    @Test
    fun lateResultGenerationGuard() {
        val g = StreamWalkPolicy.GenerationGuard()
        val gen = g.begin()
        assertTrue(g.accept(gen))
        g.invalidate() // timeout abandons the child
        assertTrue(!g.accept(gen))
        val gen2 = g.begin()
        assertTrue(g.accept(gen2))
        assertTrue(!g.accept(gen))
    }

    @Test
    fun breakerPersistenceShapeAndHonestWords() {
        val p = StreamWalkPolicy
        val line = p.encodeBreaker(42L, "stream", 9_999_999L, 2)
        val decoded = p.decodeBreaker(line, 1_000L)!!
        assertEquals(42L, decoded[0])
        assertEquals("stream", decoded[1])
        assertEquals(2, decoded[3])
        assertEquals(null, p.decodeBreaker("junk", 0L))
        assertEquals(
            null, p.decodeBreaker("1|stream|10|0", 1_000L)
        )
        assertTrue(
            p.rateLimitedWords(60, statedBySite = false)
                .contains("the app is waiting")
        )
        assertTrue(
            p.rateLimitedWords(60, statedBySite = true)
                .contains("it asked to wait")
        )
    }

    @Test
    fun preservedOriginIsOurs() {
        assertTrue(
            com.xanyme.app.data.SourceOrigin.isOurs(
                com.xanyme.app.data.SourceOrigin.PRESERVED
            )
        )
        assertTrue(
            com.xanyme.app.data.SourceOrigin.isOurs(
                com.xanyme.app.data.SourceOrigin.PACK
            )
        )
        assertTrue(
            !com.xanyme.app.data.SourceOrigin.isOurs(
                com.xanyme.app.data.SourceOrigin.REPO
            )
        )
    }

    @Test
    fun builtinRemovalMigration() {
        val o = com.xanyme.app.data.SourceOrigin
        val ours =
            "eu.kanade.tachiyomi.animeextension.all.miruro"
        // Legacy builtin row converts to preserved.
        assertEquals(
            o.PRESERVED,
            o.migratedOrigin(ours, o.BUILTIN, "builtin://x")
        )
        assertEquals(
            o.PRESERVED, o.migratedOrigin(ours, null, "")
        )
        assertEquals(
            o.PRESERVED,
            o.migratedOrigin(
                ours, o.REPO,
                "builtin://xanyme/regional/index.min.json"
            )
        )
        // Pack/file/repo copies never convert.
        assertEquals(null, o.migratedOrigin(ours, o.PACK, "pack://x"))
        assertEquals(null, o.migratedOrigin(ours, o.FILE, "file://x"))
        assertEquals(
            null, o.migratedOrigin(ours, o.PRESERVED, "")
        )
        // Other packages never convert.
        assertEquals(
            null,
            o.migratedOrigin(
                "eu.kanade.tachiyomi.animeextension.en.other",
                o.BUILTIN, "builtin://x"
            )
        )
        assertEquals(null, o.migratedOrigin(null, o.BUILTIN, ""))
    }

    @Test
    fun walkGateHardSoftSameSideAutoTried() {
        // P1-A: hard<->soft is one side, never a
        // crossing; only sub<->dub is skipped.
        val hardGate = StreamWalkPolicy.WalkGate("hard")
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            hardGate.decide(key("Soft sub · Yameii"), "soft")
        )
        val softGate = StreamWalkPolicy.WalkGate("soft")
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            softGate.decide(key("Hard sub · Bird"), "hard")
        )
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_OTHER_TYPE,
            hardGate.decide(key("Dub · Yameii"), "dub")
        )
        val dubGate = StreamWalkPolicy.WalkGate("dub")
        assertEquals(
            StreamWalkPolicy.Decision.SKIP_OTHER_TYPE,
            dubGate.decide(key("Hard sub · Bird"), "hard")
        )
    }

    @Test
    fun statedTypeOfHosterWinsMixedTitlesUnstated() {
        val p = StreamWalkPolicy
        // Hoster name stated: titles cannot override.
        assertEquals(
            "dub",
            p.statedTypeOf(
                "Dub · English · Yameii",
                listOf("Soft sub 1080p")
            )
        )
        assertEquals(
            "soft",
            p.statedTypeOf(
                "Soft sub · Yameii", listOf("Dub 720p")
            )
        )
        // Name unstated, titles both sides: mixed =
        // MULTI (dual, neutral — may try for either
        // side), never unstated, never dub-by-order.
        assertEquals(
            "multi",
            p.statedTypeOf(
                "Yameii",
                listOf("Dub 1080p", "Soft sub 720p")
            )
        )
        assertTrue(
            p.failoverTypeAllowed(
                "soft",
                listOf(
                    p.statedTypeOf(
                        "Yameii",
                        listOf("Dub 1080p", "Soft sub 720p")
                    )
                )
            )
        )
        assertTrue(
            p.failoverTypeAllowed(
                "dub",
                listOf(
                    p.statedTypeOf(
                        "Yameii",
                        listOf("Dub 1080p", "Soft sub 720p")
                    )
                )
            )
        )
        // Name unstated, titles one side: that side.
        assertEquals(
            "hard",
            p.statedTypeOf(
                "Bird", listOf("Hard sub 1080p", "720p")
            )
        )
        assertEquals("", p.statedTypeOf("Yameii", listOf("1080p")))
        // Failover gate sees hoster-name types.
        assertTrue(
            !p.failoverTypeAllowed(
                "soft",
                listOf(p.statedTypeOf("Dub · Yameii"))
            )
        )
    }

    @Test
    fun budgetArithmeticSourceFitsEveryLeg() {
        val p = StreamWalkPolicy
        // Source extraction bound (9.5s shape) fits
        // every leg, manual and background.
        val sourceMs = 9_500L
        assertEquals(10_000L, p.LATER_CANDIDATE_MS)
        assertEquals(1_500L, p.POST_PROCESS_RESERVE_MS)
        // 1.23.27: extraction always leaves the
        // resolve reserve (4s manual) inside the
        // candidate, post-processing or not.
        assertEquals(4_000L, p.RESOLVE_RESERVE_MS)
        // Shortened walk (1.23.29): first leg is
        // 12s-4s reserve; a slower source cuts to
        // pending and the hand tap keeps full room.
        assertEquals(
            8_000L,
            p.extractionLegMs(p.FIRST_CANDIDATE_MS, false)
        )
        assertEquals(
            8_000L,
            p.extractionLegMs(p.FIRST_CANDIDATE_MS, true)
        )
        assertEquals(
            6_000L,
            p.extractionLegMs(p.LATER_CANDIDATE_MS, false)
        )
        // Background reserve is the short one.
        assertEquals(
            7_000L,
            p.extractionLegMs(
                p.FIRST_CANDIDATE_BACKGROUND_MS, true,
                manual = false
            )
        )
        assertTrue(
            p.extractionLegMs(p.REMAINING_HOSTER_MS, false) >=
                sourceMs
        )
        // Walk nesting: list + first + later fit.
        assertTrue(
            p.HOSTER_LIST_MS + p.FIRST_CANDIDATE_MS +
                p.LATER_CANDIDATE_MS <= p.WALK_EXTENDED_MS
        )
        // Nested remaining: match leg then videos leg
        // share ONE total, recomputed at leg start.
        val total = p.RESOLVE_TOTAL_MANUAL_MS
        val match = p.nestedLegMs(20_000L, total, 0L)
        assertEquals(20_000L, match)
        val videos = p.nestedLegMs(
            p.PLAYER_VIDEO_ATTEMPT_MS, total, 20_000L
        )
        assertEquals(p.PLAYER_VIDEO_ATTEMPT_MS, videos)
        assertTrue(20_000L + videos <= total)
        // Late in the total: leg shrinks to remaining.
        assertEquals(
            5_000L,
            p.nestedLegMs(
                p.PLAYER_VIDEO_ATTEMPT_MS, total, total - 5_000L
            )
        )
        assertEquals(
            0L,
            p.nestedLegMs(
                p.PLAYER_VIDEO_ATTEMPT_MS, total, total + 5_000L
            )
        )
    }

    @Test
    fun mirrorAndServerQualityGrouping() {
        val site = "https://site.example/ep"
        // Generic mirrors never collapse: each may hide
        // a different embed road.
        assertTrue(key("Mirror 1", site) != key("Mirror 2", site))
        assertTrue(key("Mirror1", site) != key("Mirror 2", site))
        assertEquals(
            key("Server 1 FHD", site),
            key("Server 1 HD", site)
        )
        assertEquals(
            key("Server 1 1080p", site),
            key("Server 1 720p", site)
        )
        // Numbered servers stay distinct roads.
        assertTrue(key("Server 1", site) != key("Server 2", site))
    }

    @Test
    fun keyedEpochsGuardSideEffects() {
        val epochs = StreamWalkPolicy.KeyedEpochs()
        val first = epochs.begin("7|ep1")
        assertTrue(epochs.accept("7|ep1", first))
        // Newer resolve supersedes: old side-effects
        // (pending store / health / breaker) rejected.
        val second = epochs.begin("7|ep1")
        assertTrue(!epochs.accept("7|ep1", first))
        assertTrue(epochs.accept("7|ep1", second))
        // Abandonment invalidates the live epoch.
        epochs.invalidate("7|ep1")
        assertTrue(!epochs.accept("7|ep1", second))
        // Other keys untouched; unknown epoch rejected.
        val other = epochs.begin("7|ep2")
        assertTrue(epochs.accept("7|ep2", other))
        assertTrue(!epochs.accept("7|ep2", 0L))
        assertEquals(0L, epochs.current("9|none"))
    }

    @Test
    fun abandonCapCountsInFlightAtomically() {
        val cap = StreamWalkPolicy.AbandonCap()
        assertTrue(cap.tryReserve())
        assertTrue(cap.tryReserve())
        cap.onAbandon()
        cap.onAbandon()
        // Two lingering abandoned: new work refused
        // even though nothing is in flight.
        assertTrue(!cap.tryReserve())
        assertEquals(0 to 2, cap.counts())
        // One lingering call finally completes: room.
        cap.onComplete(wasAbandoned = true)
        assertTrue(cap.tryReserve())
        cap.onComplete(wasAbandoned = false)
        // Total bound: in-flight + abandoned <= 4.
        val cap2 = StreamWalkPolicy.AbandonCap()
        repeat(4) { assertTrue(cap2.tryReserve()) }
        assertTrue(!cap2.tryReserve())
        cap2.onComplete(wasAbandoned = false)
        assertTrue(cap2.tryReserve())
    }

    @Test
    fun pendingQueueRestoreOnCancel() {
        val q = StreamWalkPolicy.PendingQueue(
            listOf("a", "b", "c")
        )
        val taken = q.pop()
        assertEquals("a", taken)
        // Cancel before outcome: restored, not lost,
        // and taken first again next open.
        q.restoreFront(taken!!)
        assertEquals(listOf("a", "b", "c"), q.snapshot())
        // Restore is idempotent (no duplicate rows).
        q.restoreFront("a")
        assertEquals(3, q.snapshot().size)
        // Outcome obtained (extracted/dropped): the
        // caller does not restore; queue stays shrunk.
        assertEquals("a", q.pop())
        assertEquals(listOf("b", "c"), q.snapshot())
        assertTrue(q.remove("b"))
        q.restoreFront("b")
        assertEquals(listOf("b", "c"), q.snapshot())
    }

    @Test
    fun breakerDedupeAndDecay() {
        val p = StreamWalkPolicy
        assertTrue(p.isDuplicateStrike(true, true, 5_000L))
        assertTrue(p.isDuplicateStrike(true, true, 119_000L))
        assertTrue(!p.isDuplicateStrike(true, true, 121_000L))
        assertTrue(!p.isDuplicateStrike(false, true, 5_000L))
        assertTrue(!p.isDuplicateStrike(true, false, 5_000L))
        // Strikes decay after 24h, not before.
        val now = 10_000_000_000L
        assertEquals(
            3, p.decayedStrikes(3, now - 3_600_000L, now)
        )
        assertEquals(
            0,
            p.decayedStrikes(
                3, now - p.BREAKER_STRIKE_DECAY_MS - 1, now
            )
        )
        // Persistence round-trip incl. last strike;
        // old 4-field lines still decode.
        val line = p.encodeBreaker(42L, "stream", 9_999L, 2, 8_888L)
        val decoded = p.decodeBreaker(line, 1_000L)!!
        assertEquals(8_888L, decoded[4])
        val old = p.decodeBreaker("42|stream|9999|2", 1_000L)!!
        assertEquals(9_999L, old[4])
    }

    @Test
    fun plainErrorIsItemAndSiblingTries() {
        val p = StreamWalkPolicy
        // Every private-source / repo plain error shape.
        for (msg in listOf(
            "Multi Audio (Ravok) did not return a stream",
            "could not extract stream from Server 2",
            "Hindi (Abyss) stream could not be extracted",
            "VidStream did not return a stream",
            "Server didn't answer. Choose another server",
            "unexpected answer from the site",
            "Failed to extract video from Filemoon",
            "something entirely unrecognised"
        )) {
            assertEquals(
                msg, StreamWalkPolicy.FailureKind.ITEM,
                p.classifyFailure(
                    "IllegalStateException", msg, null
                )
            )
        }
        // Walk: plain failure, sibling still tried.
        val gate = StreamWalkPolicy.WalkGate("dub")
        val hindi = key(
            "Hindi Dub - Abyss", "https://site.example/ep"
        )
        gate.recordFailure(
            hindi,
            p.classifyFailure(
                "IllegalStateException",
                "Hindi (Abyss) stream could not be extracted",
                null
            )
        )
        assertEquals(
            StreamWalkPolicy.Decision.TRY,
            gate.decide(
                key(
                    "Japanese Dub - Abyss",
                    "https://site.example/ep"
                ),
                "dub"
            )
        )
        assertEquals(
            StreamWalkPolicy.Decision.TRY, gate.decide(hindi, "dub")
        )
    }

    @Test
    fun classifyOutcomeScopedDomain() {
        val p = StreamWalkPolicy
        fun e(name: String, msg: String, code: Int? = null) =
            Triple(name, msg, code)
        // Timeout + 5xx: neither is domain evidence
        // any more — ITEM, siblings keep their try.
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            p.classifyOutcome(
                listOf(
                    e("TimeoutException", "timed out"),
                    e("HttpException", "HTTP 503", 503)
                )
            )
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            p.classifyOutcome(
                listOf(
                    e("ConnectException", "failed to connect"),
                    e("HttpException", "HTTP 403", 403)
                )
            )
        )
        // One plain error beside a timeout: road
        // answered something, sibling may try.
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            p.classifyOutcome(
                listOf(
                    e("TimeoutException", "timed out"),
                    e(
                        "IllegalStateException",
                        "could not extract stream"
                    )
                )
            )
        )
        // 429 / challenge anywhere: DOMAIN at once.
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN,
            p.classifyOutcome(
                listOf(
                    e(
                        "IllegalStateException",
                        "could not extract stream"
                    ),
                    e("HttpException", "HTTP 429", 429)
                )
            )
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN,
            p.classifyOutcome(
                listOf(
                    e(
                        "HttpException",
                        "cf-mitigated: challenge", 403
                    ),
                    e(
                        "IllegalStateException",
                        "could not extract stream"
                    )
                )
            )
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM, p.classifyOutcome(emptyList())
        )
        // "cloudflare" alone and "rate limit" text alone
        // are not proven evidence.
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            p.classifyFailure(
                "IllegalStateException",
                "cloudflare rate limit page", null
            )
        )
    }

    @Test
    fun abandonRefusalNeverPoisons() {
        val p = StreamWalkPolicy
        val refusal = Triple(
            "AbandonCapRefusalException",
            "server X not started (earlier calls inside " +
                "this source are still running; not " +
                "starting another)",
            null
        )
        assertTrue(
            p.isAbandonRefusal(refusal.first, refusal.second)
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            p.classifyFailure(
                refusal.first, refusal.second, null
            )
        )
        // Refusal alone, and refusal beside a plain
        // error: never DOMAIN. Beside proven evidence
        // it neither poisons nor dilutes.
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            p.classifyOutcome(listOf(refusal))
        )
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            p.classifyOutcome(
                listOf(
                    refusal,
                    Triple(
                        "IllegalStateException",
                        "could not extract stream", null
                    )
                )
            )
        )
        // Beside a timeout: still ITEM (a timeout is
        // no longer domain evidence either).
        assertEquals(
            StreamWalkPolicy.FailureKind.ITEM,
            p.classifyOutcome(
                listOf(
                    refusal,
                    Triple(
                        "TimeoutException", "timed out", null
                    )
                )
            )
        )
        // Beside a real 429 the refusal neither
        // poisons nor dilutes: DOMAIN stands.
        assertEquals(
            StreamWalkPolicy.FailureKind.DOMAIN,
            p.classifyOutcome(
                listOf(
                    refusal,
                    Triple(
                        "HttpException", "HTTP 429", 429
                    )
                )
            )
        )
        // Drain never retains on a refusal alone, and
        // retains only on the real 429 beside it.
        assertTrue(!p.drainRetains(listOf(refusal)))
        assertTrue(
            p.drainRetains(
                listOf(
                    refusal,
                    Triple(
                        "HttpException", "HTTP 429", 429
                    )
                )
            )
        )
    }

    @Test
    fun drainRetainsOnlyChallengeOr429() {
        val p = StreamWalkPolicy
        fun e(name: String, msg: String, code: Int? = null) =
            Triple(name, msg, code)
        assertTrue(
            p.drainRetains(
                listOf(e("HttpException", "HTTP 429", 429))
            )
        )
        assertTrue(
            p.drainRetains(
                listOf(
                    e(
                        "HttpException",
                        "cf-mitigated: challenge", 403
                    )
                )
            )
        )
        // Timeout/403/5xx/plain siblings drain and try.
        assertTrue(
            !p.drainRetains(
                listOf(e("TimeoutException", "timed out"))
            )
        )
        assertTrue(
            !p.drainRetains(
                listOf(e("HttpException", "HTTP 403", 403))
            )
        )
        assertTrue(
            !p.drainRetains(
                listOf(e("HttpException", "HTTP 503", 503))
            )
        )
        assertTrue(
            !p.drainRetains(
                listOf(
                    e(
                        "IllegalStateException",
                        "could not extract stream"
                    )
                )
            )
        )
    }

    @Test
    fun background429DoesNotBlockFirstManual() {
        val p = StreamWalkPolicy
        val now = 1_000_000L
        val until = now + 60_000L
        // Background strike, first try unused: manual
        // Play goes through.
        assertTrue(
            !p.breakerBlocksManual(
                until, now,
                manualStrike = false, manualTryUsed = false
            )
        )
        // First try spent: blocks until expiry.
        assertTrue(
            p.breakerBlocksManual(
                until, now,
                manualStrike = false, manualTryUsed = true
            )
        )
        // Manual strike blocks at once.
        assertTrue(
            p.breakerBlocksManual(
                until, now,
                manualStrike = true, manualTryUsed = false
            )
        )
        // Expired never blocks.
        assertTrue(
            !p.breakerBlocksManual(
                now - 1, now,
                manualStrike = true, manualTryUsed = true
            )
        )
        // Origin persists honestly across restart.
        val line = p.encodeBreaker(
            42L, "stream", until, 2, now,
            manualStrike = false, manualTryUsed = true
        )
        val decoded = p.decodeBreaker(line, now)!!
        assertEquals(false, decoded[5])
        assertEquals(true, decoded[6])
        val manualLine = p.encodeBreaker(
            42L, "stream", until, 1, now,
            manualStrike = true, manualTryUsed = false
        )
        assertEquals(
            true, p.decodeBreaker(manualLine, now)!![5]
        )
        // Legacy line: unknown origin, one manual try.
        val legacy = p.decodeBreaker(
            "42|stream|$until|2|$now", now
        )!!
        assertEquals(false, legacy[5])
        assertEquals(false, legacy[6])
    }

    @Test
    fun abandonCapLaneIsolation() {
        val cap = StreamWalkPolicy.AbandonCap()
        // Background lane fills its own tolerance.
        assertTrue(cap.tryReserve(manual = false))
        assertTrue(cap.tryReserve(manual = false))
        cap.onAbandon(manual = false)
        cap.onAbandon(manual = false)
        // Background refused now...
        assertTrue(!cap.tryReserve(manual = false))
        // ...but manual foreground still has headroom.
        assertTrue(cap.tryReserve(manual = true))
        cap.onComplete(wasAbandoned = false, manual = true)
        // Manual lane (1.22.54): lingering abandoned
        // calls NEVER refuse a manual pick/sibling;
        // only the high total bound caps pile-up.
        repeat(3) {
            assertTrue(cap.tryReserve(manual = true))
            cap.onAbandon(manual = true)
        }
        assertTrue(cap.tryReserve(manual = true))
        cap.onComplete(wasAbandoned = false, manual = true)
    }

    @Test
    fun preferenceDominatesOrdering() {
        val p = StreamWalkPolicy
        // User Dub preference: Dub leads, Hard last —
        // no hard-sub priority over the viewer.
        assertTrue(p.typeRank("dub", "dub") < p.typeRank("hard", "dub"))
        assertTrue(p.typeRank("soft", "soft") < p.typeRank("dub", "soft"))
        assertTrue(p.typeRank("hard", "hard") < p.typeRank("soft", "hard"))
        assertEquals(0, p.typeRank("dub", null))
        // Preferred language leads inside the side.
        assertEquals(
            0,
            p.languageRank("Hindi Dub - Abyss", emptyList(), "Hindi")
        )
        assertEquals(
            1,
            p.languageRank(
                "Japanese Dub - Abyss", emptyList(), "Hindi"
            )
        )
        assertEquals(
            0,
            p.languageRank("Hindi Dub - Abyss", emptyList(), "hi")
        )
        assertEquals(
            0,
            p.languageRank("Hindi Dub - Abyss", emptyList(), null)
        )
        // Primary side from preference, not first hoster.
        assertEquals("dub", p.primaryTypeOf("dub", "soft"))
        assertEquals("soft", p.primaryTypeOf(null, "soft"))
        assertEquals("hard", p.primaryTypeOf("hard", "dub"))
    }

    @Test
    fun blankPlaceholderHandling() {
        val p = StreamWalkPolicy
        assertTrue(p.isBlankPlaceholderUrl(""))
        assertTrue(p.isBlankPlaceholderUrl("  "))
        assertTrue(p.isBlankPlaceholderUrl("about:blank"))
        assertTrue(p.isBlankPlaceholderUrl("null"))
        // Local-proxy placeholder is playable after
        // rewrite — never blank.
        assertTrue(
            !p.isBlankPlaceholderUrl("http://localhost:1/x")
        )
        assertTrue(
            !p.isBlankPlaceholderUrl("https://cdn.example/v.m3u8")
        )
    }

    @Test
    fun resolveReserveAndBoundedOverdraw() {
        val p = StreamWalkPolicy
        // Slow extraction leaving ~1.5s: resolve
        // still gets a real try from the bounded
        // overdraw, never a 1.5s hard fail.
        assertEquals(
            5_500L, p.candidateResolveShareMs(true, 1_500L)
        )
        // Spent candidate: overdraw alone, capped.
        assertEquals(
            4_000L, p.candidateResolveShareMs(true, 0L)
        )
        assertEquals(
            4_000L, p.candidateResolveShareMs(true, -9_000L)
        )
        // Overdraw spent across variants: no more
        // draw, sweep is due.
        assertEquals(
            0L,
            p.candidateResolveShareMs(
                true, 0L, overdrawUsedMs = 4_000L
            )
        )
        assertTrue(
            p.resolveSweepDue(
                playRoad = false, playable = false,
                candidateRemainingMs = 0L, manual = true,
                overdrawUsedMs = 4_000L
            )
        )
        assertTrue(
            !p.resolveSweepDue(
                playRoad = false, playable = false,
                candidateRemainingMs = 1_500L,
                manual = true
            )
        )
        // Full remaining: usual cap, no overdraw.
        assertEquals(
            8_000L, p.candidateResolveShareMs(true, 20_000L)
        )
        assertEquals(
            5_000L, p.candidateResolveShareMs(false, 20_000L)
        )
        // Consumed = only the past-the-bound part.
        assertEquals(
            0L, p.resolveOverdrawConsumedMs(6_000L, 5_000L)
        )
        assertEquals(
            2_500L,
            p.resolveOverdrawConsumedMs(1_500L, 4_000L)
        )
    }

    @Test
    fun usableOriginalNeverDiscardedByResolve() {
        val p = StreamWalkPolicy
        // Resolved ERROR + usable original: original.
        assertEquals(
            StreamWalkPolicy.ResolveChoice.ORIGINAL,
            p.resolveChoice(
                resolvedError = true,
                resolvedUsable = true,
                originalUsable = true
            )
        )
        // Resolve threw / nothing / unusable +
        // usable original: original.
        assertEquals(
            StreamWalkPolicy.ResolveChoice.ORIGINAL,
            p.resolveChoice(
                resolvedError = false,
                resolvedUsable = false,
                originalUsable = true
            )
        )
        // Usable resolved wins.
        assertEquals(
            StreamWalkPolicy.ResolveChoice.RESOLVED,
            p.resolveChoice(
                resolvedError = false,
                resolvedUsable = true,
                originalUsable = true
            )
        )
        // Nothing usable anywhere: failed.
        assertEquals(
            StreamWalkPolicy.ResolveChoice.FAILED,
            p.resolveChoice(
                resolvedError = true,
                resolvedUsable = false,
                originalUsable = false
            )
        )
        assertEquals(
            StreamWalkPolicy.ResolveChoice.FAILED,
            p.resolveChoice(
                resolvedError = false,
                resolvedUsable = false,
                originalUsable = false
            )
        )
    }

    @Test
    fun slotLedgerAccountingTwinsExactlyOnce() {
        val p = StreamWalkPolicy
        val ledger = StreamWalkPolicy.SlotLedger()
        // Three identical twins, distinct slots.
        val slots = (0..2).map {
            p.hosterPendingKey(
                "Vid", "https://embed.example/v/1",
                "same", emptyList(), hosterIndex = it
            )
        }
        slots.forEach { ledger.register(it) }
        // Re-registering never double-counts.
        slots.forEach { ledger.register(it) }
        var accounting = ledger.accounting()
        assertEquals(3, accounting.listed)
        assertEquals(3, accounting.notTried)
        assertTrue(accounting.balanced)
        ledger.mark(slots[0], StreamWalkPolicy.SlotState.PLAYING)
        ledger.mark(slots[1], StreamWalkPolicy.SlotState.FAILED)
        accounting = ledger.accounting()
        assertEquals(1, accounting.playing)
        assertEquals(1, accounting.failed)
        assertEquals(1, accounting.notTried)
        assertEquals(0, accounting.ready)
        assertTrue(accounting.balanced)
        assertEquals(
            "slots listed=3 ready=0 notTried=1 " +
                "loading=0 failed=1 playing=1",
            accounting.line()
        )
        // Failed -> restored counts once, not-tried.
        ledger.restore(slots[1], deferredOnly = false)
        accounting = ledger.accounting()
        assertEquals(2, accounting.notTried)
        assertEquals(0, accounting.failed)
        assertTrue(accounting.balanced)
        // Deferred-variant restore keeps playing.
        ledger.restore(slots[0], deferredOnly = true)
        assertEquals(
            StreamWalkPolicy.SlotState.PLAYING, ledger.stateOf(slots[0])
        )
        assertTrue(ledger.accounting().balanced)
        // Loading is a sub-count of notTried, counted
        // exactly once in the headline accounting.
        ledger.mark(slots[2], StreamWalkPolicy.SlotState.LOADING)
        accounting = ledger.accounting()
        assertEquals(3, accounting.listed)
        assertEquals(2, accounting.notTried)
        assertEquals(1, accounting.loading)
        assertEquals(1, accounting.playing)
        assertTrue(accounting.balanced)
        assertEquals(
            "slots listed=3 ready=0 notTried=2 " +
                "loading=1 failed=0 playing=1",
            accounting.line()
        )
        // A second PLAYING mark demotes the first to
        // READY: playing stays exactly one.
        ledger.mark(slots[1], StreamWalkPolicy.SlotState.PLAYING)
        accounting = ledger.accounting()
        assertEquals(1, accounting.playing)
        assertEquals(1, accounting.ready)
        assertEquals(
            StreamWalkPolicy.SlotState.READY,
            ledger.stateOf(slots[0])
        )
        assertTrue(accounting.balanced)
    }

    @Test
    fun detailsSchedulerExactlyOnce429AndCancelStop() {
        // 1.23.30 details fill supersedes the old
        // explicit serial Load-all plan.
        val plan = StreamWalkPolicy.DetailsScheduler(
            listOf(
                "a" to "h1", "b" to "h2",
                "a" to "h3", "c" to "h4", "" to "h5"
            ),
            cap = 1
        )
        assertEquals(3, plan.total)
        assertEquals("a", plan.tryAcquire())
        plan.release("a", rateLimited = false)
        assertEquals("b", plan.tryAcquire())
        // 429 stops all: c is never asked.
        plan.release("b", rateLimited = true)
        assertTrue(plan.stopped)
        assertTrue(plan.rateLimited)
        assertEquals(null, plan.tryAcquire())
        assertEquals(2, plan.attempted)
        // Cancel stops the rest too.
        val cancelled = StreamWalkPolicy
            .DetailsScheduler(
                listOf("x" to "h1", "y" to "h2"),
                cap = 1
            )
        assertEquals("x", cancelled.tryAcquire())
        cancelled.cancel()
        assertEquals(null, cancelled.tryAcquire())
        assertEquals(0, cancelled.remaining())
        // Clean run: each exactly once, in order.
        val clean = StreamWalkPolicy.DetailsScheduler(
            listOf("x" to "h1", "y" to "h2", "z" to "h3"),
            cap = 1
        )
        val seen = mutableListOf<String>()
        while (true) {
            val next = clean.tryAcquire() ?: break
            seen += next
            clean.release(next, rateLimited = false)
        }
        assertEquals(listOf("x", "y", "z"), seen)
    }

    @Test
    fun manualTapWaitOnlyOwnSlotOrHost429() {
        val p = StreamWalkPolicy
        // Untouched server: no wait, whatever any
        // source-wide breaker says elsewhere.
        assertEquals(0L, p.manualTapWaitSeconds(0L, 0L))
        // Its own / its host's real 429: plain wait.
        assertEquals(45L, p.manualTapWaitSeconds(45L, 0L))
        assertEquals(30L, p.manualTapWaitSeconds(0L, 30L))
        assertEquals(45L, p.manualTapWaitSeconds(45L, 30L))
        assertEquals(0L, p.manualTapWaitSeconds(-5L, -1L))
    }
}
