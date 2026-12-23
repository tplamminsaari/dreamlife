package com.dreamlife.app.ui.journaling

import com.dreamlife.app.local.entity.JournalEntry
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Pure date math for the journaling pagers, kept free of Android/Compose imports so it
 * is unit-testable on the JVM.
 *
 * Day-mode pages are a CONTINUOUS calendar (see [dayForPage]): every day is a page,
 * whether it has entries or not, so swiping always moves exactly one day and empty
 * days simply render an empty state. Week-mode pages are DERIVED from the entries:
 * only weeks that contain entries become pages, so swiping skips empty weeks — this
 * is what makes the CONCEPT's "swiping goes to the previous/next week when there is
 * an entry" work without any special-case logic.
 *
 * Weeks start on Monday (ISO). Entry lists are sorted newest-first, matching the
 * DAO's ORDER BY createdAt DESC. Pure JVM math, same pattern as VisionboardMath and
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

    /**
     * Day-mode page bounds. Page 0 is [FIRST_DAY] and each next page is one day
     * LATER, so swiping left moves forward in time and swiping right back into
     * the past — the standard calendar mental model, with time flowing left to
     * right (past on the left, future on the right). The wide fixed range keeps
     * the page↔day mapping absolute: a restored pager page always shows the same
     * calendar day, across process death and midnight.
     */
    val FIRST_DAY: LocalDate = LocalDate.of(2000, 1, 1)
    val LAST_DAY: LocalDate = LocalDate.of(2100, 12, 31)

    /** Total number of day-mode pages. */
    fun dayPageCount(): Int =
        (ChronoUnit.DAYS.between(FIRST_DAY, LAST_DAY) + 1).toInt()

    /** The calendar day shown on day-mode [page]. */
    fun dayForPage(page: Int): LocalDate = FIRST_DAY.plusDays(page.toLong())

    /** Day-mode page showing [day], clamped into the page range. */
    fun pageForDay(day: LocalDate): Int =
        ChronoUnit.DAYS.between(FIRST_DAY, day).toInt().coerceIn(0, dayPageCount() - 1)

    /**
     * Timestamp for a new entry written to [day]: that day at the current time of
     * day in [zone]. For today this is simply now; for other days it places the
     * entry at the same wall-clock time on that day, so successive saves keep
     * their creation order (newest first) within the day. [now] is injectable
     * for tests.
     */
    fun createdAtForDay(day: LocalDate, zone: ZoneId, now: Instant = Instant.now()): Long {
        val time = now.atZone(zone).toLocalTime()
        return day.atTime(time).atZone(zone).toInstant().toEpochMilli()
    }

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

    /** Page index of the week containing [date] in [weekPages], or -1 when empty. */
    fun indexOfWeek(weekPages: List<LocalDate>, date: LocalDate): Int =
        weekPages.indexOf(weekStart(date))
}
