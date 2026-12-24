package com.owlgenda.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import androidx.core.content.ContextCompat
import com.owlgenda.data.Assignment
import com.owlgenda.data.Device
import com.owlgenda.data.DeviceStore
import com.owlgenda.data.EventLink
import com.owlgenda.data.ItemDao
import com.owlgenda.data.Library
import com.owlgenda.data.Subject
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

val CALENDAR_PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
private const val MARK = "owlgenda:"
private const val EVENT_MINUTES = 30L

data class CalendarInfo(val id: Long, val name: String, val account: String, val canWrite: Boolean)

/** @param start null for an all-day event. */
data class PhoneEvent(val title: String, val date: LocalDate, val start: LocalDateTime?, val calendar: String)

data class MovedEvent(val assignment: Assignment, val due: EventDue)

/** Reads the phone's calendars and keeps the due dates in one of them up to date. Only touches events it made. */
class PhoneCalendar(private val context: Context, private val dao: ItemDao, private val device: DeviceStore, private val current: suspend () -> Library) {
    private val resolver get() = context.contentResolver
    private val lock = Mutex()
    private val _moved = MutableStateFlow<List<MovedEvent>>(emptyList())

    /** Due dates the user changed in their calendar app. */
    val moved: StateFlow<List<MovedEvent>> = _moved.asStateFlow()

    fun permitted() = CALENDAR_PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    suspend fun calendars(): List<CalendarInfo> = query(emptyList()) {
        resolver.query(
            Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_ACCESS_LEVEL), null, null, Calendars.CALENDAR_DISPLAY_NAME,
        ).rows { CalendarInfo(getLong(0), getString(1).orEmpty(), getString(2).orEmpty(), getInt(3) >= Calendars.CAL_ACCESS_CONTRIBUTOR) }
    }

    /** Events in the ticked calendars, without the ones Owlgenda made. */
    suspend fun events(from: LocalDate, to: LocalDate): List<PhoneEvent> = query(emptyList()) {
        val shown = device.state.value.takeIf { it.calendarOn }?.shownCalendars.orEmpty()
        if (shown.isEmpty()) return@query emptyList()
        val zone = ZoneId.systemDefault()
        // A day extra on both sides, because all-day events are saved in UTC.
        val range = Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            ContentUris.appendId(it, to.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli())
        }.build()
        val columns = arrayOf(Instances.CALENDAR_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.DESCRIPTION, Instances.CALENDAR_DISPLAY_NAME)
        resolver.query(range, columns, null, null, Instances.BEGIN).rows {
            if (getLong(0) !in shown || getString(5).orEmpty().contains(MARK)) return@rows emptyList()
            val allDay = getInt(4) == 1
            val place = if (allDay) ZoneOffset.UTC else zone
            val begin = LocalDateTime.ofInstant(Instant.ofEpochMilli(getLong(2)), place)
            val last = LocalDateTime.ofInstant(Instant.ofEpochMilli(maxOf(getLong(2), getLong(3) - 1)), place).toLocalDate()
            generateSequence(maxOf(begin.toLocalDate(), from)) { it.plusDays(1) }.takeWhile { it <= minOf(last, to) }
                .map { PhoneEvent(getString(1).orEmpty().ifEmpty { "Event" }, it, if (allDay || it != begin.toLocalDate()) null else begin, getString(6).orEmpty()) }.toList()
        }.flatten()
    }

    /** Makes the calendar match what is saved. */
    suspend fun push() {
        lock.withLock {
            // Read after waiting for the lock, so an older push never undoes a newer one.
            val target = device.state.value.takeIf { it.calendarOn }?.calendarId ?: return
            val library = current()
            query(Unit) {
                val events = ownEvents(target)
                val links = dao.links().associateBy { it.assignmentId }
                links.values.filter { library.assignment(it.assignmentId) == null }.forEach { remove(it) }
                val now = LocalDateTime.now()
                val questions = library.assignments.mapNotNull { item ->
                    val subject = library.subject(item.subjectId)
                    // Another phone may have made this event already and the calendar brought it here.
                    val event = events[item.id]
                    val link = event?.let { EventLink(item.id, it.id, links[item.id]?.pushed ?: "${it.due}\n") } ?: links[item.id]
                    if (link != null && link != links[item.id]) dao.putLink(link)
                    // A clock change can skip the exact time, and then the calendar shows the nearest one.
                    val due = event?.due?.let { if (it == shownAs(item, event.zone)) item.eventDue else it }
                    when (val step = stepFor(item, subject, link, due, now)) {
                        // After travelling, the event moves along so it still says the same time on the clock.
                        EventStep.Nothing -> { if (event != null && event.zone != ZoneId.systemDefault() && item.time != null) rewrite(event.id, item, subject); null }
                        EventStep.Add -> { add(target, item, subject); null }
                        EventStep.Rewrite -> { if (event != null) rewrite(event.id, item, subject); null }
                        is EventStep.Ask -> MovedEvent(item, step.due)
                    }
                }
                _moved.value = questions
            }
        }
    }

    /** Keeps Owlgenda's own time: puts the event back. */
    suspend fun putBack(item: Assignment, subject: Subject?) = lock.withLock {
        query(Unit) { dao.links().find { it.assignmentId == item.id }?.takeIf(::isOurs)?.let { rewrite(it.eventId, item, subject) } }
        _moved.value = _moved.value.filter { it.assignment.id != item.id }
    }

    /** Removes every event Owlgenda made, then saves the user's [change]: turning this off, or another calendar. */
    suspend fun removeAll(change: (Device) -> Device) = lock.withLock {
        query(Unit) { dao.links().forEach { remove(it) } }
        _moved.value = emptyList()
        device.change(change)
    }

    /** @param zone the time zone the event was written in. */
    private data class OwnEvent(val id: Long, val due: EventDue, val zone: ZoneId)

    private fun shownAs(item: Assignment, zone: ZoneId) = if (item.time == null) item.eventDue else item.due.atZone(zone).let { EventDue(it.toLocalDate(), it.toLocalTime()) }

    /** Calendars can be reset and give an old number to somebody else's event, so check before changing one. */
    private fun isOurs(link: EventLink) = resolver.query(uri(link.eventId), arrayOf(Events.DESCRIPTION), null, null, null)
        .rows { getString(0).orEmpty().contains(MARK + link.assignmentId) }.any { it }

    private fun ownEvents(calendar: Long): Map<String, OwnEvent> = resolver.query(
        Events.CONTENT_URI, arrayOf(Events._ID, Events.DESCRIPTION, Events.DTSTART, Events.DTEND, Events.ALL_DAY, Events.EVENT_TIMEZONE),
        "${Events.CALENDAR_ID} = ? AND ${Events.DELETED} = 0 AND ${Events.DESCRIPTION} LIKE ?", arrayOf("$calendar", "%$MARK%"), null,
    ).rows {
        val zone = zoneOf(getString(5))
        val due = if (getInt(4) == 1) EventDue(Instant.ofEpochMilli(getLong(2)).atZone(ZoneOffset.UTC).toLocalDate(), null)
        else Instant.ofEpochMilli(getLong(3)).atZone(zone).let { EventDue(it.toLocalDate(), it.toLocalTime()) }
        getString(1).substringAfter(MARK).take(ID_LENGTH) to OwnEvent(getLong(0), due, zone)
    }.toMap()

    private fun zoneOf(name: String?): ZoneId = try {
        ZoneId.of(name.orEmpty())
    } catch (_: DateTimeException) {
        ZoneId.systemDefault()
    }

    private suspend fun add(calendar: Long, item: Assignment, subject: Subject?) {
        val values = values(item, subject).apply { put(Events.CALENDAR_ID, calendar) }
        val id = resolver.insert(Events.CONTENT_URI, values)?.let(ContentUris::parseId) ?: return
        dao.putLink(EventLink(item.id, id, pushedText(item, subject)))
    }

    private suspend fun rewrite(eventId: Long, item: Assignment, subject: Subject?) {
        resolver.update(uri(eventId), values(item, subject), null, null)
        dao.putLink(EventLink(item.id, eventId, pushedText(item, subject)))
    }

    private suspend fun remove(link: EventLink) {
        if (isOurs(link)) resolver.delete(uri(link.eventId), null, null)
        dao.removeLink(link.assignmentId)
    }

    private fun uri(eventId: Long): Uri = ContentUris.withAppendedId(Events.CONTENT_URI, eventId)

    private fun values(item: Assignment, subject: Subject?) = ContentValues().apply {
        val time = item.time
        put(Events.TITLE, eventTitle(item, subject))
        put(Events.DESCRIPTION, "Due date from Owlgenda. Please keep this line: $MARK${item.id}")
        put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
        put(Events.ALL_DAY, if (time == null) 1 else 0)
        if (time == null) {
            put(Events.DTSTART, item.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            put(Events.DTEND, item.date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            put(Events.EVENT_TIMEZONE, "UTC")
        } else {
            val end = item.due.atZone(ZoneId.systemDefault())
            put(Events.DTSTART, end.minusMinutes(EVENT_MINUTES).toInstant().toEpochMilli())
            put(Events.DTEND, end.toInstant().toEpochMilli())
            put(Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        }
    }

    /** Runs [block] off the main thread, or returns [otherwise] when the calendar can't be used. */
    private suspend fun <T> query(otherwise: T, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        if (!permitted()) return@withContext otherwise
        try {
            block()
        } catch (e: SecurityException) {
            Log.w("Owlgenda", "Calendar permission was taken away", e)
            otherwise
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            // Calendar apps differ a lot. A problem there must never stop Owlgenda itself.
            Log.w("Owlgenda", "The calendar refused a request", e)
            otherwise
        }
    }

    private fun <T> Cursor?.rows(read: Cursor.() -> T): List<T> =
        this?.use { generateSequence { if (it.moveToNext()) it.read() else null }.toList() }.orEmpty()

    private companion object {
        const val ID_LENGTH = 36
    }
}
