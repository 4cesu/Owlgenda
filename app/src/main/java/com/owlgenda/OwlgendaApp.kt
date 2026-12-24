package com.owlgenda

import android.app.Application
import android.content.BroadcastReceiver
import android.text.format.DateFormat
import androidx.glance.appwidget.updateAll
import androidx.room.Room
import com.owlgenda.calendar.PhoneCalendar
import com.owlgenda.cloud.AccountStore
import com.owlgenda.cloud.CloudApi
import com.owlgenda.cloud.KeystoreBox
import com.owlgenda.cloud.Sync
import com.owlgenda.data.Backup
import com.owlgenda.data.DeviceStore
import com.owlgenda.data.ItemDb
import com.owlgenda.data.Photos
import com.owlgenda.data.Store
import com.owlgenda.notify.Notices
import com.owlgenda.notify.Reminders
import com.owlgenda.ui.clock24
import com.owlgenda.update.Updater
import com.owlgenda.widget.DueWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

private const val SETTLE_MS = 400L

/** Holds the parts every screen and background task shares. */
class OwlgendaApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db by lazy { Room.databaseBuilder(this, ItemDb::class.java, "owlgenda.db").build() }
    val device by lazy { DeviceStore(this) }
    val store by lazy { Store(db, scope) }
    val photos by lazy { Photos(this) }
    val backup by lazy { Backup(store, db.dao(), photos.folder, cacheDir) }
    val reminders by lazy { Reminders(this, store, device) }
    val calendar by lazy { PhoneCalendar(this, db.dao(), device, store::current) }
    val sync by lazy { Sync(db, AccountStore(this, KeystoreBox()), CloudApi(), ::cleanUp) }
    val updater by lazy { Updater(this, device) }

    override fun onCreate() {
        super.onCreate()
        clock24 = DateFormat.is24HourFormat(this)
        @OptIn(FlowPreview::class)
        scope.launch { store.library.filter { it.loaded }.debounce(SETTLE_MS).collect { afterChange() } }
    }

    /** Brings reminders, the phone's calendar and the widget up to date with what is saved. */
    suspend fun afterChange() {
        reminders.refresh()
        calendar.push()
        DueWidget().updateAll(this)
    }

    /** Takes the last person's work out of the rest of the phone. The calendar is off until somebody picks one again. */
    private suspend fun cleanUp() {
        calendar.removeAll { it.copy(calendarOn = false, calendarId = null, shownCalendars = emptySet()) }
        photos.clear()
        Notices.clearAll(this)
        afterChange()
    }

    /** Runs work for a receiver, which Android would otherwise stop as soon as it returns. */
    fun inBackground(pending: BroadcastReceiver.PendingResult, work: suspend () -> Unit) {
        scope.launch {
            try {
                work()
            } finally {
                pending.finish()
            }
        }
    }
}
