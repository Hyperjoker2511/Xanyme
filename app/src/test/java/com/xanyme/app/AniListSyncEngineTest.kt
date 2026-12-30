package com.xanyme.app

import android.content.Context
import androidx.room.Room
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.AniListAuthClient
import com.xanyme.app.data.AniListRateGate
import com.xanyme.app.data.AniListSync
import com.xanyme.app.data.AniListSyncState
import com.xanyme.app.data.AppDatabase
import com.xanyme.app.data.LibraryEntry
import com.xanyme.app.data.MalAuth
import com.xanyme.app.data.SoftwareAniListKeyProvider
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Package C contracts: the sync engine (§5.4 rules 0–6,
 * §5.1 complete-pull-only, §5.6 failure lines) against a fake
 * AniList server. The fake is an OkHttp interceptor injected
 * through the auth client's real seam (base client + base
 * URL): it inspects each request's GraphQL body and returns
 * scripted responses with status, JSON and headers. Room is
 * in-memory (house pattern); AniListAuth is seeded with a
 * fixture JWT via the software key provider. The rate gate
 * runs on a fake clock so spacing costs no wall time.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AniListSyncEngineTest {

    // ---------- Fake server ----------

    private data class FakeResp(
        val status: Int,
        val body: String,
        val headers: Map<String, String> = emptyMap()
    )

    private inner class FakeAniList {
        val requests = mutableListOf<JSONObject>()
        var handler: (JSONObject) -> FakeResp = { FakeResp(500, "{}") }

        fun client(): OkHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val buffer = Buffer()
                request.body?.writeTo(buffer)
                val json = JSONObject(buffer.readUtf8())
                requests += json
                val resp = handler(json)
                val builder = okhttp3.Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(resp.status)
                    .message("fake")
                    .body(resp.body.toResponseBody("application/json".toMediaType()))
                    .header(
                        "Date",
                        DateTimeFormatter.RFC_1123_DATE_TIME.format(
                            ZonedDateTime.now(ZoneOffset.UTC)
                        )
                    )
                resp.headers.forEach { (k, v) -> builder.header(k, v) }
                builder.build()
            }
            .build()

        fun saves(): List<JSONObject> = requests.filter {
            it.optString("query").contains("SaveMediaListEntry")
        }

        fun deletes(): List<JSONObject> = requests.filter {
            val q = it.optString("query")
            q.contains("DeleteMediaListEntry") && !q.contains("SaveMediaListEntry")
        }
    }

    // ---------- Fixtures ----------

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var fake: FakeAniList
    private var gateNow = 1_700_000_000_000L

    private fun fixtureJwt(expSeconds: Long): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        fun seg(json: String): String = encoder.encodeToString(json.toByteArray(Charsets.UTF_8))
        val header = seg("{\"alg\":\"HS256\",\"typ\":\"JWT\"}")
        val payload = seg(
            "{\"sub\":\"777\",\"exp\":$expSeconds,\"iat\":1700000000," +
                "\"iss\":\"https://anilist.co\",\"aud\":\"58835\",\"name\":\"SyncUser\"}"
        )
        val signature = encoder.encodeToString(ByteArray(48) { (it * 3 + 2).toByte() })
        return "$header.$payload.$signature"
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        AniListAuth.keyProvider = SoftwareAniListKeyProvider()
        AniListAuth.signOut(context)
        AniListAuth.saveSession(context, fixtureJwt(2_000_000_000L), 777, "SyncUser")
        // Fixture baselines are established same-account
        // baselines unless a test says otherwise.
        AniListAuth.recordBaselineAccount(context, 777)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().build()
        fake = FakeAniList()
        gateNow = 1_700_000_000_000L
        val gate = AniListRateGate(nowMs = { gateNow }, delayMs = { gateNow += it })
        AniListSync.resetStateForTest()
        AniListSync.dbOverride = db
        AniListSync.authClientOverride = AniListAuthClient(
            tokenProvider = { AniListAuth.token(context) },
            gate = gate,
            baseUrl = "http://localhost/",
            baseClient = fake.client()
        )
    }

    @After
    fun tearDown() {
        AniListSync.resetStateForTest()
        AniListSync.dbOverride = null
        AniListSync.authClientOverride = null
        db.close()
        AniListAuth.signOut(context)
    }

    private fun entryJson(
        mediaId: Int,
        status: String,
        progress: Int = 3,
        entryId: Int = 9000 + mediaId,
        updatedAt: Long = 1_700_000_000L,
        episodes: Int = 12
    ): JSONObject = JSONObject()
        .put("id", entryId)
        .put("mediaId", mediaId)
        .put("status", status)
        .put("progress", progress)
        .put("repeat", 0)
        .put("updatedAt", updatedAt)
        .put(
            "media", JSONObject()
                .put("id", mediaId)
                .put("episodes", episodes)
                .put(
                    "title", JSONObject()
                        .put("romaji", "Romaji $mediaId")
                        .put("english", "English $mediaId")
                        .put("native", "Native $mediaId")
                )
                .put(
                    "coverImage", JSONObject()
                        .put("large", "https://img/$mediaId-large")
                        .put("extraLarge", "https://img/$mediaId-xl")
                )
        )

    private fun collectionBody(
        entries: List<JSONObject>,
        hasNextChunk: Boolean = false,
        customEntries: List<JSONObject> = emptyList()
    ): String {
        val lists = JSONArray()
        lists.put(
            JSONObject()
                .put("name", "Watching")
                .put("isCustomList", false)
                .put("status", "CURRENT")
                .put("entries", JSONArray(entries))
        )
        if (customEntries.isNotEmpty()) {
            lists.put(
                JSONObject()
                    .put("name", "Favourites")
                    .put("isCustomList", true)
                    .put("entries", JSONArray(customEntries))
            )
        }
        return JSONObject()
            .put(
                "data", JSONObject().put(
                    "MediaListCollection", JSONObject()
                        .put("hasNextChunk", hasNextChunk)
                        .put("lists", lists)
                )
            )
            .toString()
    }

    private fun saveOkBody(req: JSONObject): String {
        val vars = req.getJSONObject("variables")
        val saved = JSONObject()
            .put("id", if (vars.has("id")) vars.getInt("id") else 60000 + vars.getInt("mediaId"))
            .put("mediaId", vars.getInt("mediaId"))
            .put("progress", vars.optInt("progress", 0))
            .put("updatedAt", 1_700_001_000L)
        if (vars.has("status")) saved.put("status", vars.getString("status"))
        return JSONObject().put("data", JSONObject().put("SaveMediaListEntry", saved)).toString()
    }

    /** Standard handler: serve [collection] for pulls, succeed
     *  every save/delete. */
    private fun serveCollection(collection: String) {
        fake.handler = { req ->
            val q = req.optString("query")
            when {
                q.contains("MediaListCollection") -> FakeResp(200, collection)
                q.contains("SaveMediaListEntry") -> FakeResp(200, saveOkBody(req))
                q.contains("DeleteMediaListEntry") -> FakeResp(
                    200,
                    "{\"data\":{\"DeleteMediaListEntry\":{\"deleted\":true}}}"
                )
                else -> FakeResp(200, "{\"data\":{\"Viewer\":{\"id\":777,\"name\":\"SyncUser\"}}}")
            }
        }
    }

    private fun localEntry(mediaId: Int, status: String = "WATCHING", ep: Int = 3) =
        LibraryEntry(
            mediaId = mediaId, title = "Local $mediaId", coverUrl = "https://local/$mediaId",
            status = status, watchedEpisode = ep, totalEpisodes = 12,
            lastWatched = 555L, updatedAt = 1_699_999_000_000L
        )

    // ---------- Import ----------

    @Test
    fun import_mapsAllSixStatuses_andImportFieldSemantics() = runBlocking {
        val statuses = listOf("CURRENT", "PLANNING", "COMPLETED", "PAUSED", "DROPPED", "REPEATING")
        serveCollection(collectionBody(statuses.mapIndexed { i, s ->
            entryJson(i + 1, s, progress = if (s == "COMPLETED") 12 else 3)
        }))
        AniListSync.syncNow(context, full = true)

        // REPEATING is preserved as its own local status.
        val expected = listOf("WATCHING", "PLANNING", "COMPLETED", "ON_HOLD", "DROPPED", "REPEATING")
        for ((index, want) in expected.withIndex()) {
            assertEquals("mediaId ${index + 1}", want, db.library().get(index + 1)?.status)
        }
        // REPEATING is preserved locally and in sync-state.
        assertEquals("REPEATING", db.anilistSync().get(6)?.remoteStatus)
        assertFalse(db.anilistSync().get(6)!!.dirty)
        // Import field semantics: lastWatched = stamp x 1000,
        // score null, totalEpisodes/title/cover from remote.
        val first = db.library().get(1)!!
        assertEquals(1_700_000_000_000L, first.lastWatched)
        assertNull(first.score)
        assertEquals(12, first.totalEpisodes)
        assertEquals("Romaji 1", first.title)
        assertEquals("https://img/1-xl", first.coverUrl)
        assertEquals(1_700_000_000_000L, first.updatedAt)
    }

    @Test
    fun syntheticNegativeId_producesNoRequests_andSurvivesPull() = runBlocking {
        db.library().upsert(localEntry(-5))
        serveCollection(collectionBody(listOf(entryJson(42, "CURRENT"))))
        AniListSync.syncNow(context, full = true)

        assertNotNull("the synthetic row survives a pull that omits it", db.library().get(-5))
        assertNull(db.anilistSync().get(-5))
        assertTrue("no save may mention the synthetic id", fake.saves().none {
            it.getJSONObject("variables").optInt("mediaId") == -5
        })
    }

    // ---------- Push ----------

    @Test
    fun push_dirtyWatching_sendsStatusAndProgress_andAdoptsBaseline() = runBlocking {
        // A purely local dirty entry (no AniList baseline at all)
        // is NEW to AniList: its first push must carry the status —
        // §5.2's omission rule applies only against a remembered
        // remote status.
        db.library().upsert(localEntry(42, "WATCHING", ep = 4))
        db.anilistSync().upsert(AniListSyncState(42, dirty = true))
        serveCollection(collectionBody(emptyList()))
        AniListSync.syncNow(context, full = false)

        assertEquals(1, fake.saves().size)
        val vars = fake.saves()[0].getJSONObject("variables")
        assertEquals("CURRENT", vars.getString("status"))
        assertEquals(4, vars.getInt("progress"))
        val state = db.anilistSync().get(42)!!
        assertFalse(state.dirty)
        assertEquals(1_700_001_000L, state.remoteUpdatedAt)
    }

    @Test
    fun push_existingCurrentBaseline_omitsStatus_perSection52Rule() = runBlocking {
        // §5.2: a push sends the status field only if the local
        // status differs from what the remembered remote status
        // maps to. CURRENT maps to WATCHING, so a progress push on
        // an unchanged WATCHING entry uses the progress-only
        // variant (the same mechanism that preserves REPEATING).
        db.library().upsert(localEntry(43, "WATCHING", ep = 5))
        db.anilistSync().upsert(
            AniListSyncState(43, anilistEntryId = 900, remoteStatus = "CURRENT",
                remoteUpdatedAt = 100L, lastSyncedAt = 1L, dirty = true)
        )
        serveCollection(collectionBody(emptyList()))
        AniListSync.syncNow(context, full = false)

        assertEquals(1, fake.saves().size)
        val vars = fake.saves()[0].getJSONObject("variables")
        assertFalse("status must be omitted against a matching baseline",
            vars.has("status"))
        assertEquals(5, vars.getInt("progress"))
        val state = db.anilistSync().get(43)!!
        assertFalse(state.dirty)
        assertEquals("CURRENT", state.remoteStatus)
        assertEquals(1_700_001_000L, state.remoteUpdatedAt)
    }

    @Test
    fun repeating_progressOnlyChange_usesProgressOnlyVariant_statusChangeSendsStatus() = runBlocking {
        db.library().upsert(localEntry(7, "WATCHING", ep = 9))
        db.anilistSync().upsert(
            AniListSyncState(7, anilistEntryId = 901, remoteStatus = "REPEATING",
                remoteUpdatedAt = 100L, lastSyncedAt = 1L, dirty = true)
        )
        serveCollection(collectionBody(emptyList()))
        AniListSync.syncNow(context, full = false)

        assertEquals(1, fake.saves().size)
        val first = fake.saves()[0]
        assertFalse("progress-only variant must carry no status variable",
            first.getJSONObject("variables").has("status"))
        assertFalse("progress-only document must not mention status",
            first.optString("query").contains("status"))

        // Now a real status change on the same REPEATING show.
        fake.requests.clear()
        db.library().upsert(localEntry(7, "COMPLETED", ep = 12))
        db.anilistSync().upsert(db.anilistSync().get(7)!!.copy(dirty = true))
        AniListSync.syncNow(context, full = false)
        assertEquals(1, fake.saves().size)
        val second = fake.saves()[0]
        assertEquals("COMPLETED", second.getJSONObject("variables").getString("status"))
        assertTrue(second.optString("query").contains("\$status"))
    }

    // ---------- Conflicts ----------

    @Test
    fun conflict_bothChanged_newerWins_neverMax_counted() = runBlocking {
        // Baseline WATCHING ep3. Local changed to COMPLETED
        // ep8 (stamp 1_699_999_000_000); remote changed to
        // PLANNING ep5 with a NEWER stamp. Both changed:
        // the newer side wins both fields — progress is
        // 5, never max(8, 5).
        db.library().upsert(localEntry(9, "COMPLETED", ep = 8))
        db.anilistSync().upsert(
            AniListSyncState(9, anilistEntryId = 909, remoteStatus = "CURRENT",
                baselineProgress = 3,
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = true)
        )
        serveCollection(collectionBody(listOf(
            entryJson(9, "PLANNING", progress = 5, entryId = 909,
                updatedAt = 1_700_000_000L)
        )))
        val summary = AniListSync.syncNow(context, full = true)

        val local = db.library().get(9)!!
        assertEquals("PLANNING", local.status)
        assertEquals(5, local.watchedEpisode)
        assertTrue("summary counts the conflict: $summary",
            summary.contains("status was set on AniList and here"))
    }

    @Test
    fun untickAll_deliberateDecreaseWins_remoteUnchanged() = runBlocking {
        // Owner bug: untick all (12 -> 0) self-ticked back
        // on the next sync. Baseline ep12, remote still
        // ep12, local dirty ep0: the decrease wins and is
        // pushed; the pull must not resurrect the ticks.
        db.library().upsert(localEntry(15, "WATCHING", ep = 0))
        db.anilistSync().upsert(
            AniListSyncState(15, anilistEntryId = 915, remoteStatus = "CURRENT",
                baselineProgress = 12,
                remoteUpdatedAt = 1_700_000_000L, lastSyncedAt = 1L,
                dirty = true)
        )
        serveCollection(collectionBody(listOf(
            entryJson(15, "CURRENT", progress = 12, entryId = 915,
                updatedAt = 1_700_000_000L)
        )))
        AniListSync.syncNow(context, full = true)

        assertEquals(0, db.library().get(15)?.watchedEpisode)
        assertEquals(1, fake.saves().size)
        assertEquals(
            0, fake.saves()[0].getJSONObject("variables").getInt("progress")
        )
        val state = db.anilistSync().get(15)!!
        assertFalse(state.dirty)
        assertEquals(0, state.baselineProgress)
    }

    @Test
    fun completed_unknownTotal_neverPushedCompleted() = runBlocking {
        // Watched 21, total unknown locally and refresh
        // cannot verify it: COMPLETED must not go out
        // (AniList would inflate progress to its total).
        // CURRENT ep21 goes out and the local row heals.
        AniListSync.totalRefresherOverride = { null }
        try {
            db.library().upsert(
                localEntry(16, "COMPLETED", ep = 21)
                    .copy(totalEpisodes = null)
            )
            db.anilistSync().upsert(
                AniListSyncState(16, anilistEntryId = 916,
                    remoteStatus = "CURRENT", baselineProgress = 21,
                    remoteUpdatedAt = 100L, lastSyncedAt = 1L,
                    dirty = true)
            )
            serveCollection(collectionBody(emptyList()))
            AniListSync.syncNow(context, full = false)

            assertEquals(1, fake.saves().size)
            val vars = fake.saves()[0].getJSONObject("variables")
            assertEquals("CURRENT", vars.getString("status"))
            assertEquals(21, vars.getInt("progress"))
            assertEquals("WATCHING", db.library().get(16)?.status)
            assertEquals(21, db.library().get(16)?.watchedEpisode)
        } finally {
            AniListSync.totalRefresherOverride = null
        }
    }

    @Test
    fun completed_totalRefreshedAndVerified_pushesCompleted() = runBlocking {
        AniListSync.totalRefresherOverride = { 21 }
        try {
            db.library().upsert(
                localEntry(17, "COMPLETED", ep = 21)
                    .copy(totalEpisodes = null)
            )
            db.anilistSync().upsert(
                AniListSyncState(17, anilistEntryId = 917,
                    remoteStatus = "CURRENT", baselineProgress = 20,
                    remoteUpdatedAt = 100L, lastSyncedAt = 1L,
                    dirty = true)
            )
            serveCollection(collectionBody(emptyList()))
            AniListSync.syncNow(context, full = false)

            assertEquals(1, fake.saves().size)
            val vars = fake.saves()[0].getJSONObject("variables")
            assertEquals("COMPLETED", vars.getString("status"))
            assertEquals(21, vars.getInt("progress"))
            assertEquals(21, db.library().get(17)?.totalEpisodes)
            assertEquals("COMPLETED", db.library().get(17)?.status)
        } finally {
            AniListSync.totalRefresherOverride = null
        }
    }

    // ---------- Rule 6 ----------

    @Test
    fun tombstone_newerRemoteEdit_restoresEntry() = runBlocking {
        val deletedAt = System.currentTimeMillis()
        db.anilistSync().upsert(
            AniListSyncState(11, anilistEntryId = 911, remoteStatus = "CURRENT",
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = false,
                deletedLocally = true, deletedAt = deletedAt)
        )
        serveCollection(collectionBody(listOf(
            entryJson(11, "CURRENT", progress = 6, entryId = 911,
                updatedAt = deletedAt / 1000 + 100)
        )))
        val summary = AniListSync.syncNow(context, full = true)

        assertNotNull("the delete loses to the newer remote edit", db.library().get(11))
        assertFalse(db.anilistSync().get(11)!!.deletedLocally)
        assertTrue("summary mentions the restore: $summary",
            summary.contains("back in your library"))
    }

    @Test
    fun tombstone_absentRemote_deletesByStoredEntryId() = runBlocking {
        db.anilistSync().upsert(
            AniListSyncState(12, anilistEntryId = 912, remoteStatus = "CURRENT",
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = false,
                deletedLocally = true, deletedAt = System.currentTimeMillis())
        )
        serveCollection(collectionBody(emptyList()))
        AniListSync.syncNow(context, full = true)

        assertEquals(1, fake.deletes().size)
        assertEquals(912, fake.deletes()[0].getJSONObject("variables").getInt("id"))
        assertNull("sync-state row dropped after a confirmed delete", db.anilistSync().get(12))
    }

    @Test
    fun tombstone_malBaselineExists_tombstoneKeptAfterAniListDelete() = runBlocking {
        // Cross-tracker delete: MAL still carries the show
        // (its delete is unverified), so consuming the
        // tombstone here would let the next MAL pull
        // re-import the removed show. The tombstone stays,
        // entry id cleared and stamp null (no supervisor
        // re-trigger), until MAL's baseline is gone.
        MalAuth.savePushedSnapshotJson(
            context, "{\"14\":\"WATCHING:3:1000:12\"}"
        )
        try {
            db.anilistSync().upsert(
                AniListSyncState(14, anilistEntryId = 914,
                    remoteStatus = "CURRENT", baselineProgress = 3,
                    remoteUpdatedAt = 1000L, lastSyncedAt = 1L,
                    dirty = false, deletedLocally = true,
                    deletedAt = System.currentTimeMillis())
            )
            serveCollection(collectionBody(emptyList()))
            AniListSync.syncNow(context, full = true)

            assertEquals(1, fake.deletes().size)
            val kept = db.anilistSync().get(14)
            assertNotNull("tombstone kept while MAL delete pending", kept)
            assertTrue(kept!!.deletedLocally)
            assertNull(kept.anilistEntryId)
            assertNull(kept.deletedAt)
        } finally {
            MalAuth.savePushedSnapshotJson(context, "{}")
        }
    }

    @Test
    fun remoteAbsent_baselineClearsLocally_afterCompletePull() = runBlocking {
        // Tracker-first: a baselined show removed on AniList
        // clears locally after a complete (non-empty) pull,
        // even with a pending local change — it is not
        // resurrected by re-pushing it as a new entry.
        db.library().upsert(localEntry(13, "WATCHING", ep = 2))
        db.anilistSync().upsert(
            AniListSyncState(13, anilistEntryId = 913, remoteStatus = "CURRENT",
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = true)
        )
        serveCollection(collectionBody(listOf(entryJson(99, "CURRENT"))))
        AniListSync.syncNow(context, full = true)

        assertNull("removed on AniList clears here", db.library().get(13))
        assertNull(db.anilistSync().get(13))
        assertTrue("no resurrection save", fake.saves().none {
            it.getJSONObject("variables").optInt("mediaId") == 13
        })
    }

    @Test
    fun remoteAbsent_emptyList_neverMassDeletes() = runBlocking {
        // An empty pulled list against existing baselines is
        // suspect (wrong account / truncated answer): nothing
        // is cleared, and the dirty entry still pushes.
        db.library().upsert(localEntry(13, "WATCHING", ep = 2))
        db.anilistSync().upsert(
            AniListSyncState(13, anilistEntryId = 913, remoteStatus = "CURRENT",
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = true)
        )
        serveCollection(collectionBody(emptyList()))
        AniListSync.syncNow(context, full = true)

        assertNotNull(db.library().get(13))
        assertEquals(1, fake.saves().size)
        assertFalse(db.anilistSync().get(13)!!.dirty)
    }

    @Test
    fun accountChange_baselinesStripped_libraryKept_noOldEntryIdSent() = runBlocking {
        // Baselines built under account 777; a different
        // account signs in without sign-out (expired re-login /
        // QR). Its list omits the baselined show: absence must
        // NOT clear the library, and the pending change must
        // push as a new entry, never with 777's entry id.
        db.library().upsert(localEntry(13, "WATCHING", ep = 2))
        db.anilistSync().upsert(
            AniListSyncState(13, anilistEntryId = 913, remoteStatus = "CURRENT",
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = true)
        )
        AniListAuth.saveSession(context, fixtureJwt(2_000_000_000L), 888, "OtherUser")
        serveCollection(collectionBody(listOf(entryJson(99, "CURRENT"))))
        AniListSync.syncNow(context, full = true)

        assertNotNull("library kept across account change", db.library().get(13))
        assertTrue("no save carries the old account's entry id", fake.saves().none {
            it.getJSONObject("variables").optInt("id") == 913
        })
        val state = db.anilistSync().get(13)
        assertTrue(
            "baseline rebuilt under the new account or cleared",
            state == null || state.anilistEntryId != 913
        )
    }

    @Test
    fun unknownBaselineOwner_absenceNeverDeletes() = runBlocking {
        // Legacy baselines whose owner was never recorded are
        // unproven: absence does not delete, baselines strip.
        AniListAuth.clearBaselineOwner(context)
        db.library().upsert(localEntry(13, "WATCHING", ep = 2))
        db.anilistSync().upsert(
            AniListSyncState(13, anilistEntryId = 913, remoteStatus = "CURRENT",
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = false)
        )
        serveCollection(collectionBody(listOf(entryJson(99, "CURRENT"))))
        AniListSync.syncNow(context, full = true)

        assertNotNull(db.library().get(13))
        assertNull(db.anilistSync().get(13)?.anilistEntryId)
        assertNull(db.anilistSync().get(13)?.remoteStatus)
    }

    @Test
    fun massAbsence_sanityThreshold_blocksDeletion() = runBlocking {
        // 20 baselined shows suddenly absent from a non-empty
        // list is a suspect (truncated / wrong) answer, never
        // a mass deletion.
        for (id in 1..20) {
            db.library().upsert(localEntry(id, "WATCHING", ep = 2))
            db.anilistSync().upsert(
                AniListSyncState(id, anilistEntryId = 9000 + id,
                    remoteStatus = "CURRENT", remoteUpdatedAt = 1000L,
                    lastSyncedAt = 1L, dirty = false)
            )
        }
        serveCollection(collectionBody(listOf(entryJson(99, "CURRENT"))))
        AniListSync.syncNow(context, full = true)

        for (id in 1..20) {
            assertNotNull("show $id kept", db.library().get(id))
        }
    }

    @Test
    fun changedDuringPull_absenceSparesTheRow() = runBlocking {
        // Generation snapshot predates the network: a row the
        // viewer changes while the collection is in flight is
        // spared by absence-deletion.
        db.library().upsert(localEntry(13, "WATCHING", ep = 2))
        db.anilistSync().upsert(
            AniListSyncState(13, anilistEntryId = 913, remoteStatus = "CURRENT",
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = false)
        )
        val collection = collectionBody(listOf(entryJson(99, "CURRENT")))
        fake.handler = { req ->
            if (req.optString("query").contains("MediaListCollection")) {
                runBlocking {
                    db.library().upsert(
                        localEntry(13, "WATCHING", ep = 7)
                            .copy(updatedAt = 1_800_000_000_000L)
                    )
                }
                FakeResp(200, collection)
            } else {
                FakeResp(200, saveOkBody(req))
            }
        }
        AniListSync.syncNow(context, full = true)

        assertEquals(7, db.library().get(13)?.watchedEpisode)
    }

    @Test
    fun malformedEntry_disablesAbsenceDeletion() = runBlocking {
        // An entry AniList sent without a readable media id
        // must never read as a removed entry.
        db.library().upsert(localEntry(13, "WATCHING", ep = 2))
        db.anilistSync().upsert(
            AniListSyncState(13, anilistEntryId = 913, remoteStatus = "CURRENT",
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = false)
        )
        serveCollection(collectionBody(listOf(
            entryJson(99, "CURRENT"),
            JSONObject().put("id", 1).put("status", "CURRENT")
        )))
        AniListSync.syncNow(context, full = true)

        assertNotNull(db.library().get(13))
    }

    // ---------- Complete-pull-only ----------

    @Test
    fun chunk2Failure_reconcilesNothing_andRecordsDiagnostics() = runBlocking {
        db.library().upsert(localEntry(21, "WATCHING", ep = 3))
        db.anilistSync().upsert(
            AniListSyncState(21, anilistEntryId = 921, remoteStatus = "CURRENT",
                remoteUpdatedAt = 1000L, lastSyncedAt = 1L, dirty = false)
        )
        val libraryBefore = db.library().get(21)
        val statesBefore = db.anilistSync().all()
        fake.handler = { req ->
            val vars = req.optJSONObject("variables")
            if (req.optString("query").contains("MediaListCollection")) {
                if (vars?.optInt("chunk") == 1) {
                    FakeResp(200, collectionBody(listOf(entryJson(99, "CURRENT")), hasNextChunk = true))
                } else {
                    FakeResp(500, "{\"errors\":[{\"message\":\"boom\"}]}")
                }
            } else {
                FakeResp(200, saveOkBody(req))
            }
        }
        AniListSync.syncNow(context, full = true)

        assertEquals(libraryBefore, db.library().get(21))
        assertNull("chunk 1's show must NOT be imported from a partial pull", db.library().get(99))
        assertEquals(statesBefore, db.anilistSync().all())
        val diagnostics = db.diagnostics().recent().first()
        assertTrue(diagnostics.any { it.stage == "Sync import" })
    }

    @Test
    fun chunkCap_nothingReconciled_tooLargeLine() = runBlocking {
        fake.handler = { req ->
            if (req.optString("query").contains("MediaListCollection")) {
                FakeResp(200, collectionBody(listOf(entryJson(31, "CURRENT")), hasNextChunk = true))
            } else {
                FakeResp(200, saveOkBody(req))
            }
        }
        val summary = AniListSync.syncNow(context, full = true)
        assertEquals("Your AniList list is too large to sync in one go — sync paused", summary)
        assertNull(db.library().get(31))
    }

    // ---------- 429 / 401 ----------

    @Test
    fun rateLimit429_duringPush_aborts_entryStaysDirty() = runBlocking {
        db.library().upsert(localEntry(41, "WATCHING", ep = 3))
        db.anilistSync().upsert(
            AniListSyncState(41, anilistEntryId = 941, remoteStatus = "CURRENT",
                remoteUpdatedAt = 100L, lastSyncedAt = 1L, dirty = true)
        )
        fake.handler = { FakeResp(429, "{}", mapOf("Retry-After" to "30")) }
        val summary = AniListSync.syncNow(context, full = false)

        assertEquals("AniList is busy right now — sync paused and will try again later", summary)
        assertTrue(db.anilistSync().get(41)!!.dirty)
        val diagnostics = db.diagnostics().recent().first()
        assertTrue(diagnostics.any { it.summary == summary })
    }

    @Test
    fun unauthorized401_flipsExpired_libraryUntouched() = runBlocking {
        db.library().upsert(localEntry(43, "WATCHING", ep = 3))
        db.anilistSync().upsert(
            AniListSyncState(43, anilistEntryId = 943, remoteStatus = "CURRENT",
                remoteUpdatedAt = 100L, lastSyncedAt = 1L, dirty = true)
        )
        val before = db.library().get(43)
        fake.handler = { FakeResp(401, "{}") }
        val summary = AniListSync.syncNow(context, full = false)

        assertEquals("Your AniList sign-in has expired — sign in again to keep syncing", summary)
        assertTrue("the door's expired state must be reached", AniListAuth.isExpired(context))
        assertTrue(AniListAuth.isSignedIn(context))
        assertEquals(before, db.library().get(43))
        assertEquals(summary, AniListAuth.lastSyncSummary(context))
    }

    @Test
    fun notSignedIn_isAPlainNoOp() = runBlocking {
        AniListAuth.signOut(context)
        assertEquals("Not signed in to AniList", AniListSync.syncNow(context, full = true))
        assertTrue(fake.requests.isEmpty())
    }
}
