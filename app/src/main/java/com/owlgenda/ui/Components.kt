package com.owlgenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.owlgenda.data.Subject
import java.time.LocalDateTime
import kotlinx.coroutines.delay

private const val MINUTE_MS = 60_000L
/** Keeps half-typed forms when the phone is turned. */
inline fun <reified T> jsonSaver() = androidx.compose.runtime.saveable.Saver<T, String>({ com.owlgenda.data.AppJson.encodeToString(it) }, { com.owlgenda.data.AppJson.decodeFromString(it) })

val MAX_WIDTH = 640.dp

/** The current time, kept up to date while the screen is open. */
@Composable
fun rememberNow(): LocalDateTime {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            value = LocalDateTime.now()
        }
    }
    return now
}

@Composable
fun SoftText(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = palette.soft, style = MaterialTheme.typography.bodyMedium)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, color: Color = palette.text) =
    Text(text, modifier.padding(top = 22.dp, bottom = 8.dp).semantics { heading() }, color = color, style = MaterialTheme.typography.titleMedium)

@Composable
fun IconAction(icon: ImageVector, label: String, tint: Color = palette.text, onClick: () -> Unit) =
    IconButton(onClick) { Icon(icon, label, tint = tint) }

/** The top of a screen: a way back, the title, and what can be done here. */
@Composable
fun TopRow(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconAction(Icons.Back, "Back", onClick = onBack)
        Text(
            title, Modifier.weight(1f).padding(start = if (onBack == null) 0.dp else 4.dp).semantics { heading() },
            style = if (onBack == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
        )
        actions()
    }
}

/** A scrolling page that stays readable on wide screens. */
@Composable
fun Page(modifier: Modifier = Modifier, bottom: Int = 32, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = bottom.dp), content = content)
        }
    }
}

@Composable
fun SubjectMark(subject: Subject, modifier: Modifier = Modifier, size: Int = 10) =
    Spacer(modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(palette.subjects[subject.color.mod(palette.subjects.size)]))

@Composable
fun SubjectLabel(subject: Subject) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    SubjectMark(subject)
    Text(subject.name, color = palette.soft, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** One line of a form or settings list. */
@Composable
fun SettingRow(title: String, value: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (value != null) SoftText(value)
        }
        trailing()
    }
}

/** A message with something to do about it. */
@Composable
fun Notice(text: String, action: String? = null, onClick: () -> Unit = {}) = Surface(
    color = palette.dueTint, contentColor = palette.due, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
) {
    Row(Modifier.padding(start = 16.dp, end = 8.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.titleSmall)
        if (action != null) TextButton(onClick) { Text(action, color = palette.due) }
    }
}

/** An empty screen says what goes here and how to start. */
@Composable
fun EmptyNote(title: String, text: String, action: String? = null, onClick: () -> Unit = {}) = Column(
    Modifier.fillMaxWidth().padding(vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    OwlFace(asleep = true, size = 72)
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text(text, Modifier.widthIn(max = 320.dp), color = palette.soft, textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
    if (action != null) Button(onClick, Modifier.padding(top = 8.dp)) { Text(action) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choices(options: List<T>, selected: (T) -> Boolean, label: (T) -> String, onPick: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option -> FilterChip(selected(option), { onPick(option) }, { Text(label(option), Modifier.padding(vertical = 8.dp)) }) }
    }

@Composable
fun Field(value: String, label: String, modifier: Modifier = Modifier.fillMaxWidth(), lines: Int = 1, number: Boolean = false, error: String? = null, onChange: (String) -> Unit) =
    OutlinedTextField(
        value, onChange, modifier, label = { Text(label) }, singleLine = lines == 1, minLines = lines, shape = RoundedCornerShape(14.dp),
        isError = error != null, supportingText = error?.let { { Text(it) } },
        keyboardOptions = if (number) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
        else androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
    )

@Composable
fun Confirm(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(action) } },
    dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
)

/** A list to pick one thing from. */
@Composable
fun <T> PickDialog(title: String, options: List<T>, label: (T) -> String, onDismiss: () -> Unit, onPick: (T) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text(title) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            options.forEach { option -> SettingRow(label(option), onClick = { onDismiss(); onPick(option) }) }
        }
    },
    confirmButton = { TextButton(onDismiss) { Text("Cancel") } },
)

/** The round tick at the start of an assignment. */
@Composable
fun Tick(done: Boolean, label: String, onClick: () -> Unit) = IconButton(onClick, Modifier.semantics { contentDescription = label }) {
    Box(
        Modifier.size(26.dp).clip(CircleShape).background(if (done) palette.main else Color.Transparent).border(2.dp, if (done) palette.main else palette.soft, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (done) Icon(Icons.Check, null, Modifier.size(18.dp), tint = palette.onMain) }
}
