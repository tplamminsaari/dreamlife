package com.dreamlife.app.ui.journaling

import com.dreamlife.app.local.entity.JournalEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** JVM tests for the pager page derivation — empty days/weeks must never become pages. */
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
    fun dayPagesAreDistinctAndNewestFirst() {
        val entries = listOf(
            entry("a", LocalDate.of(2025, 6, 16)),
            entry("b", LocalDate.of(2025, 6, 18)),
            entry("c", LocalDate.of(2025, 6, 16), hour = 18) // same day as "a"
        )
        assertEquals(
            listOf(LocalDate.of(2025, 6, 18), LocalDate.of(2025, 6, 16)),
            JournalDates.dayPages(entries, zone)
        )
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
    fun indexOfDayAndWeek() {
        val pages = listOf(LocalDate.of(2025, 6, 30), LocalDate.of(2025, 6, 16))
        assertEquals(0, JournalDates.indexOfDay(pages, LocalDate.of(2025, 6, 30)))
        assertEquals(1, JournalDates.indexOfDay(pages, LocalDate.of(2025, 6, 16)))
        assertEquals(-1, JournalDates.indexOfDay(pages, LocalDate.of(2025, 6, 17)))
        // Any day inside a page's week resolves to that week's page.
        assertEquals(1, JournalDates.indexOfWeek(pages, LocalDate.of(2025, 6, 22)))
        assertEquals(-1, JournalDates.indexOfWeek(pages, LocalDate.of(2025, 6, 23)))
    }

    @Test
    fun emptyEntriesProduceNoPages() {
        assertTrue(JournalDates.dayPages(emptyList(), zone).isEmpty())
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
