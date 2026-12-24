package com.owlgenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.owlgenda.data.Assignment
import com.owlgenda.data.Library
import com.owlgenda.data.Priority
import com.owlgenda.logic.Group
import com.owlgenda.logic.groupOf
import com.owlgenda.logic.thisAndLater
import com.owlgenda.notify.snoozeChoices
import com.owlgenda.notify.snoozeTime
import java.time.LocalDateTime
import kotlinx.coroutines.launch

/** One assignment in a list. Swipe right to finish, left for more. The same is in its own screen, without swiping. */
@Composable
fun WorkRow(item: Assignment, library: Library, now: LocalDateTime, onOpen: (String) -> Unit) {
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    val swipe = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        swipe, modifier = Modifier.padding(bottom = 8.dp),
        onDismiss = { side ->
            if (side == SwipeToDismissBoxValue.StartToEnd) actions.toggleDone(item) else asking = true
            scope.launch { swipe.reset() }
        },
        backgroundContent = { SwipeHint(swipe.dismissDirection, item.isDone) },
    ) {
        Surface(color = palette.card, shape = RoundedCornerShape(16.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(item.id) }.heightIn(min = 68.dp).padding(start = 4.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tick(item.isDone, if (item.isDone) "Open ${item.title} again" else "Finish ${item.title}") { actions.toggleDone(item) }
                WorkText(item, library, Modifier.weight(1f).padding(start = 4.dp, end = 10.dp))
                WhenText(item, now)
            }
        }
    }
    if (asking) MoreDialog(item, library, now) { asking = false }
}

@Composable
private fun WorkText(item: Assignment, library: Library, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
        item.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
        color = if (item.isDone) palette.soft else palette.text, textDecoration = if (item.isDone) TextDecoration.LineThrough else null,
    )
    library.subject(item.subjectId)?.let { SubjectLabel(it) }
    if (item.priority == Priority.High && !item.isDone) Text("High priority", color = palette.due, style = MaterialTheme.typography.labelMedium)
    if (item.steps.isNotEmpty() && !item.isDone) StepsBar(item)
}

@Composable
fun StepsBar(item: Assignment) {
    val done = item.steps.count { it.done }
    LinearProgressIndicator({ done.toFloat() / item.steps.size }, Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 8.dp), trackColor = palette.tint, gapSize = 0.dp, drawStopIndicator = {})
    Text("$done of ${plural(item.steps.size, "step")}", color = palette.soft, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun WhenText(item: Assignment, now: LocalDateTime) {
    val group = groupOf(item, now)
    val urgent = group == Group.Overdue || group == Group.Today
    val day = nearDate(item.date, now.toLocalDate())
    Text(
        listOfNotNull(if (group == Group.Overdue) "Late, ${day.lowercaseFirst()}" else day, item.time?.let(::timeText)).joinToString("\n"),
        color = if (urgent) palette.due else palette.soft, textAlign = TextAlign.End,
        style = if (urgent) MaterialTheme.typography.labelLarge.copy(fontSize = MaterialTheme.typography.labelMedium.fontSize) else MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun SwipeHint(side: SwipeToDismissBoxValue, done: Boolean) {
    if (side == SwipeToDismissBoxValue.Settled) return
    val finishing = side == SwipeToDismissBoxValue.StartToEnd
    Box(
        Modifier.fillMaxSize().background(if (finishing) palette.main else palette.dueTint, RoundedCornerShape(16.dp)).padding(horizontal = 20.dp),
        contentAlignment = if (finishing) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        val color = if (finishing) palette.onMain else palette.due
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (finishing) Icons.Check else Icons.Clock, null, tint = color)
            Text(if (!finishing) "Snooze or delete" else if (done) "Open again" else "Finish", color = color, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Snooze or delete. */
@Composable
fun MoreDialog(item: Assignment, library: Library, now: LocalDateTime, onDeleted: () -> Unit = {}, onDismiss: () -> Unit) {
    val actions = LocalActions.current
    var deleting by remember { mutableStateOf(false) }
    val later = thisAndLater(library.assignments, item)
    fun delete(items: List<Assignment>) {
        onDismiss()
        onDeleted()
        actions.delete(items)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (deleting) "Delete which ones?" else item.title) },
        text = {
            Column {
                if (deleting) {
                    SettingRow("Only this one", onClick = { delete(listOf(item)) })
                    SettingRow("This and later ones", plural(later.size, "assignment"), onClick = { delete(later) })
                } else {
                    if (!item.isDone) snoozeChoices(now).forEach { SettingRow("Remind me ${it.label.lowercase()}", onClick = { onDismiss(); actions.snooze(item, snoozeTime(it, now)) }) }
                    SettingRow("Delete", onClick = { if (later.size > 1) deleting = true else delete(listOf(item)) }) { Icon(Icons.Delete, null, tint = palette.due) }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
