package com.xanyme.app

import com.xanyme.app.data.AiringScheduleEntry
import com.xanyme.app.data.Media
import com.xanyme.app.data.MediaTitle
import com.xanyme.app.ui.screens.airPillLabel
import com.xanyme.app.ui.screens.airingTimeText
import com.xanyme.app.ui.screens.airingWindow
import com.xanyme.app.ui.screens.buildScheduleSections
import com.xanyme.app.ui.screens.scheduleDayLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Airing Schedule shaping contracts (1.7.0).
 *
 * The page's ordering rules are pure — window, day labels, the
 * pinned "Your shows today" lift, Watching-first inside a day,
 * time order — so they are pinned here off-device, the
 * LibraryFocusClaimContractTest pattern. The GraphQL fetch and
 * the on-screen focus behaviour stay box/CI proof, stated
 * plainly: this file proves the SHAPE of the week, not its
 * delivery.
 */
class ScheduleGroupingContractTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val today: LocalDate = LocalDate.of(2026, 12, 7) // a Monday

    private fun at(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toEpochSecond()

    private fun entry(id: Int, date: LocalDate, hour: Int, episode: Int = 1): AiringScheduleEntry =
        AiringScheduleEntry(
            airingAt = at(date, hour),
            episode = episode,
            media = Media(id = id, title = MediaTitle(english = "Show $id"))
        )

    @Test
    fun windowStartsAtLocalMidnightAndRunsSevenFullDays() {
        // Mid-afternoon "now": the window still opens at today's
        // 00:00 local, and closes at the start of the seventh
        // day after it.
        val now = Instant.ofEpochSecond(at(today, 15, 30))
        val (start, end) = airingWindow(now, zone)
        assertEquals(at(today, 0), start)
        assertEquals(at(today.plusDays(7), 0), end)
        assertEquals(7 * 24 * 3600L, end - start)
    }

    @Test
    fun dayLabelsAreTodayTomorrowThenWeekdayNames() {
        assertEquals("Today", scheduleDayLabel(today, today))
        assertEquals("Tomorrow", scheduleDayLabel(today.plusDays(1), today))
        assertEquals("Wednesday", scheduleDayLabel(today.plusDays(2), today))
        assertEquals("Sunday", scheduleDayLabel(today.plusDays(6), today))
    }

    @Test
    fun airingTimeReadsInTheViewersOwnTime() {
        assertEquals("4:30 PM", airingTimeText(at(today, 16, 30), zone))
        assertEquals("12:05 AM", airingTimeText(at(today, 0, 5), zone))
        // The same instant in UTC reads five and a half hours earlier.
        assertEquals("11:00 AM", airingTimeText(at(today, 16, 30), ZoneId.of("UTC")))
    }

    @Test
    fun airPillIsTemporalOnlyWithTheSpecThresholds() {
        // C-B13: the pill is temporal only — passed → "Aired",
        // <60 min → "Soon", <24 h → "in {h}h", ≥24 h → "in {d}d".
        // No LIVE / airing-now label exists at any offset.
        val now = at(today, 12, 0)
        assertEquals("Aired", airPillLabel(now - 1, now))
        assertEquals("Aired", airPillLabel(now - 3600, now))
        assertEquals("Soon", airPillLabel(now, now))
        assertEquals("Soon", airPillLabel(now + 59 * 60, now))
        assertEquals("in 1h", airPillLabel(now + 3600, now))
        assertEquals("in 23h", airPillLabel(now + 23 * 3600, now))
        assertEquals("in 1d", airPillLabel(now + 24 * 3600, now))
        assertEquals("in 6d", airPillLabel(now + 6 * 24 * 3600, now))
    }

    @Test
    fun todaysWatchingAiringsArePinnedAndNotDrawnTwice() {
        val watchingTodayLate = entry(1, today, 22)
        val watchingTodayEarly = entry(2, today, 9)
        val otherToday = entry(3, today, 12)
        val sections = buildScheduleSections(
            listOf(watchingTodayLate, otherToday, watchingTodayEarly),
            watchingIds = setOf(1, 2),
            today = today,
            zone = zone
        )
        // Pinned, in time order.
        assertEquals(listOf(2, 1), sections.pinnedToday.map { it.media?.id })
        // The Today group keeps only the non-Watching airing.
        val todayGroup = sections.days.single { it.date == today }
        assertEquals("Today", todayGroup.label)
        assertEquals(listOf(3), todayGroup.entries.map { it.media?.id })
    }

    @Test
    fun watchingSortsFirstWithinADayThenByTime() {
        val otherEarly = entry(3, today.plusDays(1), 8)
        val watchingLate = entry(1, today.plusDays(1), 23)
        val otherMid = entry(4, today.plusDays(1), 15)
        val sections = buildScheduleSections(
            listOf(otherEarly, watchingLate, otherMid),
            watchingIds = setOf(1),
            today = today,
            zone = zone
        )
        // Tomorrow's Watching show is NOT pinned (the pin is for
        // today only) — it leads its day instead.
        assertTrue(sections.pinnedToday.isEmpty())
        val tomorrow = sections.days.single { it.date == today.plusDays(1) }
        assertEquals("Tomorrow", tomorrow.label)
        assertEquals(listOf(1, 3, 4), tomorrow.entries.map { it.media?.id })
    }

    @Test
    fun daysRunInCalendarOrderAndBrokenEntriesAreDropped() {
        val later = entry(5, today.plusDays(3), 10)
        val sooner = entry(6, today.plusDays(1), 10)
        val noTime = AiringScheduleEntry(airingAt = null, episode = 1, media = Media(id = 7))
        val noShow = AiringScheduleEntry(airingAt = at(today, 10), episode = 1, media = null)
        val sections = buildScheduleSections(
            listOf(later, noTime, sooner, noShow),
            watchingIds = emptySet(),
            today = today,
            zone = zone
        )
        assertEquals(
            listOf(today.plusDays(1), today.plusDays(3)),
            sections.days.map { it.date }
        )
        assertEquals(
            listOf(6, 5),
            sections.days.flatMap { it.entries }.map { it.media?.id }
        )
    }
}
