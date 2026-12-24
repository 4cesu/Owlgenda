package com.owlgenda.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.staticCompositionLocalOf
import com.owlgenda.OwlgendaApp
import com.owlgenda.data.ASSIGNMENT
import com.owlgenda.data.Assignment
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What can be done to an assignment from any screen. Each change can be undone from the message it shows. */
class Actions(val app: OwlgendaApp, private val scope: CoroutineScope, private val messages: SnackbarHostState) {
    fun toggleDone(item: Assignment) = if (item.isDone) save("${item.title} is open again", item.copy(doneAt = null), item)
    else save("Finished ${item.title}", item.copy(doneAt = LocalDateTime.now().toString(), snoozedUntil = null), item)

    fun snooze(item: Assignment, until: LocalDateTime) =
        save("I'll remind you ${nearDate(until.toLocalDate(), LocalDateTime.now().toLocalDate()).lowercase()} at ${timeText(until.toLocalTime())}", item.copy(snoozedUntil = until.toString()), item)

    fun delete(items: List<Assignment>) {
        app.scope.launch { app.store.delete(ASSIGNMENT, items.map { it.id }) }
        offerUndo(if (items.size == 1) "Deleted ${items[0].title}" else "Deleted ${plural(items.size, "assignment")}", items)
    }

    fun say(text: String) {
        scope.launch { messages.showSnackbar(text) }
    }

    /** Saves in the app's own scope, so leaving a screen never loses a change. */
    fun run(work: suspend () -> Unit) {
        app.scope.launch { work() }
    }

    private fun save(message: String, new: Assignment, old: Assignment) {
        run { app.store.save(new) }
        offerUndo(message, listOf(old))
    }

    private fun offerUndo(message: String, old: List<Assignment>) {
        messages.currentSnackbarData?.dismiss()
        scope.launch {
            if (messages.showSnackbar(message, "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) run { app.store.save(old) }
        }
    }
}

val LocalActions = staticCompositionLocalOf<Actions> { error("No actions") }
