package com.owlgenda

import com.owlgenda.calendar.*
import com.owlgenda.data.*
import com.owlgenda.importer.ImportError
import com.owlgenda.importer.readIcs
import com.owlgenda.notify.*
import com.owlgenda.ui.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class PlansTest {
    private val now = LocalDateTime.of(2027, 1, 11, 10, 0)
    private val work = Assignment(id = "a", title = "Essay", dueDate = "2027-01-13", dueTime = "17:00")
    private fun t(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2027, 1, day, hour, minute)

    @Test fun `reminds before the due time, or before evening without one`() {
        assertEquals(listOf(t(12, 17), t(13, 15)), remindersFor(work, listOf(1440, 120)))
        assertEquals(listOf(t(12, 18), t(13, 16)), remindersFor(work.copy(dueTime = null), listOf(1440, 120)))
        assertEquals(listOf(t(13, 17)), remindersFor(work.copy(reminders = listOf(0)), listOf(1440)))
        assertTrue(remindersFor(work.copy(doneAt = now.toString()), listOf(1440)).isEmpty())
    }

    @Test fun `a snooze replaces the reminders before it`() {
        assertEquals(listOf(t(13, 8), t(13, 15)), remindersFor(work.copy(snoozedUntil = "2027-01-13T08:00"), listOf(1440, 120)))
    }

    @Test fun `new work never brings up a reminder that had already passed`() {
        val library = Library(listOf(work), changedAt = mapOf("a" to t(12, 18)))
        assertEquals(listOf(Moment(t(13, 15), "a")), momentsAfter(library, t(12, 9), null))
    }

    @Test fun `the busy warning comes once for each stretch`() {
        val items = (1..3).map { work.copy(id = "$it", reminders = emptyList()) }
        assertEquals(listOf(Moment(t(11, 17), null)), momentsAfter(Library(items), now, null))
        assertTrue(momentsAfter(Library(items), now, LocalDate.of(2027, 1, 14)).isEmpty())
        assertEquals(t(12, 17), momentsAfter(Library(items), t(11, 17), null).single().at)
    }

    @Test fun `snooze choices make sense for the time of day`() {
        assertEquals(t(11, 11), snoozeTime(Snooze.Hour, now))
        assertEquals(t(11, 19), snoozeTime(Snooze.Tonight, now))
        assertEquals(t(12, 8), snoozeTime(Snooze.Tomorrow, now))
        assertFalse(Snooze.Tonight in snoozeChoices(t(11, 20)))
    }

    @Test fun `tonight pressed late still rings`() = assertEquals(t(11, 22), snoozeTime(Snooze.Tonight, t(11, 21)))

    private val link = EventLink("a", 1, pushedText(work, null))

    @Test fun `adds, rewrites and leaves events as needed`() {
        assertEquals(EventStep.Add, stepFor(work, null, null, null, now))
        assertEquals("finished work isn't added", EventStep.Nothing, stepFor(work.copy(doneAt = now.toString()), null, null, null, now))
        assertEquals("old work isn't added", EventStep.Nothing, stepFor(work, null, null, null, t(20, 1)))
        assertEquals(EventStep.Nothing, stepFor(work, null, link, work.eventDue, now))
        assertEquals(EventStep.Rewrite, stepFor(work.copy(title = "New"), null, link, work.eventDue, now))
        assertEquals("deleted by the user", EventStep.Nothing, stepFor(work.copy(title = "New"), null, link, null, now))
    }

    @Test fun `asks when the event was moved, but a change in Owlgenda wins`() {
        val moved = EventDue(LocalDate.of(2027, 1, 14), LocalTime.of(9, 0))
        assertEquals(EventStep.Ask(moved), stepFor(work, null, link, moved, now))
        assertEquals(EventStep.Rewrite, stepFor(work.copy(dueDate = "2027-01-15"), null, link, moved, now))
        assertEquals("already the same", EventStep.Rewrite, stepFor(work.copy(dueDate = "2027-01-14", dueTime = "09:00"), null, link, moved, now))
    }

    private fun ics(vararg events: String) = ("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:x\r\n" + events.joinToString("") { "BEGIN:VEVENT\r\n$it\r\nEND:VEVENT\r\n" } + "END:VCALENDAR\r\n").byteInputStream()
    private val utc = ZoneId.of("UTC")

    @Test fun `weekly events become classes and the rest due dates`() {
        val file = {
            ics(
                "UID:1\r\nSUMMARY:Math\r\nLOCATION:Room 1\r\nDTSTART:20270111T090000Z\r\nDTEND:20270111T100000Z\r\nRRULE:FREQ=WEEKLY;BYDAY=MO,SU",
                "UID:2\r\nSUMMARY:Essay quiz\r\nDTSTART:20270115T235900Z",
                "UID:3\r\nSUMMARY:Math project\r\nDTSTART;VALUE=DATE:20270120",
            )
        }
        val library = Library(subjects = listOf(Subject(id = "m", name = "Math")))
        val found = readIcs(file(), library, utc)
        assertEquals(listOf(ClassTime(1, 540, 600, "Room 1"), ClassTime(7, 540, 600, "Room 1")), found.classes.map { it.time })
        val (quiz, project) = found.work
        assertEquals("2027-01-15" to "23:59", quiz.dueDate to quiz.dueTime)
        assertEquals(WorkType.Quiz, quiz.type)
        assertNull(project.dueTime)
        assertEquals("2027-01-20", project.dueDate)
        assertEquals("m", project.subjectId)
        val again = readIcs(file(), library.copy(assignments = found.work, subjects = listOf(Subject(name = "math", classes = found.classes.map { it.time }))), utc)
        assertTrue("importing twice makes no copies", again.classes.isEmpty() && again.work.isEmpty())
    }

    @Test fun `the same hour every week is a class even without a repeat rule`() {
        val days = listOf("11", "18", "25").map { "UID:$it\r\nSUMMARY:Art\r\nDTSTART:202701${it}T090000Z\r\nDTEND:202701${it}T100000Z" }
        val found = readIcs(ics(*days.toTypedArray()), Library(), utc)
        assertEquals(1, found.classes.size)
        assertTrue(found.work.isEmpty())
    }

    @Test fun `changed and cancelled days of a class aren't due dates`() {
        val series = "UID:1\r\nSUMMARY:Math\r\nDTSTART:20270111T090000Z\r\nDTEND:20270111T100000Z\r\nRRULE:FREQ=WEEKLY"
        val moved = "UID:1\r\nSUMMARY:Math\r\nRECURRENCE-ID:20270118T090000Z\r\nDTSTART:20270119T090000Z\r\nDTEND:20270119T100000Z"
        val cancelled = "UID:2\r\nSUMMARY:Trip\r\nSTATUS:CANCELLED\r\nDTSTART:20270119T090000Z"
        val found = readIcs(ics(series, moved, cancelled), Library(), utc)
        assertEquals(1, found.classes.size)
        assertTrue(found.work.isEmpty())
    }

    @Test fun `other repeats become one due date each`() {
        val found = readIcs(ics("UID:1\r\nSUMMARY:Rent book\r\nDTSTART:20270115T120000Z\r\nRRULE:FREQ=MONTHLY;COUNT=3"), Library(), utc)
        assertEquals(listOf("2027-01-15", "2027-02-15", "2027-03-15"), found.work.map { it.dueDate })
        assertEquals(3, found.work.map { it.importKey }.toSet().size)
    }

    @Test(timeout = 20_000) fun `a file with endless repeats stops at the limit`() {
        val many = (1..5_000).map { "UID:$it\r\nSUMMARY:Spam $it\r\nDTSTART;VALUE=DATE:20270115\r\nRRULE:FREQ=DAILY" }
        assertTrue(readIcs(ics(*many.toTypedArray()), Library(), utc).work.size <= 2_000)
    }

    @Test fun `long texts in a file are cut short`() {
        val item = readIcs(ics("UID:${"u".repeat(5_000)}\r\nSUMMARY:${"t".repeat(5_000)}\r\nDTSTART:20270115T235900Z"), Library(), utc).work.single()
        assertTrue(item.title.length <= 200 && item.importKey!!.length < 300)
    }

    @Test fun `refuses a file that isn't a calendar`() {
        assertThrows(ImportError::class.java) { readIcs("hello".byteInputStream(), Library()) }
    }

    @Test fun `words read naturally`() {
        assertEquals("Due Wednesday at 5:00 PM", dueText(work, now))
        assertEquals("Due tomorrow at 5:00 PM", dueText(work, t(12, 9)))
        assertEquals("Was due yesterday at 5:00 PM", dueText(work, t(14, 9)))
        assertEquals("1 day before, 2 hours before", remindersText(listOf(120, 1440)))
        assertEquals("No reminders", remindersText(emptyList()))
        assertEquals("89.6%", percent(89.6))
        assertEquals("90%", percent(90.0))
        assertEquals("1.25", number(1.25))
        clock24 = true
        assertEquals("17:00", timeText(1020))
        clock24 = false
    }
}
