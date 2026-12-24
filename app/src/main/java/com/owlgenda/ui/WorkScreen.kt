package com.owlgenda.ui

import android.content.ActivityNotFoundException
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.owlgenda.data.Assignment
import com.owlgenda.data.Library
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun WorkScreen(id: String, library: Library, back: () -> Unit, go: (String) -> Unit) {
    val item = library.assignment(id)
    if (item == null) {
        if (library.loaded) Page { TopRow("", back); EmptyNote("This assignment is gone", "It was deleted here or on another device.") }
        return
    }
    val actions = LocalActions.current
    val now = rememberNow()
    var more by remember { mutableStateOf(false) }
    var scoring by remember { mutableStateOf(false) }
    val subject = library.subject(item.subjectId)
    val score = library.scores.find { it.assignmentId == item.id }
    Page {
        TopRow("", back) {
            IconAction(Icons.Edit, "Edit") { go("edit/${item.id}") }
            IconAction(Icons.More, "Snooze or delete") { more = true }
        }
        Text(item.title, style = MaterialTheme.typography.headlineMedium)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            subject?.let { SubjectLabel(it) }
            SoftText("${item.type.label}, ${item.priority.name.lowercase()} priority")
        }
        Text(
            if (item.isDone) "Finished ${nearDate(LocalDateTime.parse(item.doneAt).toLocalDate(), now.toLocalDate()).lowercaseFirst()}" else dueText(item, now),
            Modifier.padding(top = 14.dp), color = if (item.isDone) palette.main else palette.due, style = MaterialTheme.typography.titleMedium,
        )
        if (!item.isDone) SoftText(item.snoozedUntil?.let(LocalDateTime::parse)?.takeIf { it > now }?.let { "Snoozed until ${nearDate(it.toLocalDate(), now.toLocalDate()).lowercaseFirst()} at ${timeText(it.toLocalTime())}" }
            ?: remindersText(item.reminders ?: library.settings.reminders))
        Steps(item)
        if (item.notes.isNotBlank()) { Heading("Notes"); Text(item.notes, style = MaterialTheme.typography.bodyLarge) }
        if (item.links.isNotEmpty()) { Heading("Links"); item.links.forEach { LinkRow(it) } }
        if (item.photos.isNotEmpty()) { Heading("Photos"); PhotoStrip(item.photos.map(actions.app.photos::file)) }
        if (score != null) { Heading("Score"); SettingRow("${number(score.points)} out of ${number(score.outOf)}", onClick = { scoring = true }) }
        Button({ actions.toggleDone(item) }, Modifier.fillMaxWidth().padding(top = 26.dp).heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp)) {
            Text(if (item.isDone) "Open again" else "Mark as done")
        }
        if (subject != null && score == null && subject.categories.isNotEmpty()) {
            OutlinedButton({ scoring = true }, Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp)) { Text("Add a score") }
        }
    }
    if (more) MoreDialog(item, library, now, onDeleted = back) { more = false }
    if (scoring && subject != null) ScoreDialog(subject, score, item) { scoring = false }
}

fun String.lowercaseFirst() = if (startsWith("To") || startsWith("Yes")) replaceFirstChar(Char::lowercase) else this

@Composable
private fun Steps(item: Assignment) {
    if (item.steps.isEmpty()) return
    val actions = LocalActions.current
    Heading("Steps")
    StepsBar(item)
    item.steps.forEachIndexed { index, step ->
        val toggle = { actions.run { actions.app.store.save(item.copy(steps = item.steps.mapIndexed { i, s -> if (i == index) s.copy(done = !s.done) else s })) } }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = toggle), verticalAlignment = Alignment.CenterVertically) {
            Tick(step.done, if (step.done) "Undo ${step.text}" else "Finish ${step.text}", toggle)
            Text(step.text, Modifier.weight(1f), color = if (step.done) palette.soft else palette.text, textDecoration = if (step.done) TextDecoration.LineThrough else null)
        }
    }
}

@Composable
private fun LinkRow(link: String) {
    val open = LocalUriHandler.current
    val actions = LocalActions.current
    Text(
        link, Modifier.fillMaxWidth().clickable {
            try {
                open.openUri(link)
            } catch (_: ActivityNotFoundException) {
                actions.say("No app on this phone can open that link")
            } catch (_: IllegalArgumentException) {
                actions.say("No app on this phone can open that link")
            }
        }.padding(vertical = 13.dp), color = palette.main, textDecoration = TextDecoration.Underline,
    )
    HorizontalDivider(color = palette.line)
}

@Composable
fun PhotoStrip(files: List<File>, onRemove: ((File) -> Unit)? = null) {
    var open by remember { mutableStateOf<File?>(null) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        files.forEachIndexed { index, file ->
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Picture(file, 400)?.let { Image(it, "Photo ${index + 1}", Modifier.size(120.dp).clip(RoundedCornerShape(14.dp)).clickable { open = file }, contentScale = ContentScale.Crop) }
                    ?: SoftText("Photo is on another device", Modifier.size(120.dp).padding(8.dp))
                if (onRemove != null) IconAction(Icons.Delete, "Remove photo ${index + 1}") { onRemove(file) }
            }
        }
    }
    open?.let { file ->
        Dialog({ open = null }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Picture(file, 2048)?.let { Image(it, "Photo, tap to close", Modifier.fillMaxWidth().clickable { open = null }, contentScale = ContentScale.Fit) }
        }
    }
}

@Composable
private fun Picture(file: File, side: Int): ImageBitmap? {
    val picture by produceState<ImageBitmap?>(null, file, side) {
        value = withContext(Dispatchers.IO) {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, size)
            val sample = generateSequence(1) { it * 2 }.first { maxOf(size.outWidth, size.outHeight) / it <= side }
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }
    }
    return picture
}
