package com.dreamlife.app.ui.journaling

import com.dreamlife.app.local.entity.JournalEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** JVM tests for the journaling pager date math: continuous day pages, entry-derived week pages. */
class JournalDatesTest {

    private val zone = ZoneOffset.UTC

    /** 2025-06-16 is a Monday; 2025-06-22 a Sunday of the same ISO week. */
    private fun entry(text: String, day: LocalDate, hour: Int = 12): JournalEntry =
        JournalEntry(
            text = text,
            createdAt = day.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        )

    @Test
    fun weekStartIsMonday() {
        assertEquals(LocalDate.of(2025, 6, 16), JournalDates.weekStart(LocalDate.of(2025, 6, 16)))
        assertEquals(LocalDate.of(2025, 6, 16), JournalDates.weekStart(LocalDate.of(2025, 6, 18)))
        // Sunday belongs to the week that started the previous Monday.
        assertEquals(LocalDate.of(2025, 6, 16), JournalDates.weekStart(LocalDate.of(2025, 6, 22)))
        // Monday itself starts a new week.
        assertEquals(LocalDate.of(2025, 6, 23), JournalDates.weekStart(LocalDate.of(2025, 6, 23)))
    }

    @Test
    fun dayPagesFormAContinuousCalendar() {
        // Page 0 is the lower bound; each next page is one day LATER, so
        // swiping left moves forward in time.
        assertEquals(JournalDates.FIRST_DAY, JournalDates.dayForPage(0))
        assertEquals(JournalDates.FIRST_DAY.plusDays(1), JournalDates.dayForPage(1))
        assertEquals(
            JournalDates.LAST_DAY,
            JournalDates.dayForPage(JournalDates.dayPageCount() - 1)
        )
    }

    @Test
    fun pageForDayRoundTripsWithDayForPage() {
        val today = LocalDate.of(2026, 12, 23)
        val page = JournalDates.pageForDay(today)
        assertEquals(today, JournalDates.dayForPage(page))
        assertEquals(0, JournalDates.pageForDay(JournalDates.FIRST_DAY))
        assertEquals(JournalDates.dayPageCount() - 1, JournalDates.pageForDay(JournalDates.LAST_DAY))
        // One page step == one day step, in both directions.
        assertEquals(today.plusDays(1), JournalDates.dayForPage(page + 1))
        assertEquals(today.minusDays(1), JournalDates.dayForPage(page - 1))
    }

    @Test
    fun pageForDayClampsOutsideTheRange() {
        assertEquals(0, JournalDates.pageForDay(JournalDates.FIRST_DAY.minusDays(1)))
        assertEquals(
            JournalDates.dayPageCount() - 1,
            JournalDates.pageForDay(JournalDates.LAST_DAY.plusDays(1))
        )
    }

    @Test
    fun dayPageCountCoversTheWholeRange() {
        val expected =
            (java.time.temporal.ChronoUnit.DAYS.between(JournalDates.FIRST_DAY, JournalDates.LAST_DAY) + 1).toInt()
        assertEquals(expected, JournalDates.dayPageCount())
        assertTrue(JournalDates.dayPageCount() > 36_000) // ~100 years of days
    }

    @Test
    fun createdAtForDayUsesSelectedDayAtCurrentTimeOfDay() {
        val now = LocalDateTime.of(2026, 12, 23, 15, 45).toInstant(ZoneOffset.UTC)
        val target = LocalDate.of(2026, 12, 20) // three days earlier
        val entry = JournalEntry(text = "x", createdAt = JournalDates.createdAtForDay(target, zone, now))
        assertEquals(target, JournalDates.dayOf(entry, zone))
        assertEquals(15, JournalDates.timeOf(entry, zone).hour)
        assertEquals(45, JournalDates.timeOf(entry, zone).minute)
    }

    @Test
    fun createdAtForTodayIsNow() {
        val now = LocalDateTime.of(2026, 12, 23, 15, 45).toInstant(ZoneOffset.UTC)
        val today = LocalDate.of(2026, 12, 23)
        assertEquals(now.toEpochMilli(), JournalDates.createdAtForDay(today, zone, now))
    }

    @Test
    fun createdAtForDayKeepsSaveOrderWithinTheDay() {
        val day = LocalDate.of(2026, 12, 20)
        val first = JournalDates.createdAtForDay(
            day, zone, LocalDateTime.of(2026, 12, 23, 9, 0).toInstant(ZoneOffset.UTC)
        )
        val second = JournalDates.createdAtForDay(
            day, zone, LocalDateTime.of(2026, 12, 23, 9, 5).toInstant(ZoneOffset.UTC)
        )
        assertTrue(second > first)
    }

    @Test
    fun weekPagesSkipEmptyWeeks() {
        // Entries in the weeks of Jun 16 and Jun 30 — the week of Jun 23 is empty and
        // must not become a page (this is what makes swiping skip empty weeks).
        val entries = listOf(
            entry("new", LocalDate.of(2025, 6, 30)),
            entry("old", LocalDate.of(2025, 6, 16))
        )
        assertEquals(
            listOf(LocalDate.of(2025, 6, 30), LocalDate.of(2025, 6, 16)),
            JournalDates.weekPages(entries, zone)
        )
    }

    @Test
    fun sundayAndMondayEntriesLandInDifferentWeeks() {
        val entries = listOf(
            entry("sun", LocalDate.of(2025, 6, 22)),
            entry("mon", LocalDate.of(2025, 6, 23))
        )
        assertEquals(
            listOf(LocalDate.of(2025, 6, 23), LocalDate.of(2025, 6, 16)),
            JournalDates.weekPages(entries, zone)
        )
    }

    @Test
    fun entriesForDayFiltersByZoneDay() {
        val day = LocalDate.of(2025, 6, 16)
        val entries = listOf(
            entry("morning", day, hour = 8),
            entry("other", LocalDate.of(2025, 6, 17)),
            entry("evening", day, hour = 20)
        )
        val result = JournalDates.entriesForDay(entries, day, zone)
        assertEquals(listOf("morning", "evening"), result.map { it.text })
    }

    @Test
    fun entriesForWeekSpansMondayToSunday() {
        val monday = LocalDate.of(2025, 6, 16)
        val entries = listOf(
            entry("mon", monday),
            entry("sun", LocalDate.of(2025, 6, 22)),
            entry("next-mon", LocalDate.of(2025, 6, 23)),
            entry("prev-sun", LocalDate.of(2025, 6, 15))
        )
        val result = JournalDates.entriesForWeek(entries, monday, zone)
        assertEquals(listOf("mon", "sun"), result.map { it.text })
    }

    @Test
    fun daysOfWeekReturnsSevenDaysFromMonday() {
        val days = JournalDates.daysOfWeek(LocalDate.of(2025, 6, 16))
        assertEquals(7, days.size)
        assertEquals(LocalDate.of(2025, 6, 16), days.first())
        assertEquals(LocalDate.of(2025, 6, 22), days.last())
    }

    @Test
    fun indexOfWeekResolvesOnlyWeeksWithPages() {
        val pages = listOf(LocalDate.of(2025, 6, 30), LocalDate.of(2025, 6, 16))
        assertEquals(0, JournalDates.indexOfWeek(pages, LocalDate.of(2025, 6, 30)))
        // Any day inside a page's week resolves to that week's page.
        assertEquals(1, JournalDates.indexOfWeek(pages, LocalDate.of(2025, 6, 22)))
        assertEquals(-1, JournalDates.indexOfWeek(pages, LocalDate.of(2025, 6, 23)))
    }

    @Test
    fun emptyEntriesProduceNoWeekPages() {
        // Day mode no longer derives pages from entries (continuous calendar),
        // so only week mode has the empty-derivation rule.
        assertTrue(JournalDates.weekPages(emptyList(), zone).isEmpty())
    }

    @Test
    fun dayOfRespectsTheZone() {
        // 2025-06-16T23:30Z is still Jun 16 in UTC but already Jun 17 in Helsinki
        // (UTC+3 in summer) — a dropped zone parameter would fail this.
        val utcMillis = LocalDateTime.of(2025, 6, 16, 23, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        val entry = JournalEntry(text = "late", createdAt = utcMillis)
        assertEquals(LocalDate.of(2025, 6, 16), JournalDates.dayOf(entry, ZoneOffset.UTC))
        assertEquals(LocalDate.of(2025, 6, 17), JournalDates.dayOf(entry, ZoneId.of("Europe/Helsinki")))
    }

    @Test
    fun timeOfRespectsTheZone() {
        val utcMillis = LocalDateTime.of(2025, 6, 16, 23, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        val entry = JournalEntry(text = "late", createdAt = utcMillis)
        assertEquals(23, JournalDates.timeOf(entry, ZoneOffset.UTC).hour)
        assertEquals(2, JournalDates.timeOf(entry, ZoneId.of("Europe/Helsinki")).hour)
    }
}
