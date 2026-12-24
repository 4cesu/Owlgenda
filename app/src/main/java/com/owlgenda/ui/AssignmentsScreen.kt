package com.owlgenda.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.owlgenda.data.Assignment
import com.owlgenda.data.Library
import com.owlgenda.data.Priority
import com.owlgenda.data.WorkType
import com.owlgenda.logic.Group
import com.owlgenda.logic.grouped

@Composable
fun AssignmentsScreen(library: Library, go: (String) -> Unit) {
    val now = rememberNow()
    var searching by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var subjectId by rememberSaveable { mutableStateOf<String?>(null) }
    var type by rememberSaveable { mutableStateOf<WorkType?>(null) }
    var priority by rememberSaveable { mutableStateOf<Priority?>(null) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    val subject = library.subject(subjectId)
    fun matches(item: Assignment) = (subject == null || item.subjectId == subject.id) && (type == null || item.type == type) &&
        (priority == null || item.priority == priority) &&
        (text.isBlank() || listOf(item.title, item.notes, library.subject(item.subjectId)?.name.orEmpty()).any { it.contains(text.trim(), ignoreCase = true) })
    val groups = grouped(library.assignments.filter(::matches), now)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = MAX_WIDTH).fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 104.dp)) {
            item {
                TopRow("Assignments") {
                    IconAction(if (searching) Icons.Close else Icons.Search, if (searching) "Close search" else "Search") { searching = !searching; text = "" }
                }
                if (searching) Field(text, "Search titles, notes and subjects") { text = it }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Filter("Subject", subject, library.subjects, { it.name }) { subjectId = it?.id }
                    Filter("Type", type, WorkType.entries, { it.label }) { type = it }
                    Filter("Priority", priority, Priority.entries.reversed(), { it.name }) { priority = it }
                }
            }
            if (groups.keys.all { it == Group.Done }) item {
                val filtered = library.assignments.isNotEmpty() && groups.isEmpty()
                EmptyNote(if (filtered) "Nothing matches" else "Nothing to do", if (filtered) "Try another word or filter." else "Tap Add to write down what's due.")
            }
            groups.forEach { (group, list) ->
                if (group == Group.Done) item {
                    FilterChip(showDone, { showDone = !showDone }, { Text(if (showDone) "Hide finished" else "Show ${list.size} finished") }, Modifier.padding(top = 14.dp))
                } else item { Heading("${group.label}, ${list.size}", color = if (group == Group.Overdue) palette.due else palette.text) }
                if (group != Group.Done || showDone) items(list, key = { it.id }) { WorkRow(it, library, now) { id -> go("work/$id") } }
            }
        }
    }
}

@Composable
private fun <T> Filter(name: String, value: T?, options: List<T>, label: (T) -> String, onPick: (T?) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    FilterChip(value != null, { open = true }, { Text(value?.let(label) ?: name, Modifier.padding(vertical = 8.dp)) })
    DropdownMenu(open, { open = false }) {
        DropdownMenuItem({ Text("Any ${name.lowercase()}") }, { open = false; onPick(null) })
        options.forEach { option -> DropdownMenuItem({ Text(label(option)) }, { open = false; onPick(option) }) }
    }
}
