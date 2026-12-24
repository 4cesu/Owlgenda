package com.owlgenda.logic

import com.owlgenda.data.Assignment
import com.owlgenda.data.newId
import java.time.DayOfWeek
import java.time.LocalDate

const val MAX_REPEATS = 200

/** Every [everyWeeks] weeks on [days], up to and including [until]. */
data class Repeat(val days: Set<DayOfWeek>, val everyWeeks: Int, val until: LocalDate)

/** The dates after [first] on which the work comes back. */
fun repeatDates(first: LocalDate, repeat: Repeat): List<LocalDate> {
    val monday = first.minusDays(first.dayOfWeek.value - 1L)
    val step = repeat.everyWeeks.coerceAtLeast(1)
    return generateSequence(first.plusDays(1)) { it.plusDays(1) }
        .takeWhile { it <= repeat.until }
        .filter { it.dayOfWeek in repeat.days && (it.toEpochDay() - monday.toEpochDay()) / 7 % step == 0L }
        .take(MAX_REPEATS - 1).toList()
}

/** Makes one assignment for each date. Each can then be done or changed by itself. */
fun repeated(first: Assignment, repeat: Repeat): List<Assignment> {
    val start = first.copy(seriesId = first.seriesId ?: newId())
    return listOf(start) + repeatDates(first.date, repeat).map { date ->
        start.copy(
            id = newId(), dueDate = date.toString(), doneAt = null, snoozedUntil = null,
            steps = first.steps.map { it.copy(done = false) },
        )
    }
}

/** This one and the unfinished ones after it. */
fun thisAndLater(all: List<Assignment>, from: Assignment): List<Assignment> =
    if (from.seriesId == null) listOf(from)
    else all.filter { it.id == from.id || (it.seriesId == from.seriesId && !it.isDone && it.date > from.date) }

/** Copies an edit to a later repeat. Its own progress and photos stay; the date moves by the same number of days. */
fun applyEdit(before: Assignment, after: Assignment, target: Assignment): Assignment {
    if (target.id == after.id) return after
    val moved = after.date.toEpochDay() - before.date.toEpochDay()
    return target.copy(
        title = after.title, subjectId = after.subjectId, dueDate = target.date.plusDays(moved).toString(), dueTime = after.dueTime,
        type = after.type, priority = after.priority, notes = after.notes, links = after.links, reminders = after.reminders,
        steps = after.steps.map { step -> step.copy(done = target.steps.find { it.text == step.text }?.done ?: false) },
    )
}
