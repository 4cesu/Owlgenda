package com.owlgenda.ui

import com.owlgenda.data.Assignment
import com.owlgenda.data.DAY_MINUTES
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Whether this phone shows 17:00 instead of 5:00 PM. */
@Volatile
var clock24 = false

private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)
private val DAY = format("EEEE")
private val SHORT = format("EEE, d MMM")
private val SHORT_YEAR = format("d MMM yyyy")
private val LONG = format("EEEE, d MMMM")

fun timeText(time: LocalTime): String = time.format(format(if (clock24) "HH:mm" else "h:mm a"))
fun timeText(minutes: Int) = timeText(LocalTime.of(minutes / 60, minutes % 60))
fun dayName(date: LocalDate): String = date.format(DAY)
fun longDate(date: LocalDate): String = date.format(LONG)
fun shortDate(date: LocalDate, today: LocalDate = LocalDate.now()): String = date.format(if (date.year == today.year) SHORT else SHORT_YEAR)

fun nearDate(date: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, date)) {
    -1L -> "Yesterday"
    0L -> "Today"
    1L -> "Tomorrow"
    in 2L..6L -> dayName(date)
    else -> shortDate(date, today)
}

/** Such as "Due tomorrow at 5:00 PM" or "Was due yesterday". */
fun dueText(item: Assignment, now: LocalDateTime): String {
    val day = nearDate(item.date, now.toLocalDate()).let { if (it.startsWith("To") || it.startsWith("Yes")) it.lowercase() else it }
    return (if (item.due < now) "Was due " else "Due ") + day + item.time?.let { " at ${timeText(it)}" }.orEmpty()
}

fun plural(count: Int, one: String, many: String = "${one}s") = "$count ${if (count == 1) one else many}"

fun beforeText(minutes: Int): String = when {
    minutes == 0 -> "When due"
    minutes % (7 * DAY_MINUTES) == 0 -> plural(minutes / (7 * DAY_MINUTES), "week") + " before"
    minutes % DAY_MINUTES == 0 -> plural(minutes / DAY_MINUTES, "day") + " before"
    minutes % 60 == 0 -> plural(minutes / 60, "hour") + " before"
    else -> plural(minutes, "minute") + " before"
}

fun remindersText(minutes: List<Int>) = if (minutes.isEmpty()) "No reminders" else minutes.sortedDescending().joinToString(", ") { beforeText(it) }

/** 90 instead of 90.0, but 89.6 stays. */
fun number(value: Double): String = if (value == Math.rint(value)) value.toLong().toString() else String.format(Locale.ENGLISH, "%.2f", value).trimEnd('0')
fun percent(value: Double): String = String.format(Locale.ENGLISH, "%.1f", value).removeSuffix(".0") + "%"
