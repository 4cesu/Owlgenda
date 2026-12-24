package com.owlgenda.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.owlgenda.Request
import com.owlgenda.data.AppJson
import com.owlgenda.data.Assignment
import com.owlgenda.data.Library
import com.owlgenda.data.Priority
import com.owlgenda.data.Step
import com.owlgenda.data.WorkType
import com.owlgenda.data.newId
import com.owlgenda.logic.Repeat
import com.owlgenda.logic.applyEdit
import com.owlgenda.logic.readQuickAdd
import com.owlgenda.logic.repeated
import com.owlgenda.logic.thisAndLater
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

private val URL = Regex("https?://\\S+")
private const val TITLE_LENGTH = 120
val REMINDER_OPTIONS = listOf(0, 60, 120, 1440, 2880, 10080)

/** The form's content. @param date empty until one is typed or picked. @param own fields the user set by hand, which typing no longer changes. */
@Serializable
private data class Draft(
    val quick: String = "", val title: String = "", val subjectId: String? = null, val date: String = "", val time: String? = null,
    val type: WorkType = WorkType.Homework, val priority: Priority = Priority.Medium, val steps: List<Step> = emptyList(), val notes: String = "",
    val links: List<String> = emptyList(), val photos: List<String> = emptyList(), val reminders: List<Int>? = null,
    val repeatDays: Set<Int> = emptySet(), val everyWeeks: Int = 1, val until: String? = null, val own: Set<String> = emptySet(),
) {
    fun understand(text: String, library: Library, now: LocalDateTime): Draft {
        val read = readQuickAdd(text, library.subjects, now)
        return copy(
            quick = text,
            title = if ("title" in own) title else read.title,
            subjectId = if ("subject" in own) subjectId else read.subjectId,
            date = if ("date" in own) date else read.date?.toString().orEmpty(),
            time = if ("time" in own) time else read.time?.toString(),
            type = if ("type" in own) type else read.type ?: WorkType.Homework,
        )
    }

    fun result(base: Assignment?) = (base ?: Assignment(title = title, dueDate = date)).copy(
        title = title.trim(), subjectId = subjectId, dueDate = date, dueTime = time, type = type, priority = priority,
        steps = steps.filter { it.text.isNotBlank() }, notes = notes.trim(), links = links, photos = photos, reminders = reminders,
        snoozedUntil = base?.snoozedUntil?.takeIf { base.dueDate == date && base.dueTime == time },
    )
}

private val DraftSaver = Saver<Draft, String>({ AppJson.encodeToString(it) }, { AppJson.decodeFromString(it) })

private fun draftOf(item: Assignment) = Draft(
    title = item.title, subjectId = item.subjectId, date = item.dueDate, time = item.dueTime, type = item.type, priority = item.priority,
    steps = item.steps, notes = item.notes, links = item.links, photos = item.photos, reminders = item.reminders, own = setOf("all"),
)

/** Shared text becomes a title, its web addresses become links, and the rest becomes notes. */
private fun draftOf(shared: Request.New, library: Library, now: LocalDateTime): Draft {
    val links = URL.findAll(shared.text).map { it.value }.distinct().toList()
    val words = shared.text.replace(URL, "").trim()
    val first = words.lineSequence().firstOrNull().orEmpty().take(TITLE_LENGTH)
    return Draft(links = links, notes = if (words.length > first.length) words else "").understand(first, library, now)
}

@Composable
fun EditScreen(existing: Assignment?, shared: Request.New?, startDate: String?, library: Library, back: () -> Unit) {
    val actions = LocalActions.current
    val now = rememberNow()
    val first = remember { existing?.let(::draftOf) ?: draftOf(shared ?: Request.New(), library, now).let { if (startDate != null) it.copy(date = startDate, own = it.own + "date") else it } }
    var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(first) }
    var tried by rememberSaveable { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var photoTaken by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun addPhoto(uri: Uri) = scope.launch {
        val name = actions.app.photos.add(uri)
        if (name == null) actions.say("That picture couldn't be read") else draft = draft.copy(photos = draft.photos + name)
    }
    LaunchedEffect(Unit) {
        if (!photoTaken) shared?.photo?.let { photoTaken = true; addPhoto(it) }
    }
    val leave = { if (draft != first) leaving = true else back() }
    BackHandler(draft != first) { leaving = true }

    fun save(all: Boolean) {
        val new = draft.result(existing)
        val repeat = draft.until?.takeIf { draft.repeatDays.isNotEmpty() }?.let { Repeat(draft.repeatDays.map(DayOfWeek::of).toSet(), draft.everyWeeks, LocalDate.parse(it)) }
        val items = when {
            existing != null && all -> thisAndLater(library.assignments, existing).map { applyEdit(existing, new, it) }
            existing == null && repeat != null -> repeated(new, repeat)
            else -> listOf(new)
        }
        actions.run { actions.app.store.save(items) }
        if (existing == null) actions.say(if (items.size == 1) "Saved. ${dueText(new, now)}" else "Saved ${items.size} assignments")
        back()
    }
    val repeatEndsEarly = draft.repeatDays.isNotEmpty() && draft.until.orEmpty().let { it.isNotEmpty() && it < draft.date }
    fun trySave() {
        tried = true
        if (draft.title.isBlank() || draft.date.isEmpty() || repeatEndsEarly) return
        if (existing != null && thisAndLater(library.assignments, existing).size > 1) choosing = true else save(false)
    }

    Page {
        TopRow(if (existing == null) "New assignment" else "Edit assignment", leave)
        if (existing == null) {
            SoftText("Type it the way you would say it", Modifier.padding(bottom = 4.dp))
            Field(draft.quick, "Such as: Math worksheet Friday 5pm") { draft = draft.understand(it, library, now) }
            Heading("What I understood")
        }
        Field(draft.title, "Title", error = if (tried && draft.title.isBlank()) "Give it a title" else null) { draft = draft.copy(title = it, own = draft.own + "title") }
        SubjectAndDate(draft, library, now, tried) { draft = it }
        Heading("Type")
        Choices(WorkType.entries, { it == draft.type }, { it.label }) { draft = draft.copy(type = it, own = draft.own + "type") }
        Heading("Priority")
        Choices(Priority.entries, { it == draft.priority }, { it.name }) { draft = draft.copy(priority = it) }
        StepsEditor(draft.steps) { draft = draft.copy(steps = it) }
        Heading("Notes")
        Field(draft.notes, "Notes", lines = 3) { draft = draft.copy(notes = it.take(MAX_NOTES)) }
        LinksEditor(draft.links) { draft = draft.copy(links = it) }
        PhotosEditor(draft.photos, { draft = draft.copy(photos = draft.photos - it) }, ::addPhoto)
        if (existing == null) RepeatEditor(draft) { draft = it }
        if (tried && draft.date.isEmpty()) Notice("Pick a due date first")
        if (tried && repeatEndsEarly) Notice("The repeat ends before the due date. Pick a later date under Until.")
        Button(::trySave, Modifier.fillMaxWidth().padding(top = 26.dp).heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp)) { Text(if (existing == null) "Save assignment" else "Save changes") }
    }
    if (leaving) Confirm("Leave without saving?", "What you typed here will be lost.", "Leave", { leaving = false }, back)
    if (choosing) PickDialog("Change which ones?", listOf(false, true), { if (it) "This and later ones" else "Only this one" }, { choosing = false }, ::save)
}

@Composable
private fun SubjectAndDate(draft: Draft, library: Library, now: LocalDateTime, tried: Boolean, change: (Draft) -> Unit) {
    var picking by remember { mutableStateOf("") }
    val date = draft.date.takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
    val reminders = draft.reminders ?: library.settings.reminders
    val subject = library.subject(draft.subjectId)
    if (library.subjects.isNotEmpty()) SettingRow("Subject", subject?.name ?: "None", { picking = "subject" }) { subject?.let { SubjectMark(it, size = 18) } }
    HorizontalDivider(color = palette.line)
    SettingRow("Due date", date?.let { "${nearDate(it, now.toLocalDate())}${if (it < now.toLocalDate()) ", already passed" else ""}" } ?: if (tried) "Needed. Tap to pick one" else "Tap to pick one", { picking = "date" })
    HorizontalDivider(color = palette.line)
    SettingRow("Time", draft.time?.let { timeText(LocalTime.parse(it)) } ?: "Any time that day", { picking = "time" })
    HorizontalDivider(color = palette.line)
    SettingRow("Remind me", remindersText(reminders), { picking = "remind" })
    if (picking == "remind") {
        Choices(REMINDER_OPTIONS, { it in reminders }, ::beforeText) { change(draft.copy(reminders = if (it in reminders) reminders - it else reminders + it)) }
    }
    when (picking) {
        "subject" -> PickDialog("Subject", library.subjects + null, { it?.name ?: "None" }, { picking = "" }) { change(draft.copy(subjectId = it?.id, own = draft.own + "subject")) }
        "date" -> PickDate(date ?: now.toLocalDate(), onDismiss = { picking = "" }) { change(draft.copy(date = it.toString(), own = draft.own + "date")) }
        "time" -> PickTime("Due at", draft.time?.let(LocalTime::parse) ?: LocalTime.of(17, 0), "Any time", { picking = "" }) { change(draft.copy(time = it?.toString(), own = draft.own + "time")) }
    }
}

@Composable
private fun StepsEditor(steps: List<Step>, change: (List<Step>) -> Unit) {
    if (steps.isNotEmpty()) Heading("Steps")
    steps.forEachIndexed { index, step ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(step.text, "Step ${index + 1}", Modifier.weight(1f)) { text -> change(steps.mapIndexed { i, s -> if (i == index) s.copy(text = text) else s }) }
            IconAction(Icons.Delete, "Remove step ${index + 1}") { change(steps.filterIndexed { i, _ -> i != index }) }
        }
    }
    TextButton({ change(steps + Step("")) }, Modifier.padding(top = 10.dp).heightIn(min = 48.dp)) { Text("Add a step") }
}

@Composable
private fun LinksEditor(links: List<String>, change: (List<String>) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 8.dp)) {
        links.forEach { link -> SettingRow(link) { IconAction(Icons.Delete, "Remove link") { change(links - link) } } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(text, "Add a link", Modifier.weight(1f), error = if (wrong) "That isn't a web address" else null) { text = it; wrong = false }
            TextButton({
                val link = text.trim().let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }
                if (Regex("https?://[^\\s/]+\\.\\S+").matches(link)) { change((links + link).distinct()); text = "" } else wrong = true
            }, enabled = text.isNotBlank()) { Text("Add") }
        }
    }
}

@Composable
private fun PhotosEditor(photos: List<String>, onRemove: (String) -> Unit, onAdd: (Uri) -> Unit) {
    val actions = LocalActions.current
    val context = LocalContext.current
    val store = actions.app.photos
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(onAdd) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { taken -> if (taken) onAdd(Uri.fromFile(store.cameraFile())) }
    Heading("Photos")
    if (photos.isNotEmpty()) PhotoStrip(photos.map(store::file)) { onRemove(it.name) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({
            try {
                camera.launch(FileProvider.getUriForFile(context, "com.owlgenda.files", store.cameraFile()))
            } catch (_: ActivityNotFoundException) {
                actions.say("This phone has no camera app")
            }
        }, Modifier.heightIn(min = 48.dp)) { Text("Take a photo") }
        OutlinedButton({ pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, Modifier.heightIn(min = 48.dp)) { Text("Pick a photo") }
    }
}

@Composable
private fun RepeatEditor(draft: Draft, change: (Draft) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val until = draft.until?.let(LocalDate::parse)
    val start = draft.date.takeIf { it.isNotEmpty() }?.let(LocalDate::parse) ?: LocalDate.now()
    Heading("Repeat")
    Choices(DayOfWeek.entries, { it.value in draft.repeatDays }, { it.name.take(3).lowercase().replaceFirstChar(Char::uppercase) }) { day ->
        val days = if (day.value in draft.repeatDays) draft.repeatDays - day.value else draft.repeatDays + day.value
        change(draft.copy(repeatDays = days, until = draft.until ?: start.plusMonths(3).toString()))
    }
    if (draft.repeatDays.isEmpty()) return SoftText("Pick the days it comes back, such as every Friday for a weekly quiz.")
    Choices(listOf(1, 2, 3, 4), { it == draft.everyWeeks }, { if (it == 1) "Every week" else "Every $it weeks" }) { change(draft.copy(everyWeeks = it)) }
    SettingRow("Until", until?.let { shortDate(it) }, { picking = true })
    if (picking) PickDate(until ?: start, onDismiss = { picking = false }) { change(draft.copy(until = it.toString())) }
}

private const val MAX_NOTES = 20_000
