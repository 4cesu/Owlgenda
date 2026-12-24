package com.owlgenda.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.owlgenda.calendar.CALENDAR_PERMISSIONS
import com.owlgenda.calendar.CalendarInfo
import com.owlgenda.cloud.hasAccounts
import com.owlgenda.data.BackupError
import com.owlgenda.data.Library
import com.owlgenda.data.ReadyBackup
import com.owlgenda.data.ScaleRow
import com.owlgenda.data.Settings
import com.owlgenda.data.ThemeChoice
import com.owlgenda.logic.makeScale
import com.owlgenda.notify.Notices
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(library: Library, back: () -> Unit, go: (String) -> Unit) {
    val actions = LocalActions.current
    val app = actions.app
    val device by app.device.state.collectAsStateWithLifecycle()
    val update by app.updater.status.collectAsStateWithLifecycle()
    var licenses by remember { mutableStateOf(false) }
    fun save(settings: Settings) = actions.run { app.store.save(settings) }
    Page {
        TopRow("Settings", back)
        ReminderSettings(library.settings, ::save)
        CalendarSettings()
        Heading("School")
        TermRows(library.settings, ::save)
        SettingRow("Grading scale", if (library.settings.scale.isEmpty()) "Grades show as a percent" else library.settings.scale.sortedByDescending { it.from }.joinToString(", ") { it.label }, { go("scale") })
        SettingRow("Import a school calendar file", "Classes and due dates from an .ics file", { go("import") })
        Heading("Look")
        Choices(ThemeChoice.entries, { it == device.theme }, { it.label }) { choice -> app.device.change { it.copy(theme = choice) } }
        if (hasAccounts) AccountSection()
        BackupSettings()
        Heading("About")
        SettingRow("App updates", updateSummary(update, app.updater.installed), app.updater::checkNow)
        SettingRow("Font license", "Lexend, SIL Open Font License", { licenses = true })
    }
    if (licenses) {
        val context = LocalContext.current
        val text = remember { context.assets.open("licenses/lexend.txt").bufferedReader().use { it.readText() } }
        AlertDialog({ licenses = false }, { TextButton({ licenses = false }) { Text("Close") } }, text = {
            androidx.compose.foundation.lazy.LazyColumn { item { Text(text) } }
        })
    }
}

@Composable
private fun ReminderSettings(settings: Settings, save: (Settings) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Notices.allowed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = Notices.allowed(context) }
    val open = rememberNoticeSettings()
    Heading("Reminders")
    if (!allowed) Notice("Android is blocking Owlgenda's reminders.", "Allow", open)
    SoftText("Usually remind me")
    Choices(REMINDER_OPTIONS, { it in settings.reminders }, ::beforeText) { option ->
        save(settings.copy(reminders = if (option in settings.reminders) settings.reminders - option else settings.reminders + option))
    }
    SettingRow("Warn me about busy days", "When ${settings.busyCount} or more things are due within 2 days", { save(settings.copy(busyWarning = !settings.busyWarning)) }) {
        Switch(settings.busyWarning, { save(settings.copy(busyWarning = it)) })
    }
    if (settings.busyWarning) Choices(listOf(2, 3, 4, 5), { it == settings.busyCount }, { "$it things" }) { save(settings.copy(busyCount = it)) }
}

@Composable
private fun CalendarSettings() {
    val actions = LocalActions.current
    val app = actions.app
    val device by app.device.state.collectAsStateWithLifecycle()
    var calendars by remember { mutableStateOf<List<CalendarInfo>?>(null) }
    var refused by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(device.calendarOn) { if (device.calendarOn) calendars = app.calendar.calendars() }

    suspend fun turnOn() {
        val found = app.calendar.calendars()
        calendars = found
        app.device.change { old ->
            old.copy(calendarOn = true, calendarId = old.calendarId ?: found.singleOrNull { it.canWrite }?.id, shownCalendars = old.shownCalendars.ifEmpty { found.map { it.id }.toSet() })
        }
        // With several calendars the user picks, because one may be shared with other people.
        if (app.device.state.value.calendarId == null) picking = found.any { it.canWrite } else app.calendar.push()
    }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { answers ->
        if (answers.values.all { it }) actions.run { turnOn() } else refused = true
    }
    fun toggle(on: Boolean) {
        refused = false
        when {
            !on -> actions.run { app.calendar.removeAll { it.copy(calendarOn = false) } }
            app.calendar.permitted() -> actions.run { turnOn() }
            else -> ask.launch(CALENDAR_PERMISSIONS)
        }
    }
    Heading("Phone calendar")
    SettingRow("Connect to my calendar", "Puts due dates in your calendar app and shows your events here. Turning it off removes the due dates again.", { toggle(!device.calendarOn) }) { Switch(device.calendarOn, ::toggle) }
    if (refused) Notice("Owlgenda needs calendar permission for this. If Android doesn't ask again, allow it in Android's settings under Apps, Owlgenda, Permissions.")
    val found = calendars
    if (!device.calendarOn || found == null) return
    if (found.isEmpty()) return SoftText("This phone has no calendars yet. Open your calendar app and add an account first.")
    SettingRow("Put due dates in", found.find { it.id == device.calendarId }?.name ?: "Tap to pick a calendar", { picking = true })
    SoftText("Show events from")
    found.forEach { calendar ->
        val toggleShown = { app.device.change { it.copy(shownCalendars = if (calendar.id in it.shownCalendars) it.shownCalendars - calendar.id else it.shownCalendars + calendar.id) } }
        SettingRow(calendar.name, calendar.account.takeIf { it != calendar.name }, toggleShown) { Checkbox(calendar.id in device.shownCalendars, { toggleShown() }) }
    }
    if (picking) PickDialog("Put due dates in", found.filter { it.canWrite }, { "${it.name} (${it.account})" }, { picking = false }) { calendar ->
        actions.run {
            app.calendar.removeAll { it.copy(calendarId = calendar.id) }
            app.calendar.push()
        }
    }
}

@Composable
private fun TermRows(settings: Settings, save: (Settings) -> Unit) {
    var picking by remember { mutableStateOf("") }
    val start = settings.termStart?.let(LocalDate::parse)
    val end = settings.termEnd?.let(LocalDate::parse)
    SettingRow("Term starts", start?.let { shortDate(it) } ?: "Not set. Classes always show", { picking = "start" })
    SettingRow("Term ends", end?.let { shortDate(it) } ?: "Not set", { picking = "end" })
    when (picking) {
        "start" -> PickDate(start ?: LocalDate.now(), "Clear", { picking = "" }) { save(settings.copy(termStart = it?.toString())) }
        "end" -> PickDate(end ?: LocalDate.now(), "Clear", { picking = "" }) { save(settings.copy(termEnd = it?.toString())) }
    }
}

@Composable
private fun BackupSettings() {
    val actions = LocalActions.current
    val app = actions.app
    val context = LocalContext.current
    var ready by remember { mutableStateOf<ReadyBackup?>(null) }
    val write = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) actions.run {
            val problem = try {
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")?.let { app.backup.write(it) } ?: throw IOException() }
                null
            } catch (_: IOException) {
                "The backup couldn't be saved there. Try another place."
            }
            actions.say(problem ?: "Backup saved")
        }
    }
    val read = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
        if (uri != null) actions.run {
            try {
                ready = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.let { app.backup.read(it) } ?: throw BackupError("This file couldn't be opened.") }
            } catch (e: BackupError) {
                actions.say(e.message.orEmpty())
            } catch (_: IOException) {
                actions.say("This file couldn't be opened.")
            } catch (_: SecurityException) {
                actions.say("This file couldn't be opened.")
            }
        }
    }
    Heading("Backup")
    SettingRow("Save a backup file", "Everything in one file, photos too. Keep it somewhere safe, such as Google Drive.", { write.launch("owlgenda-${LocalDate.now()}.zip") })
    SettingRow("Restore a backup file", "Brings back what was saved in it", { read.launch(arrayOf("application/zip", "application/octet-stream")) })
    ready?.let { backup ->
        Confirm(
            "Replace everything with this backup?",
            "It has ${plural(backup.library.assignments.size, "assignment")} and ${plural(backup.library.subjects.size, "subject")}. What is in the app now will be replaced.",
            "Replace", { ready = null },
        ) { actions.run {
                val problem = try {
                    app.backup.restore(backup)
                    null
                } catch (_: IOException) {
                    "The backup couldn't be restored. Check that the phone has free space."
                }
                actions.say(problem ?: "Backup restored")
            } }
    }
}

/** The school's own grades. Each row says from which percent a grade is given. */
@Composable
fun ScaleScreen(library: Library, back: () -> Unit) {
    val actions = LocalActions.current
    var rows by rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf(library.settings.scale.sortedByDescending { it.from }.map { number(it.from) to it.label }) }
    var tried by remember { mutableStateOf(false) }
    fun fill(vararg scale: Pair<String, String>) { rows = scale.toList() }
    val read = rows.map { (from, label) -> from.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..1000.0 && label.isNotBlank() }?.let { ScaleRow(it, label.trim()) } }
    Page {
        TopRow("Grading scale", back)
        SoftText("Write your school's grades and the lowest percent for each one. Leave it empty to show grades as a percent.")
        rows.forEachIndexed { index, (from, label) ->
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(from, "From %", Modifier.weight(1f).padding(end = 8.dp), number = true) { text -> rows = rows.mapIndexed { i, r -> if (i == index) text to r.second else r } }
                Field(label, "Grade", Modifier.weight(1f)) { text -> rows = rows.mapIndexed { i, r -> if (i == index) r.first to text else r } }
                IconAction(Icons.Delete, "Remove $label") { rows = rows.filterIndexed { i, _ -> i != index } }
            }
        }
        Row(Modifier.padding(top = 6.dp)) {
            TextButton({ rows = rows + ("" to "") }) { Text("Add a grade") }
            if (rows.isNotEmpty()) TextButton({ rows = emptyList(); tried = false }) { Text("Start over") }
        }
        if (rows.isEmpty()) {
            ScaleMaker { made -> rows = made.map { number(it.from) to it.label } }
            Heading("Or use letters")
            SettingRow("A to F", "90, 80, 70 and 60 percent", { fill("90" to "A", "80" to "B", "70" to "C", "60" to "D", "0" to "F") })
        } else SoftText("Schools differ, so check these percents with yours.")
        if (tried && read.any { it == null }) Notice("Every row needs a percent and a grade.")
        Button({
            tried = true
            if (read.any { it == null }) return@Button
            actions.run { actions.app.store.save(library.settings.copy(scale = read.filterNotNull())) }
            back()
        }, Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp)) { Text("Save scale") }
    }
}

/** Fills in the table from a few numbers, so nobody has to type twenty rows. */
@Composable
private fun ScaleMaker(onMade: (List<ScaleRow>) -> Unit) {
    var best by rememberSaveable { mutableStateOf("5.0") }
    var passing by rememberSaveable { mutableStateOf("3.0") }
    var percent by rememberSaveable { mutableStateOf("60") }
    var failing by rememberSaveable { mutableStateOf("") }
    var step by rememberSaveable { mutableStateOf(0.1) }
    var wrong by remember { mutableStateOf(false) }
    fun String.read() = replace(',', '.').toDoubleOrNull()
    Heading("Make my school's scale")
    Choices(listOf("5.0" to "3.0", "1.0" to "3.0", "4.0" to "1.0"), { it.first == best && it.second == passing }, { "${it.first} is the best" }) { best = it.first; passing = it.second }
    Row(Modifier.padding(top = 8.dp)) {
        Field(best, "Best grade", Modifier.weight(1f).padding(end = 8.dp), number = true) { best = it }
        Field(passing, "Lowest passing", Modifier.weight(1f), number = true) { passing = it }
    }
    Row(Modifier.padding(top = 8.dp)) {
        Field(percent, "Passing percent", Modifier.weight(1f).padding(end = 8.dp), number = true) { percent = it }
        Field(failing, "Failing grade", Modifier.weight(1f)) { failing = it }
    }
    SoftText("Grades go in steps of", Modifier.padding(top = 10.dp))
    Choices(listOf(0.1, 0.25, 0.5, 1.0), { it == step }, ::number) { step = it }
    if (wrong) Notice("Those numbers don't fit together. Check the grades and the passing percent.")
    Button({
        val made = best.read()?.let { b -> passing.read()?.let { p -> percent.read()?.let { makeScale(b, p, it, step, failing) } } }
        wrong = made == null
        made?.let(onMade)
    }, Modifier.padding(top = 10.dp).heightIn(min = 48.dp)) { Text("Fill in the table") }
}
