package com.owlgenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.owlgenda.data.Library
import com.owlgenda.logic.ClassToday
import com.owlgenda.logic.Group
import com.owlgenda.logic.busyStretch
import com.owlgenda.logic.classesOn
import com.owlgenda.logic.grouped
import com.owlgenda.logic.statsOf
import com.owlgenda.notify.Notices
import java.time.LocalDate

private const val SHOWN = 6

@Composable
fun HomeScreen(library: Library, go: (String) -> Unit) {
    val now = rememberNow()
    val today = now.toLocalDate()
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val classes = classesOn(today, library)
        val scroll = Modifier.verticalScroll(rememberScrollState())
        val edges = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 104.dp)
        when {
            // A phone on its side is too low for the owl on top, so it sits beside the list.
            maxHeight < 480.dp && maxWidth >= 480.dp -> Row(scroll.then(edges).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Header(library, today, Modifier.weight(1f).clip(PANEL), go)
                Column(Modifier.weight(1f)) { Alerts(library, today, go); DueNext(library, now, go); ClassesToday(classes) }
            }
            maxWidth >= 720.dp -> Column(scroll.widthIn(max = 1000.dp).then(edges).padding(top = 12.dp)) {
                Header(library, today, Modifier.clip(PANEL), go)
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Column(Modifier.weight(3f)) { Alerts(library, today, go); DueNext(library, now, go) }
                    Column(Modifier.weight(2f)) { ClassesToday(classes) }
                }
            }
            else -> Column(scroll, horizontalAlignment = Alignment.CenterHorizontally) {
                Header(library, today, Modifier.background(palette.header).windowInsetsPadding(WindowInsets.statusBars), go)
                Column(Modifier.widthIn(max = MAX_WIDTH).then(edges)) { Alerts(library, today, go); DueNext(library, now, go); ClassesToday(classes) }
            }
        }
    }
}

private val PANEL = RoundedCornerShape(28.dp)

@Composable
private fun Header(library: Library, today: LocalDate, modifier: Modifier, go: (String) -> Unit) = BoxWithConstraints(modifier.fillMaxWidth().background(palette.header), contentAlignment = Alignment.TopCenter) {
    val narrow = maxWidth < 380.dp
    Column(Modifier.widthIn(max = MAX_WIDTH).padding(start = 18.dp, end = 18.dp, bottom = 18.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (narrow) shortDate(today) else longDate(today), Modifier.weight(1f).semantics { heading() }, color = Color.White, style = MaterialTheme.typography.headlineSmall)
            IconAction(Icons.Stats, "Stats", Color.White) { go("stats") }
            IconAction(Icons.Settings, "Settings", Color.White) { go("settings") }
        }
        OwlCalendar(library, today) { go("day/$it") }
    }
}

@Composable
private fun Alerts(library: Library, today: LocalDate, go: (String) -> Unit) {
    val actions = LocalActions.current
    val context = LocalContext.current
    val moved by actions.app.calendar.moved.collectAsStateWithLifecycle()
    MovedNotice(moved, library)
    if (library.assignments.any { !it.isDone } && !Notices.allowed(context)) Notice("Reminders are blocked on this phone", "Fix") { go("settings") }
    busyStretch(library.assignments, library.settings, today)?.let {
        Notice("Busy days ahead: ${it.items.size} things due ${nearDate(it.start, today).withoutCapital()} and ${nearDate(it.end, today).withoutCapital()}", "See") { go("day/${it.start}") }
    }
}

/** Day names keep their capital letter. */
private fun String.withoutCapital() = if (this == "Today" || this == "Tomorrow") lowercase() else this

@Composable
private fun DueNext(library: Library, now: java.time.LocalDateTime, go: (String) -> Unit) {
    val groups = grouped(library.assignments, now)
    val open = (groups - Group.Done).values.flatten()
    if (open.isEmpty()) {
        val nothingYet = library.assignments.isEmpty()
        EmptyNote(
            if (nothingYet) "No assignments yet" else "All done",
            if (nothingYet) "Add your first one. You can type it like \"Math worksheet Friday 5pm\"." else "Nothing is waiting. Your owl is asleep.",
        )
        return
    }
    Heading("Due next")
    open.take(SHOWN).forEach { WorkRow(it, library, now) { id -> go("work/$id") } }
    val streak = statsOf(library.assignments, now).streak
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SoftText(if (streak > 1) "$streak in a row on time" else "", Modifier.weight(1f))
        if (open.size > SHOWN) TextButton({ go("assignments") }) { Text("See all ${open.size}") }
    }
}

@Composable
private fun ClassesToday(classes: List<ClassToday>) {
    if (classes.isEmpty()) return
    Heading("Classes today")
    classes.forEach { ClassRow(it) }
}

@Composable
fun ClassRow(item: ClassToday) = Column {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.widthIn(min = 78.dp)) {
            Text(timeText(item.time.start), style = MaterialTheme.typography.titleSmall)
            Text(timeText(item.time.end), color = palette.soft, style = MaterialTheme.typography.labelMedium)
        }
        Column {
            SubjectLabel(item.subject)
            val room = item.time.room.ifEmpty { item.subject.room }
            if (room.isNotEmpty()) SoftText(room)
        }
    }
    HorizontalDivider(color = palette.line)
}
