package com.owlgenda

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.CalendarContract
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.owlgenda.calendar.PhoneCalendar
import com.owlgenda.data.*
import com.owlgenda.notify.Reminders
import com.owlgenda.logic.readQuickAdd
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Just enough of Android's calendar to write events and read them back. */
class FakeCalendar : ContentProvider() {
    val db: SQLiteDatabase = SQLiteDatabase.create(null).apply {
        execSQL("CREATE TABLE events (_id INTEGER PRIMARY KEY, calendar_id INTEGER, title, description, dtstart INTEGER, dtend INTEGER, allDay INTEGER, eventTimezone, availability, deleted INTEGER DEFAULT 0)")
    }
    private fun only(uri: Uri) = uri.lastPathSegment?.toLongOrNull()?.let { "_id = $it" }
    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, sort: String?): Cursor = db.query("events", columns, only(uri) ?: where, args, null, null, sort)
    override fun insert(uri: Uri, values: ContentValues?): Uri = ContentUris.withAppendedId(uri, db.insert("events", null, values))
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = db.update("events", values, only(uri), null)
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = db.delete("events", only(uri), null)
    fun list(column: String) = db.query("events", arrayOf(column), null, null, null, null, "_id").use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhoneTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val db = Room.inMemoryDatabaseBuilder(context, ItemDb::class.java).allowMainThreadQueries().build()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val store = Store(db, scope)
    private val device = DeviceStore(context)
    private val phone = Robolectric.buildContentProvider(FakeCalendar::class.java).create(CalendarContract.AUTHORITY).get()
    private val calendar = PhoneCalendar(context, db.dao(), device, store::current)
    private val zone = TimeZone.getDefault()
    private val day = LocalDate.now().plusDays(3)
    private val work = Assignment(id = newId(), title = "Essay", dueDate = "$day", dueTime = "17:00")

    @Before fun start() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Manila"))
        shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, Manifest.permission.POST_NOTIFICATIONS)
        device.change { it.copy(calendarOn = true, calendarId = 1) }
    }

    @After fun stop() { TimeZone.setDefault(zone); scope.cancel(); db.close() }

    @Test fun `adds, renames and removes its own event`() = runBlocking {
        store.save(work); calendar.push(); calendar.push()
        assertEquals("one event, however often it runs", listOf("Essay"), phone.list("title"))
        store.save(work.copy(title = "Poem")); calendar.push()
        assertEquals(listOf("Poem"), phone.list("title"))
        store.delete(ASSIGNMENT, listOf(work.id)); calendar.push()
        assertTrue(phone.list("title").isEmpty())
    }

    @Test fun `travelling isn't mistaken for a moved event`() = runBlocking {
        store.save(work); calendar.push()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        calendar.push()
        assertTrue(calendar.moved.value.isEmpty())
        assertEquals("the event now says 17:00 in the new place", listOf("Asia/Tokyo"), phone.list("eventTimezone"))
        calendar.push()
        assertTrue(calendar.moved.value.isEmpty())
    }

    @Test fun `a moved event asks, and can be put back`() = runBlocking {
        store.save(work); calendar.push()
        val end = phone.list("dtend").single()
        phone.db.execSQL("UPDATE events SET dtstart = dtstart + 3600000, dtend = dtend + 3600000")
        calendar.push()
        assertEquals("18:00", calendar.moved.value.single().due.time.toString())
        calendar.putBack(work, null)
        assertEquals(listOf(end), phone.list("dtend"))
        assertTrue(calendar.moved.value.isEmpty())
    }

    @Test fun `never touches somebody else's event`() = runBlocking {
        store.save(work); calendar.push()
        phone.db.execSQL("UPDATE events SET title = 'Dentist', description = 'Mine'")
        store.save(work.copy(title = "Poem")); calendar.push()
        calendar.putBack(work, null)
        calendar.removeAll { it.copy(calendarOn = false) }
        assertEquals(listOf("Dentist"), phone.list("title"))
        assertFalse(device.state.value.calendarOn)
    }

    @Test fun `another phone's event is used instead of a second one`() = runBlocking {
        store.save(work); calendar.push()
        db.dao().removeLink(work.id)
        calendar.push()
        assertEquals(1, phone.list("title").size)
    }

    @Test fun `a reminder shows once, and the next alarm is set`() = runBlocking {
        var now = LocalDateTime.now().withNano(0)
        val reminders = Reminders(context, store, device) { now }
        store.save(work.copy(reminders = listOf(60)))
        reminders.refresh()
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        assertNotNull(alarms.nextScheduledAlarm)
        val notices = context.getSystemService(NotificationManager::class.java)
        assertEquals(0, notices.activeNotifications.size)
        now = day.atTime(16, 0)
        reminders.refresh()
        assertEquals(1, notices.activeNotifications.size)
        notices.cancelAll()
        now = now.plusMinutes(1)
        reminders.refresh()
        assertEquals("not shown twice", 0, notices.activeNotifications.size)
        store.save(work.copy(doneAt = "$now"))
        reminders.refresh()
        assertNull(alarms.nextScheduledAlarm)
    }

    @Test fun `quick add takes the last weekday`() {
        val read = readQuickAdd("SAT prep Friday", emptyList(), LocalDateTime.of(2027, 1, 11, 9, 0))
        assertEquals("2027-01-15" to "SAT prep", "${read.date}" to read.title)
    }
}
