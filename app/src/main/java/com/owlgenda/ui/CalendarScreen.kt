package com.owlgenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.owlgenda.calendar.MovedEvent
import com.owlgenda.calendar.PhoneEvent
import com.owlgenda.data.Library
import com.owlgenda.logic.classesOn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private const val MAX_DOTS = 3

@Composable
fun CalendarScreen(library: Library, start: LocalDate?, onSelect: (LocalDate) -> Unit, go: (String) -> Unit) {
    val now = rememberNow()
    var chosen by rememberSaveable { mutableStateOf((start ?: now.toLocalDate()).toString()) }
    var week by rememberSaveable { mutableStateOf(false) }
    val day = LocalDate.parse(chosen)
    fun select(date: LocalDate) { chosen = date.toString() }
    LaunchedEffect(chosen) { onSelect(day) }
    val first = (if (week) day else day.withDayOfMonth(1)).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val last = (if (week) day else day.with(TemporalAdjusters.lastDayOfMonth())).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    val events = phoneEvents(first, last).groupBy { it.date }
    val moved by LocalActions.current.app.calendar.moved.collectAsStateWithLifecycle()

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 720.dp
        Column(Modifier.widthIn(max = if (wide) 1000.dp else MAX_WIDTH).fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 104.dp)) {
            TopRow(day.format(MONTH)) {
                IconAction(Icons.Back, if (week) "Week before" else "Month before") { select(if (week) day.minusWeeks(1) else day.minusMonths(1)) }
                IconAction(Icons.Next, if (week) "Week after" else "Month after") { select(if (week) day.plusWeeks(1) else day.plusMonths(1)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Choices(listOf(false, true), { it == week }, { if (it) "Week" else "Month" }) { week = it }
                Spacer(Modifier.weight(1f))
                if (day != now.toLocalDate()) TextButton({ select(now.toLocalDate()) }) { Text("Today") }
            }
            MovedNotice(moved, library)
            val grid = @Composable { Grid(first, last, day, now.toLocalDate(), week, library, events, ::select) }
            val list = @Composable {
                if (week) generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.forEach { DayList(it, library, events[it].orEmpty(), now, true, go) }
                else DayList(day, library, events[day].orEmpty(), now, false, go)
            }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) { Box(Modifier.weight(1f)) { grid() }; Column(Modifier.weight(1f)) { list() } }
            else { grid(); list() }
        }
    }
}

/** Reads the phone's calendar again each time the screen comes back. */
@Composable
private fun phoneEvents(first: LocalDate, last: LocalDate): List<PhoneEvent> {
    val app = LocalActions.current.app
    val device by app.device.state.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    val events by produceState(emptyList<PhoneEvent>(), first, last, device.calendarOn, device.shownCalendars) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { value = app.calendar.events(first, last) }
    }
    return events
}

@Composable
private fun Grid(first: LocalDate, last: LocalDate, chosen: LocalDate, today: LocalDate, week: Boolean, library: Library, events: Map<LocalDate, List<PhoneEvent>>, onSelect: (LocalDate) -> Unit) {
    val work = library.assignments.filter { it.date in first..last }.groupBy { it.date }
    Column(Modifier.padding(top = 6.dp)) {
        Row(Modifier.clearAndSetSemantics {}) {
            DayOfWeek.entries.forEach { Text(it.name.take(1), Modifier.weight(1f), color = palette.soft, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium) }
        }
        generateSequence(first) { it.plusDays(1) }.takeWhile { it <= last }.chunked(7).forEach { days ->
            Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                days.forEach { date ->
                    val due = work[date].orEmpty()
                    val other = events[date].orEmpty().size
                    val isChosen = date == chosen
                    val color = if (isChosen) palette.onMain else if (week || date.month == chosen.month) palette.text else palette.soft
                    val label = listOfNotNull(longDate(date), plural(due.size, "thing").takeIf { due.isNotEmpty() }?.plus(" due"), plural(other, "event").takeIf { other > 0 }).joinToString(", ")
                    Column(
                        Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).background(if (isChosen) palette.main else palette.background)
                            .then(if (date == today) Modifier.border(2.dp, palette.main, RoundedCornerShape(12.dp)) else Modifier)
                            .clickable { onSelect(date) }.clearAndSetSemantics { contentDescription = label; selected = isChosen; onClick("show this day") { onSelect(date); true } },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text("${date.dayOfMonth}", color = color, style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.heightIn(min = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            due.take(MAX_DOTS).forEach { item ->
                                val dot = library.subject(item.subjectId)?.let { palette.subjects[it.color.mod(palette.subjects.size)] } ?: palette.soft
                                Spacer(Modifier.size(7.dp).clip(CircleShape).background(if (isChosen) palette.onMain else dot))
                            }
                            if (other > 0) Spacer(Modifier.size(7.dp).border(1.5.dp, color, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayList(date: LocalDate, library: Library, events: List<PhoneEvent>, now: LocalDateTime, short: Boolean, go: (String) -> Unit) {
    val work = library.assignments.filter { it.date == date }.sortedBy { it.due }
    val classes = classesOn(date, library)
    if (short && work.isEmpty() && classes.isEmpty() && events.isEmpty()) return
    Heading(longDate(date))
    if (work.isEmpty() && classes.isEmpty() && events.isEmpty()) SoftText("Nothing on this day.")
    work.forEach { WorkRow(it, library, now) { id -> go("work/$id") } }
    classes.forEach { ClassRow(it) }
    events.sortedBy { it.start?.toLocalTime() ?: LocalTime.MIN }.forEach { event ->
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(event.start?.let { timeText(it.toLocalTime()) } ?: "All day", Modifier.widthIn(min = 78.dp), style = MaterialTheme.typography.titleSmall)
            Column { Text(event.title, style = MaterialTheme.typography.bodyMedium); SoftText(event.calendar) }
        }
        HorizontalDivider(color = palette.line)
    }
}

/** Asks what to do when a due date was dragged to another time in the calendar app. */
@Composable
fun MovedNotice(moved: List<MovedEvent>, library: Library) {
    val event = moved.firstOrNull() ?: return
    val actions = LocalActions.current
    val item = event.assignment
    val time = "${shortDate(event.due.date)}${event.due.time?.let { " at ${timeText(it)}" }.orEmpty()}"
    Column {
        Notice("${item.title} was moved to $time in your calendar app.")
        FlowRow {
            TextButton({ actions.run { actions.app.store.save(item.copy(dueDate = event.due.date.toString(), dueTime = event.due.time?.toString())) } }) { Text("Use the new time") }
            TextButton({ actions.run { actions.app.calendar.putBack(item, library.subject(item.subjectId)) } }) { Text("Put it back") }
        }
    }
}
