package com.owlgenda.ui

import android.text.format.DateUtils
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.owlgenda.cloud.GoogleSignInError
import com.owlgenda.cloud.SyncResult
import com.owlgenda.cloud.askGoogle
import com.owlgenda.cloud.forgetGoogle

/** The account part of Settings. */
@Composable
fun AccountSection() {
    val actions = LocalActions.current
    val sync = actions.app.sync
    val account by sync.account.collectAsStateWithLifecycle()
    val status by sync.status.collectAsStateWithLifecycle()
    val activity = LocalActivity.current ?: return
    /** Changes not online yet, counted when the user asks to sign out. */
    var leaving by rememberSaveable { mutableStateOf<Int?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Heading("Account")
    val mine = account
    if (mine == null) {
        SoftText("Sign in to keep your assignments, subjects, grades and settings online, so they follow you to other devices. Photos stay on this phone.")
        GoogleButton(palette.text)
        return
    }
    SettingRow(mine.email, if (status.busy) "Syncing" else syncedText(mine.syncedAt))
    status.problem?.let { Notice(it) }
    SettingRow("Sync now", onClick = { if (!status.busy) actions.run { sync.sync() } })
    SettingRow("Sign out", onClick = { if (!status.busy) actions.run { leaving = sync.unsent() } })
    SettingRow("Delete account and cloud data", "What is on this phone stays", { if (!status.busy) deleting = true })
    leaving?.let { unsent ->
        val warning = if (unsent == 0) "" else "${plural(unsent, "change")} on this phone ${if (unsent == 1) "isn't" else "aren't"} online yet and will be lost if you remove the copy here.\n\n"
        ThreeChoices(
            "Sign out?", warning + "Your work stays in your account. Do you want to keep a copy on this phone too? Choose remove if someone else will use it.",
            "Sign out, keep a copy here", "Sign out, remove it here",
        ) { remove ->
            leaving = null
            if (remove != null) actions.run { sync.signOut(remove); forgetGoogle(activity) }
        }
    }
    if (deleting) Confirm("Delete your account?", "This deletes your account and everything saved online, and can't be undone. What is on this phone stays.", "Delete account", { deleting = false }) {
        actions.run { if (sync.deleteAccount() == SyncResult.Done) forgetGoogle(activity) }
    }
}

/** Signs in with Google. Also asks what to do with work from another account. */
@Composable
fun GoogleButton(color: Color) {
    val actions = LocalActions.current
    val sync = actions.app.sync
    val activity = LocalActivity.current ?: return
    val status by sync.status.collectAsStateWithLifecycle()
    var problem by remember { mutableStateOf<String?>(null) }
    OutlinedButton(
        {
            if (!status.busy) actions.run {
                problem = null
                try {
                    askGoogle(activity)?.let { sync.signIn(it.token, it.nonce) }
                } catch (e: GoogleSignInError) {
                    problem = e.message
                }
            }
        },
        Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
    ) { Text(if (status.busy) "Signing in" else "Continue with Google") }
    (problem ?: status.problem)?.let { Notice(it) }
    if (status.choosing) ThreeChoices(
        "Whose work is this?", "The assignments on this phone were used with a different account. You can add them to this account, or remove them from this phone first. Anything that was never synced is lost if you remove it.",
        "Add them to this account", "Remove them from this phone",
    ) { remove ->
        actions.run {
            sync.choose(remove)
            if (remove == null) forgetGoogle(activity)
        }
    }
}

/** @param onChoose false for [keep], true for [remove], null for cancel. */
@Composable
private fun ThreeChoices(title: String, text: String, keep: String, remove: String, onChoose: (Boolean?) -> Unit) = AlertDialog(
    { onChoose(null) }, title = { Text(title) }, text = { Text(text) },
    confirmButton = {
        Column {
            TextButton({ onChoose(false) }) { Text(keep) }
            TextButton({ onChoose(true) }, colors = ButtonDefaults.textButtonColors(contentColor = palette.due)) { Text(remove) }
            TextButton({ onChoose(null) }) { Text("Cancel") }
        }
    },
)

private fun syncedText(time: Long?): String {
    if (time == null) return "Not synced yet"
    val now = System.currentTimeMillis()
    if (now - time < DateUtils.MINUTE_IN_MILLIS) return "Last synced just now"
    return "Last synced ${DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar(Char::lowercase)}"
}
