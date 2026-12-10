package com.feidbo.marathon.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** A day of the month you can't train: the [nth] (1st–5th) [weekday] of every month. */
data class BlockedDay(val nth: Int, val weekday: DayOfWeek) {
    fun matches(date: LocalDate): Boolean = date.dayOfWeek == weekday && (date.dayOfMonth - 1) / 7 + 1 == nth
    val key: String get() = "$nth-${weekday.name}"
    val label: String get() = "${ordinalWord(nth)} ${weekday.getDisplayName(TextStyle.SHORT, Locale.US)}"

    companion object {
        fun parse(key: String): BlockedDay? {
            val (n, w) = key.split("-").takeIf { it.size == 2 } ?: return null
            val nth = n.toIntOrNull()?.takeIf { it in 1..5 } ?: return null
            val weekday = runCatching { DayOfWeek.valueOf(w) }.getOrNull() ?: return null
            return BlockedDay(nth, weekday)
        }
        fun ordinalWord(n: Int) = when (n) { 1 -> "1st"; 2 -> "2nd"; 3 -> "3rd"; else -> "${n}th" }
    }
}

/**
 * Days you can't train (your request, Dec 10 2026): the 1st and 3rd Tuesday and, usually, the 2nd Thursday of each
 * month. A training day that lands on one trades places with the rest day after it, the same swap as "Rest today,
 * do this workout tomorrow". The rules apply from [FROM] (Dec 10 is itself a 2nd Thursday); [Settings.freeDays] holds the days you said you're free
 * after all ("Swap back").
 */
object Availability {
    val FROM: LocalDate = LocalDate.of(2026, 12, 10)
    val DEFAULT: Set<BlockedDay> = setOf(
        BlockedDay(1, DayOfWeek.TUESDAY), BlockedDay(3, DayOfWeek.TUESDAY), BlockedDay(2, DayOfWeek.THURSDAY),
    )

    fun isBlocked(day: PlannedDay, settings: Settings): Boolean =
        day.date >= FROM && day.index !in settings.freeDays && settings.blockedDays.any { it.matches(day.date) }

    /** The rule that blocks [date], for labels ("2nd Thu"). */
    fun ruleFor(date: LocalDate, settings: Settings): BlockedDay? = settings.blockedDays.firstOrNull { it.matches(date) }

    fun summary(rules: Set<BlockedDay>): String =
        if (rules.isEmpty()) "none"
        else rules.sortedWith(compareBy({ it.weekday }, { it.nth })).groupBy { it.weekday }.entries.joinToString(", ") { (w, r) ->
            r.joinToString(" & ") { BlockedDay.ordinalWord(it.nth) } + " " + w.getDisplayName(TextStyle.SHORT, Locale.US)
        }
}
