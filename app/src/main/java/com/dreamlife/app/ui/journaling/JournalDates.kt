package com.dreamlife.app.ui.journaling

import com.dreamlife.app.local.entity.JournalEntry
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Pure date math for the journaling pagers, kept free of Android/Compose imports so it
 * is unit-testable on the JVM.
 *
 * Pager pages are DERIVED from the entries: only days (day mode) and weeks (week mode)
 * that actually contain entries become pages. Empty days and weeks simply do not exist
 * as pages, so swiping skips them naturally — this is what makes the CONCEPT's
 * "swiping goes to the previous/next week when there is an entry" work without any
 * special-case logic.
 *
 * Weeks start on Monday (ISO). All lists are sorted newest-first, matching the DAO's
 * ORDER BY createdAt DESC. Pure JVM math, same pattern as VisionboardMath and
 * BoardImageMath in the visionboard package.
 */
object JournalDates {

    /** The calendar day an entry belongs to, in [zone]. */
    fun dayOf(entry: JournalEntry, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(entry.createdAt).atZone(zone).toLocalDate()

    /** The wall-clock time of an entry, in [zone]. */
    fun timeOf(entry: JournalEntry, zone: ZoneId): LocalTime =
        Instant.ofEpochMilli(entry.createdAt).atZone(zone).toLocalTime()

    /** Monday of the week containing [day]. */
    fun weekStart(day: LocalDate): LocalDate =
        day.minusDays((day.dayOfWeek.value - 1).toLong())

    /** Day-mode pages: distinct days with entries, newest first. */
    fun dayPages(entries: List<JournalEntry>, zone: ZoneId): List<LocalDate> =
        entries.map { dayOf(it, zone) }.distinct().sortedDescending()

    /** Week-mode pages: distinct week-start Mondays with entries, newest first. */
    fun weekPages(entries: List<JournalEntry>, zone: ZoneId): List<LocalDate> =
        entries.map { weekStart(dayOf(it, zone)) }.distinct().sortedDescending()

    /** Entries of [day], newest first (input order preserved). */
    fun entriesForDay(entries: List<JournalEntry>, day: LocalDate, zone: ZoneId): List<JournalEntry> =
        entries.filter { dayOf(it, zone) == day }

    /** Entries of the week starting at [weekStartDay], newest first (input order preserved). */
    fun entriesForWeek(entries: List<JournalEntry>, weekStartDay: LocalDate, zone: ZoneId): List<JournalEntry> =
        entries.filter {
            val day = dayOf(it, zone)
            !day.isBefore(weekStartDay) && day.isBefore(weekStartDay.plusDays(7))
        }

    /** The seven days of the week starting at [weekStartDay]. */
    fun daysOfWeek(weekStartDay: LocalDate): List<LocalDate> =
        (0L..6L).map { weekStartDay.plusDays(it) }

    /** Page index of [day] in [dayPages], or -1 when that day has no entries. */
    fun indexOfDay(dayPages: List<LocalDate>, day: LocalDate): Int = dayPages.indexOf(day)

    /** Page index of the week containing [date] in [weekPages], or -1 when empty. */
    fun indexOfWeek(weekPages: List<LocalDate>, date: LocalDate): Int =
        weekPages.indexOf(weekStart(date))
}
