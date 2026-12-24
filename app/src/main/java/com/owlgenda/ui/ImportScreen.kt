package com.owlgenda.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.owlgenda.data.Library
import com.owlgenda.data.Store
import com.owlgenda.data.Subject
import com.owlgenda.importer.Found
import com.owlgenda.importer.ImportError
import com.owlgenda.importer.readIcs
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ImportScreen(library: Library, back: () -> Unit) {
    val actions = LocalActions.current
    val context = LocalContext.current
    var found by remember { mutableStateOf<Found?>(null) }
    var skipped by remember { mutableStateOf(emptySet<Any>()) }
    val pick = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
        if (uri != null) actions.run {
            try {
                val read = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { readIcs(it, library) } ?: throw IOException() }
                // Old due dates are there to pick, but not ticked.
                val today = java.time.LocalDate.now()
                skipped = read.work.filter { it.date < today }.toSet()
                found = read
            } catch (e: ImportError) {
                actions.say(e.message.orEmpty())
            } catch (_: IOException) {
                actions.say("This file couldn't be opened.")
            } catch (_: SecurityException) {
                actions.say("This file couldn't be opened.")
            }
        }
    }
    Page {
        TopRow("Import a calendar file", back)
        SoftText("Many school sites can export your schedule as an .ics file. Weekly events become classes, and the rest become due dates. You choose what to keep.")
        Button({ pick.launch(arrayOf("text/calendar", "application/octet-stream", "text/plain", "*/*")) }, Modifier.fillMaxWidth().padding(top = 18.dp).heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp)) {
            Text(if (found == null) "Choose a file" else "Choose another file")
        }
        val all = found ?: return@Page
        if (all.classes.isEmpty() && all.work.isEmpty()) return@Page EmptyNote("Nothing new", "Everything in this file is already in Owlgenda, or the file has no events.")
        fun toggle(item: Any) { skipped = if (item in skipped) skipped - item else skipped + item }
        if (all.classes.isNotEmpty()) Heading("Classes")
        all.classes.forEach { item ->
            SettingRow(item.name, "${dayName(java.time.LocalDate.now().with(item.time.dayOfWeek))} ${timeText(item.time.start)} to ${timeText(item.time.end)}", { toggle(item) }) { Checkbox(item !in skipped, { toggle(item) }) }
        }
        if (all.work.isNotEmpty()) Heading("Due dates")
        all.work.forEach { item ->
            SettingRow(item.title, shortDate(item.date) + item.time?.let { ", ${timeText(it)}" }.orEmpty(), { toggle(item) }) { Checkbox(item !in skipped, { toggle(item) }) }
        }
        val kept = Found(all.classes.filter { it !in skipped }, all.work.filter { it !in skipped })
        val count = kept.classes.size + kept.work.size
        Button({
            actions.run { saveFound(kept, library, actions.app.store) }
            actions.say("Imported ${plural(count, "item")}")
            back()
        }, Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 54.dp), enabled = count > 0, shape = RoundedCornerShape(16.dp)) { Text("Import ${plural(count, "item")}") }
    }
}

/** Adds classes to the subject with the same name, or makes a new one. */
internal suspend fun saveFound(found: Found, library: Library, store: Store) {
    found.classes.groupBy { it.name.lowercase() }.values.forEachIndexed { index, classes ->
        val subject = library.subjects.find { it.name.equals(classes[0].name, ignoreCase = true) } ?: Subject(name = classes[0].name, color = library.subjects.size + index)
        store.save(subject.copy(classes = (subject.classes + classes.map { it.time }).distinct()))
    }
    store.save(found.work)
}
