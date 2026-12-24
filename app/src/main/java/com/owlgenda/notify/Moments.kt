package com.owlgenda.notify

import com.owlgenda.data.Assignment
import com.owlgenda.data.Library
import com.owlgenda.logic.busyStretch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Work without a time is reminded as if it were due at 6 PM, so nobody is woken at midnight. */
private val NO_TIME_DUE: LocalTime = LocalTime.of(18, 0)
val BUSY_TIME: LocalTime = LocalTime.of(17, 0)
private val TONIGHT: LocalTime = LocalTime.of(19, 0)
private val MORNING: LocalTime = LocalTime.of(8, 0)

/** @param assignmentId null for the busy-week warning. */
data class Moment(val at: LocalDateTime, val assignmentId: String?)

/** When [item] wants attention. A snooze replaces the reminders before it. */
fun remindersFor(item: Assignment, defaults: List<Int>): List<LocalDateTime> {
    if (item.isDone) return emptyList()
    val due = item.date.atTime(item.time ?: NO_TIME_DUE)
    val snoozed = item.snoozedUntil?.let(LocalDateTime::parse)
    val planned = (item.reminders ?: defaults).map { due.minusMinutes(it.toLong()) }
    return (planned.filter { snoozed == null || it > snoozed } + listOfNotNull(snoozed)).distinct().sorted()
}

/** Every reminder still to come after [after]. Ones that had passed before the work was last changed are left out. */
fun momentsAfter(library: Library, after: LocalDateTime, busyUntil: LocalDate?): List<Moment> {
    val work = library.assignments.flatMap { item ->
        val changed = library.changedAt[item.id]
        remindersFor(item, library.settings.reminders).filter { it > after && (changed == null || it > changed) }.map { Moment(it, item.id) }
    }
    val today = after.toLocalDate()
    val busy = busyStretch(library.assignments, library.settings, today)?.takeIf { busyUntil == null || it.start > busyUntil }
    val busyAt = today.atTime(BUSY_TIME).let { if (it > after) it else it.plusDays(1) }
    return (work + listOfNotNull(busy?.let { Moment(busyAt, null) })).sortedBy { it.at }
}

enum class Snooze(val label: String) { Hour("In 1 hour"), Tonight("Tonight"), Tomorrow("Tomorrow") }

fun snoozeTime(choice: Snooze, now: LocalDateTime): LocalDateTime = when (choice) {
    Snooze.Hour -> now.plusHours(1).withSecond(0).withNano(0)
    // The button may be pressed long after the reminder came.
    Snooze.Tonight -> now.toLocalDate().atTime(TONIGHT).let { if (it > now) it else snoozeTime(Snooze.Hour, now) }
    Snooze.Tomorrow -> now.toLocalDate().plusDays(1).atTime(MORNING)
}

fun snoozeChoices(now: LocalDateTime) = Snooze.entries.filter { it != Snooze.Tonight || now.toLocalTime() < BUSY_TIME }
