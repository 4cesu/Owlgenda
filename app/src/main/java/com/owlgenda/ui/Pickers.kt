package com.owlgenda.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDate(start: LocalDate, clear: String? = null, onDismiss: () -> Unit, onPick: (LocalDate?) -> Unit) {
    val state = rememberDatePickerState(start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({
                onDismiss()
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            }) { Text("OK") }
        },
        dismissButton = { TextButton({ onDismiss(); if (clear != null) onPick(null) }) { Text(clear ?: "Cancel") } },
    ) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
}

/** @param clear the words for "no time", when that is allowed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickTime(title: String, start: LocalTime, clear: String? = null, onDismiss: () -> Unit, onPick: (LocalTime?) -> Unit) {
    val state = rememberTimePickerState(start.hour, start.minute, clock24)
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) }, text = { TimeInput(state) },
        confirmButton = { TextButton({ onDismiss(); onPick(LocalTime.of(state.hour, state.minute)) }) { Text("OK") } },
        dismissButton = { TextButton({ onDismiss(); if (clear != null) onPick(null) }) { Text(clear ?: "Cancel") } },
    )
}
