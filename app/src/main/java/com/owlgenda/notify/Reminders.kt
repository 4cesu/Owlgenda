package com.owlgenda.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.owlgenda.OwlgendaApp
import com.owlgenda.data.DeviceStore
import com.owlgenda.data.Store
import com.owlgenda.logic.busyStretch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val DONE = "com.owlgenda.DONE"
private const val SNOOZE = "com.owlgenda.SNOOZE"
private const val EXTRA_ID = "id"
private const val EXTRA_CHOICE = "choice"
private const val CATCH_UP_DAYS = 1L

/** Keeps one alarm set for the next reminder. When it rings, everything that is due gets shown. */
class Reminders(private val context: Context, private val store: Store, private val device: DeviceStore, private val now: () -> LocalDateTime = LocalDateTime::now) {
    private val lock = Mutex()

    /** Shows what is due and sets the next alarm. Safe to call at any time. */
    suspend fun refresh() = lock.withLock {
        val library = store.current()
        val time = now()
        val busyUntil = device.state.value.busyUntil?.let(LocalDate::parse)
        // After the phone was off, reminders from the last day still show.
        val since = device.state.value.remindedUntil?.let(LocalDateTime::parse)?.coerceIn(time.minusDays(CATCH_UP_DAYS), time) ?: time
        val due = momentsAfter(library, since, busyUntil).filter { it.at <= time }
        due.mapNotNull { library.assignment(it.assignmentId) }.distinct().forEach { Notices.due(context, it, library.subject(it.subjectId), time) }
        library.assignments.filter { it.isDone }.forEach { Notices.clear(context, it.id) }
        val busy = busyStretch(library.assignments, library.settings, time.toLocalDate()).takeIf { due.any { it.assignmentId == null } }
        if (busy != null) Notices.busy(context, busy)
        device.change { it.copy(remindedUntil = time.toString(), busyUntil = busy?.end?.toString() ?: it.busyUntil) }
        setAlarm(momentsAfter(library, time, busy?.end ?: busyUntil).firstOrNull()?.at)
    }

    private fun setAlarm(at: LocalDateTime?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val pending = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (at == null) return alarms.cancel(pending)
        // When the clock goes back an hour, the same time comes twice.
        val time = at.atZone(ZoneId.systemDefault()).let { if (it.toInstant() <= Instant.now()) it.withLaterOffsetAtOverlap() else it }.toInstant().toEpochMilli()
        // Without permission for exact alarms Android may deliver it a little late.
        if (Build.VERSION.SDK_INT >= 31 && !alarms.canScheduleExactAlarms()) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
        else alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
    }

    companion object {
        fun doneIntent(context: Context, id: String) = action(context, DONE, id, "")
        fun snoozeIntent(context: Context, id: String, choice: Snooze) = action(context, SNOOZE, id, choice.name)

        private fun action(context: Context, name: String, id: String, choice: String): PendingIntent {
            val intent = Intent(context, ReminderReceiver::class.java).setAction(name).putExtra(EXTRA_ID, id).putExtra(EXTRA_CHOICE, choice)
            // The data makes each button's intent different from the others.
            intent.data = android.net.Uri.parse("owlgenda:$id/$choice")
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}

/** The alarm, and the buttons on a reminder. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as OwlgendaApp
        app.inBackground(goAsync()) {
            val item = intent.getStringExtra(EXTRA_ID)?.let { id -> app.store.current().assignment(id) }
            val time = LocalDateTime.now()
            if (item != null && intent.action == DONE) app.store.save(item.copy(doneAt = time.toString(), snoozedUntil = null))
            if (item != null && intent.action == SNOOZE) {
                val choice = Snooze.entries.find { it.name == intent.getStringExtra(EXTRA_CHOICE) } ?: Snooze.Hour
                app.store.save(item.copy(snoozedUntil = snoozeTime(choice, time).toString()))
            }
            if (item != null) Notices.clear(context, item.id)
            app.afterChange()
        }
    }
}

/** Sets the alarm again after a restart, an app update, or a change of clock or time zone. */
class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as OwlgendaApp
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Notices.updated(context, app.updater.installed)
        app.inBackground(goAsync()) { app.afterChange() }
    }
}
