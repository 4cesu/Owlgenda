package com.owlgenda.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.owlgenda.MainActivity
import com.owlgenda.R
import com.owlgenda.data.Assignment
import com.owlgenda.data.Subject
import com.owlgenda.logic.Busy
import com.owlgenda.ui.dayName
import com.owlgenda.ui.dueText
import com.owlgenda.update.AppRelease
import java.time.LocalDateTime

/** Every notification the app can show. Without permission they are simply skipped. */
object Notices {
    private const val DUE = "due"
    private const val BUSY = "busy"
    private const val UPDATE = "update"
    private const val ID = 1

    /** Whether reminders can be seen: permission given and the reminder channel not switched off. */
    fun allowed(context: Context): Boolean {
        val permitted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val manager = NotificationManagerCompat.from(context)
        return permitted && manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(DUE)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun due(context: Context, item: Assignment, subject: Subject?, now: LocalDateTime) {
        val text = listOfNotNull(subject?.name, dueText(item, now)).joinToString(", ")
        show(context, DUE, "Due dates", item.id, item.title, text, item.id) {
            addAction(0, "Done", Reminders.doneIntent(context, item.id))
            snoozeChoices(now).take(2).forEach { addAction(0, it.label, Reminders.snoozeIntent(context, item.id, it)) }
            setCategory(NotificationCompat.CATEGORY_REMINDER)
        }
    }

    fun clear(context: Context, assignmentId: String) = NotificationManagerCompat.from(context).cancel(assignmentId, ID)

    fun clearAll(context: Context) = NotificationManagerCompat.from(context).cancelAll()

    fun busy(context: Context, busy: Busy) = show(
        context, BUSY, "Busy days", BUSY, "${busy.items.size} things due ${dayName(busy.start)} and ${dayName(busy.end)}",
        busy.items.joinToString("\n") { it.title },
    )

    fun updateReady(context: Context, release: AppRelease) =
        show(context, UPDATE, "App updates", UPDATE, "Owlgenda ${release.version} is here", release.notes.ifEmpty { "Tap to update." }, quiet = true)

    fun updated(context: Context, version: String) =
        show(context, UPDATE, "App updates", UPDATE, "Owlgenda is updated", "You now have version $version. Tap to open it.", quiet = true)

    /** Once the app is open, it shows updates itself. */
    fun clearUpdate(context: Context) = NotificationManagerCompat.from(context).cancel(UPDATE, ID)

    private fun show(
        context: Context, channel: String, channelName: String, tag: String, title: String, text: String,
        assignmentId: String? = null, quiet: Boolean = false, more: NotificationCompat.Builder.() -> Unit = {},
    ) {
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(NotificationChannel(channel, channelName, if (quiet) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_HIGH))
        val notice = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(PendingIntent.getActivity(context, 0, MainActivity.intent(context, assignmentId), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .apply(more)
            .build()
        try {
            manager.notify(tag, ID, notice)
        } catch (_: SecurityException) {
            // Without permission nothing is shown. Settings tells the user how to fix it.
        }
    }
}
