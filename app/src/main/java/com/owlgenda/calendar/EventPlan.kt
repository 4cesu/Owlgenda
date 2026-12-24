package com.owlgenda.calendar

import com.owlgenda.data.Assignment
import com.owlgenda.data.EventLink
import com.owlgenda.data.Subject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** When an event says the work is due. [time] is null for an all-day event. */
data class EventDue(val date: LocalDate, val time: LocalTime?) {
    override fun toString() = "$date ${time ?: ""}"
}

val Assignment.eventDue get() = EventDue(date, time)

fun eventTitle(item: Assignment, subject: Subject?) =
    (if (item.isDone) "✓ " else "") + listOfNotNull(subject?.name, item.title).joinToString(": ")

/** What an event looked like when Owlgenda last wrote it: the due date on the first line, then the title. */
fun pushedText(item: Assignment, subject: Subject?) = "${item.eventDue}\n${eventTitle(item, subject)}"

sealed interface EventStep {
    data object Nothing : EventStep
    data object Add : EventStep
    data object Rewrite : EventStep
    /** The user moved the event in their calendar app, so ask which time is right. */
    data class Ask(val due: EventDue) : EventStep
}

/** @param event when the event in the calendar is due now, or null when the user deleted it there. */
fun stepFor(item: Assignment, subject: Subject?, link: EventLink?, event: EventDue?, now: LocalDateTime): EventStep {
    if (link == null) return if (!item.isDone && item.due >= now) EventStep.Add else EventStep.Nothing
    if (event == null) return EventStep.Nothing
    val oldDue = link.pushed.substringBefore('\n')
    val moved = event.toString() != oldDue && event != item.eventDue
    if (moved && item.eventDue.toString() == oldDue && !item.isDone) return EventStep.Ask(event)
    return if (link.pushed != pushedText(item, subject) || moved) EventStep.Rewrite else EventStep.Nothing
}
