package com.owlgenda.logic

import com.owlgenda.data.Assignment
import com.owlgenda.data.ClassTime
import com.owlgenda.data.Library
import com.owlgenda.data.Settings
import com.owlgenda.data.Subject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

enum class Group(val label: String) { Overdue("Overdue"), Today("Today"), Week("This week"), Later("Later"), Done("Done") }

fun groupOf(item: Assignment, now: LocalDateTime): Group {
    val today = now.toLocalDate()
    return when {
        item.isDone -> Group.Done
        item.due < now -> Group.Overdue
        item.date == today -> Group.Today
        item.date <= today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)) -> Group.Week
        else -> Group.Later
    }
}

/** Soonest first, then most important. Finished work shows the newest first. */
fun grouped(items: List<Assignment>, now: LocalDateTime): Map<Group, List<Assignment>> =
    items.groupBy { groupOf(it, now) }.toSortedMap().mapValues { (group, list) ->
        if (group == Group.Done) list.sortedByDescending { it.doneAt }
        else list.sortedWith(compareBy<Assignment> { it.due }.thenByDescending { it.priority })
    }

data class ClassToday(val subject: Subject, val time: ClassTime)

/** Classes on [date], or none outside the term. */
fun classesOn(date: LocalDate, library: Library): List<ClassToday> {
    if (!inTerm(date, library.settings)) return emptyList()
    return library.subjects.flatMap { s -> s.classes.filter { it.day == date.dayOfWeek.value }.map { ClassToday(s, it) } }
        .sortedBy { it.time.start }
}

private fun inTerm(date: LocalDate, settings: Settings): Boolean {
    val start = settings.termStart?.let(LocalDate::parse)
    val end = settings.termEnd?.let(LocalDate::parse)
    return (start == null || date >= start) && (end == null || date <= end)
}

private const val BUSY_DAYS = 2L
private const val BUSY_LOOK_AHEAD = 7L

data class Busy(val start: LocalDate, val end: LocalDate, val items: List<Assignment>)

/** The first pair of days in the coming week with at least [Settings.busyCount] things due. */
fun busyStretch(items: List<Assignment>, settings: Settings, today: LocalDate): Busy? {
    if (!settings.busyWarning) return null
    val open = items.filter { !it.isDone && it.date >= today }
    return (0 until BUSY_LOOK_AHEAD).asSequence().map(today::plusDays).map { start ->
        val end = start.plusDays(BUSY_DAYS - 1)
        Busy(start, end, open.filter { it.date in start..end }.sortedBy { it.due })
    }.firstOrNull { it.items.size >= settings.busyCount && it.items.first().date == it.start }
}

data class WeekCount(val monday: LocalDate, val onTime: Int, val late: Int)

data class Stats(val streak: Int, val best: Int, val onTimePercent: Int?, val weeks: List<WeekCount>, val perSubject: List<Pair<String?, Int>>)

private const val STAT_WEEKS = 8L

/** Work that is overdue and unfinished counts as late. Days with nothing due change nothing. */
fun statsOf(items: List<Assignment>, now: LocalDateTime): Stats {
    val judged = items.filter { it.isDone || it.due < now }.sortedBy { it.due }
    val runs = judged.runningFold(0) { run, item -> if (item.onTime) run + 1 else 0 }
    val monday = now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weeks = (STAT_WEEKS - 1 downTo 0).map { monday.minusWeeks(it) }.map { start ->
        val done = items.filter { it.isDone && LocalDateTime.parse(it.doneAt).toLocalDate() in start..start.plusDays(6) }
        WeekCount(start, done.count { it.onTime }, done.count { !it.onTime })
    }
    return Stats(
        streak = runs.last(), best = runs.max(),
        onTimePercent = if (judged.isEmpty()) null else judged.count { it.onTime } * 100 / judged.size,
        weeks = weeks,
        perSubject = items.groupingBy { it.subjectId }.eachCount().toList().sortedByDescending { it.second },
    )
}
