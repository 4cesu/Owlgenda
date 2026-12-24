package com.owlgenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.owlgenda.data.Assignment
import com.owlgenda.data.Category
import com.owlgenda.data.ClassTime
import com.owlgenda.data.Library
import com.owlgenda.data.SCORE
import com.owlgenda.data.Score
import com.owlgenda.data.Subject
import com.owlgenda.data.WorkType
import com.owlgenda.logic.Group
import com.owlgenda.logic.gradeOf
import com.owlgenda.logic.grouped
import com.owlgenda.logic.onScale
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

private fun dayText(day: Int) = DayOfWeek.of(day).name.take(3).lowercase().replaceFirstChar(Char::uppercase)

@Composable
fun SubjectsScreen(library: Library, go: (String) -> Unit) {
    val now = rememberNow()
    Page(bottom = 104) {
        TopRow("Subjects") { IconAction(Icons.Add, "Add a subject") { go("subject-edit/new") } }
        if (library.subjects.isEmpty()) EmptyNote("No subjects yet", "Add one to colour your work, see your timetable and track grades.", "Add a subject") { go("subject-edit/new") }
        library.subjects.forEach { subject ->
            val open = library.assignments.count { it.subjectId == subject.id && !it.isDone }
            val grade = gradeOf(subject, library.scores).percent
            SettingRow(subject.name, if (open == 0) "Nothing due" else "$open to do", { go("subject/${subject.id}") }) {
                if (grade != null) Text(onScale(grade, library.settings.scale) ?: percent(grade), style = MaterialTheme.typography.titleMedium)
                SubjectMark(subject, size = 22)
            }
            HorizontalDivider(color = palette.line)
        }
        if (library.subjects.any { it.classes.isNotEmpty() }) {
            Heading("Week")
            DayOfWeek.entries.forEach { day ->
                val classes = library.subjects.flatMap { s -> s.classes.filter { it.day == day.value }.map { com.owlgenda.logic.ClassToday(s, it) } }.sortedBy { it.time.start }
                if (classes.isNotEmpty()) {
                    Text(dayName(now.toLocalDate().with(day)), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                    classes.forEach { ClassRow(it) }
                }
            }
        }
        OutlinedButton({ go("import") }, Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) { Text("Import from a school calendar file") }
    }
}

@Composable
fun SubjectScreen(id: String, library: Library, back: () -> Unit, go: (String) -> Unit) {
    val subject = library.subject(id) ?: return
    val now = rememberNow()
    var scoring by remember { mutableStateOf<Score?>(null) }
    var adding by remember { mutableStateOf(false) }
    val grade = gradeOf(subject, library.scores)
    val scores = library.scores.filter { it.subjectId == id }
    Page {
        TopRow("", back) { IconAction(Icons.Edit, "Edit subject") { go("subject-edit/$id") } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SubjectMark(subject, size = 22)
            Text(subject.name, style = MaterialTheme.typography.headlineMedium)
        }
        val about = listOf(subject.teacher, subject.room).filter { it.isNotBlank() }.joinToString(", ")
        if (about.isNotEmpty()) SoftText(about, Modifier.padding(top = 4.dp))
        subject.classes.sortedWith(compareBy({ it.day }, { it.start })).forEach { SoftText("${dayText(it.day)} ${timeText(it.start)} to ${timeText(it.end)}${it.room.ifEmpty { null }?.let { r -> ", $r" }.orEmpty()}") }

        Heading("Grade")
        if (subject.categories.isEmpty()) {
            SoftText("Tell Owlgenda how this subject is graded, such as quizzes 30% and exams 70%.")
            TextButton({ go("subject-edit/$id") }) { Text("Set up grading") }
        } else {
            GradeCard(grade.percent, grade.percent?.let { onScale(it, library.settings.scale) }, grade.isPartial)
            if (!grade.weightsAddUp) Notice("The weights add up to ${number(subject.categories.sumOf { it.weight })}%, not 100%.", "Fix") { go("subject-edit/$id") }
            grade.categories.forEach { (category, percent) ->
                Row(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    Text(category.name, style = MaterialTheme.typography.bodyLarge)
                    SoftText("${number(category.weight)}%", Modifier.weight(1f).padding(start = 8.dp))
                    Text(percent?.let(::percent) ?: "No scores", style = MaterialTheme.typography.titleSmall)
                }
                LinearProgressIndicator({ ((percent ?: 0.0) / 100).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 8.dp), trackColor = palette.tint, gapSize = 0.dp, drawStopIndicator = {})
            }
            Button({ adding = true }, Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) { Text("Add a score") }
        }
        if (scores.isNotEmpty()) Heading("Scores")
        scores.forEach { score ->
            SettingRow(score.title, listOfNotNull(subject.categories.find { it.id == score.categoryId }?.name, shortDate(LocalDate.parse(score.date))).joinToString(", "), { scoring = score }) {
                Text("${number(score.points)} / ${number(score.outOf)}", style = MaterialTheme.typography.titleSmall)
            }
            HorizontalDivider(color = palette.line)
        }
        val work = (grouped(library.assignments.filter { it.subjectId == id }, now) - Group.Done).values.flatten()
        if (work.isNotEmpty()) Heading("To do")
        work.forEach { WorkRow(it, library, now) { open -> go("work/$open") } }
    }
    if (adding || scoring != null) ScoreDialog(subject, scoring, null) { adding = false; scoring = null }
}

@Composable
private fun GradeCard(percent: Double?, scale: String?, partial: Boolean) = Surface(color = palette.card, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (percent == null) return@Row SoftText("No scores yet. Add your first one below.")
        Text(scale ?: percent(percent), style = MaterialTheme.typography.displaySmall)
        Column {
            if (scale != null) Text(percent(percent), style = MaterialTheme.typography.titleMedium)
            SoftText(if (partial) "So far. Some parts have no scores yet." else "All parts have scores.")
        }
    }
}

/** Adds or changes a score. @param work the assignment it is for, if any. */
@Composable
fun ScoreDialog(subject: Subject, score: Score?, work: Assignment?, onDismiss: () -> Unit) {
    val actions = LocalActions.current
    var title by remember { mutableStateOf(score?.title ?: work?.title.orEmpty()) }
    var points by remember { mutableStateOf(score?.points?.let(::number).orEmpty()) }
    var outOf by remember { mutableStateOf(score?.outOf?.let(::number).orEmpty()) }
    // A quiz most likely belongs with the quizzes.
    val guess = subject.categories.find { c -> work != null && work.type != WorkType.Other && c.name.startsWith(work.type.label.take(4), ignoreCase = true) } ?: subject.categories.firstOrNull()
    var category by remember { mutableStateOf(subject.categories.find { it.id == score?.categoryId } ?: guess) }
    val got = points.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it.isFinite() }
    val total = outOf.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }
    val picked = category
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(if (score == null) "Add a score" else "Change score") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(title, "What was it for?") { title = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(points, "Points", Modifier.weight(1f), number = true) { points = it }
                    Field(outOf, "Out of", Modifier.weight(1f), number = true) { outOf = it }
                }
                Choices(subject.categories, { it.id == category?.id }, { it.name }) { category = it }
                if (score != null) TextButton({ onDismiss(); actions.run { actions.app.store.delete(SCORE, listOf(score.id)) } }) { Text("Delete this score", color = palette.due) }
            }
        },
        confirmButton = {
            TextButton({
                onDismiss()
                val base = score ?: Score(subjectId = subject.id, categoryId = "", title = "", points = 0.0, outOf = 1.0, date = LocalDate.now().toString(), assignmentId = work?.id)
                actions.run { actions.app.store.save(base.copy(categoryId = picked!!.id, title = title.trim().ifEmpty { picked.name }, points = got!!, outOf = total!!)) }
            }, enabled = got != null && total != null && picked != null) { Text("Save") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@kotlinx.serialization.Serializable
private data class CategoryDraft(val id: String, val name: String, val weight: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubjectEditScreen(id: String, library: Library, back: () -> Unit, gone: () -> Unit) {
    val actions = LocalActions.current
    val old = library.subject(id)
    val start = remember { old ?: Subject(name = "", color = (SUBJECT_COLORS.indices - library.subjects.map { it.color }.toSet()).firstOrNull() ?: library.subjects.size) }
    var subject by rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf(start) }
    var categories by rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf(start.categories.map { CategoryDraft(it.id, it.name, number(it.weight)) }) }
    var tried by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<CategoryDraft?>(null) }
    val taken = library.subjects.any { it.id != start.id && it.name.equals(subject.name.trim(), ignoreCase = true) }
    val total = categories.sumOf { it.weight.replace(',', '.').toDoubleOrNull() ?: 0.0 }
    val wrongWeight = categories.any { (it.weight.replace(',', '.').toDoubleOrNull() ?: -1.0) !in 0.0..1000.0 }
    Page {
        TopRow(if (old == null) "New subject" else "Edit subject", back) { if (old != null) IconAction(Icons.Delete, "Delete subject") { deleting = true } }
        Field(subject.name, "Name", error = if (!tried) null else if (subject.name.isBlank()) "Give it a name" else if (taken) "You already have this subject" else null) { subject = subject.copy(name = it) }
        Heading("Colour")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), maxItemsInEachRow = 4) {
            SUBJECT_COLORS.forEachIndexed { index, name ->
                val on = subject.color.mod(SUBJECT_COLORS.size) == index
                Box(
                    Modifier.size(52.dp).clip(CircleShape).clickable { subject = subject.copy(color = index) }.semantics { contentDescription = name; selected = on }
                        .then(if (on) Modifier.border(3.dp, palette.text, CircleShape) else Modifier).padding(8.dp).clip(CircleShape).background(palette.subjects[index]),
                )
            }
        }
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(subject.teacher, "Teacher", Modifier.weight(1f)) { subject = subject.copy(teacher = it) }
            Field(subject.room, "Room", Modifier.weight(1f)) { subject = subject.copy(room = it) }
        }
        ClassEditor(subject.classes) { subject = subject.copy(classes = it) }
        Heading("Grading")
        SoftText("What counts, and how much. The weights should add up to 100%.")
        categories.forEachIndexed { index, item ->
            fun put(new: CategoryDraft) { categories = categories.mapIndexed { i, c -> if (i == index) new else c } }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(item.name, "Name, such as Quizzes", Modifier.weight(2f)) { put(item.copy(name = it)) }
                Field(item.weight, "Weight %", Modifier.weight(1f), number = true) { put(item.copy(weight = it)) }
                IconAction(Icons.Delete, "Remove ${item.name}") { if (library.scores.any { it.categoryId == item.id }) removing = item else categories = categories - item }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ categories = categories + CategoryDraft(com.owlgenda.data.newId(), "", "") }) { Text("Add a part") }
            if (categories.isEmpty()) TextButton({
                categories = listOf("Quizzes" to "30", "Exams" to "40", "Projects" to "30").map { CategoryDraft(com.owlgenda.data.newId(), it.first, it.second) }
            }) { Text("Use an example") }
            else SoftText("Total ${number(total)}%")
        }
        if (tried && wrongWeight) Notice("Give every part a weight, such as 30.")
        Button({
            tried = true
            if (subject.name.isBlank() || taken || wrongWeight) return@Button
            val parts = categories.map { Category(it.id, it.name.trim().ifEmpty { "Other" }, it.weight.replace(',', '.').toDouble()) }
            actions.run { actions.app.store.save(subject.copy(name = subject.name.trim(), categories = parts)) }
            back()
        }, Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp)) { Text("Save subject") }
    }
    removing?.let { part ->
        val count = library.scores.count { it.categoryId == part.id }
        Confirm("Remove ${part.name}?", "It has ${plural(count, "score")}. They stay in the list, but no longer count in your grade.", "Remove", { removing = null }) { categories = categories - part }
    }
    if (deleting) Confirm("Delete ${start.name}?", "Its classes and scores are deleted too. Its assignments stay, without a subject.", "Delete", { deleting = false }) {
        actions.run { actions.app.store.deleteSubject(start.id) }
        gone()
    }
}

@Composable
private fun ClassEditor(classes: List<ClassTime>, change: (List<ClassTime>) -> Unit) {
    var picking by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    Heading("Classes")
    classes.forEachIndexed { index, item ->
        fun put(new: ClassTime) = change(classes.mapIndexed { i, c -> if (i == index) new else c })
        Surface(color = palette.card, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            Column(Modifier.padding(12.dp)) {
                Choices((1..7).toList(), { it == item.day }, ::dayText) { put(item.copy(day = it)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ picking = index to true }) { Text(timeText(item.start)) }
                    SoftText("to")
                    TextButton({ picking = index to false }) { Text(timeText(item.end)) }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { IconAction(Icons.Delete, "Remove this class") { change(classes.filterIndexed { i, _ -> i != index }) } }
                }
            }
        }
    }
    TextButton({ change(classes + (classes.lastOrNull()?.let { it.copy(day = it.day % 7 + 1) } ?: ClassTime(1, 540, 600))) }) { Text("Add a class") }
    picking?.let { (index, isStart) ->
        val item = classes[index]
        val minutes = if (isStart) item.start else item.end
        PickTime(if (isStart) "Starts at" else "Ends at", LocalTime.of(minutes / 60, minutes % 60), onDismiss = { picking = null }) { time ->
            val picked = time!!.hour * 60 + time.minute
            val length = (item.end - item.start).coerceAtLeast(1)
            // An end before the start makes no sense, so the class keeps at least a minute.
            val new = if (isStart) item.copy(start = picked, end = minOf(picked + length, 1439)) else item.copy(end = maxOf(picked, item.start + 1).coerceAtMost(1439))
            change(classes.mapIndexed { i, c -> if (i == index) new else c })
        }
    }
}
