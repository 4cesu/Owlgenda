package com.owlgenda

import com.owlgenda.data.*
import com.owlgenda.logic.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    private val now = LocalDateTime.of(2027, 1, 13, 10, 0) // a Wednesday
    private fun work(date: String, time: String? = null, done: String? = null, id: String = newId()) =
        Assignment(id = id, title = "x", dueDate = date, dueTime = time, doneAt = done)

    @Test fun `groups work by when it is due`() {
        assertEquals(Group.Overdue, groupOf(work("2027-01-13", "09:00"), now))
        assertEquals(Group.Today, groupOf(work("2027-01-13"), now))
        assertEquals(Group.Week, groupOf(work("2027-01-17"), now))
        assertEquals(Group.Later, groupOf(work("2027-01-18"), now))
        assertEquals(Group.Done, groupOf(work("2027-01-01", done = "2027-01-01T08:00"), now))
    }

    @Test fun `puts urgent work first when two are due together`() {
        val low = work("2027-01-14").copy(priority = Priority.Low)
        val high = work("2027-01-14").copy(priority = Priority.High)
        assertEquals(listOf(high, low), grouped(listOf(low, high), now)[Group.Week])
    }

    @Test fun `repeats on chosen days every other week`() {
        val dates = repeatDates(LocalDate.of(2027, 1, 11), Repeat(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), 2, LocalDate.of(2027, 2, 8)))
        assertEquals(listOf("2027-01-13", "2027-01-25", "2027-01-27", "2027-02-08"), dates.map { it.toString() })
    }

    @Test fun `never makes an endless number of repeats`() {
        val all = repeated(work("2027-01-11"), Repeat(DayOfWeek.entries.toSet(), 1, LocalDate.of(2099, 1, 1)))
        assertEquals(MAX_REPEATS, all.size)
        assertEquals(1, all.map { it.seriesId }.distinct().size)
        assertEquals(MAX_REPEATS, all.map { it.id }.distinct().size)
    }

    @Test fun `editing later repeats keeps finished ones and their progress`() {
        val steps = listOf(Step("read", true))
        val a = work("2027-01-11").copy(seriesId = "s", steps = steps)
        val b = work("2027-01-18", done = "2027-01-12T08:00").copy(seriesId = "s")
        val c = work("2027-01-25").copy(seriesId = "s", steps = steps)
        assertEquals(listOf(a, c), thisAndLater(listOf(a, b, c), a))
        val edited = a.copy(title = "new", dueDate = "2027-01-12", steps = listOf(Step("read"), Step("write")))
        val moved = applyEdit(a, edited, c)
        assertEquals("2027-01-26", moved.dueDate)
        assertEquals("new", moved.title)
        assertEquals(listOf(Step("read", true), Step("write", false)), moved.steps)
    }

    private val quiz = Category("q", "Quizzes", 30.0)
    private val exam = Category("e", "Exams", 40.0)
    private val project = Category("p", "Projects", 30.0)
    private val math = Subject(id = "m", name = "Math", categories = listOf(quiz, exam, project))
    private fun score(category: String, points: Double, outOf: Double) = Score(subjectId = "m", categoryId = category, title = "", points = points, outOf = outOf, date = "2027-01-01")

    @Test fun `scales weights up when a category has no scores`() {
        val grade = gradeOf(math, listOf(score("q", 18.0, 20.0), score("e", 80.0, 100.0)))
        assertEquals((90 * 30 + 80 * 40) / 70.0, grade.percent!!, 0.001)
        assertTrue(grade.isPartial)
        assertTrue(grade.weightsAddUp)
    }

    @Test fun `has no grade without scores and warns about wrong weights`() {
        assertNull(gradeOf(math, emptyList()).percent)
        assertFalse(gradeOf(math.copy(categories = listOf(quiz)), emptyList()).weightsAddUp)
        assertNull(gradeOf(math, listOf(score("q", 0.0, 0.0))).percent)
    }

    @Test fun `uses the school scale whichever way it runs`() {
        val scale = listOf(ScaleRow(75.0, "3.0"), ScaleRow(97.0, "1.0"), ScaleRow(0.0, "5.0"))
        assertEquals("1.0", onScale(97.0, scale))
        assertEquals("3.0", onScale(96.9, scale))
        assertEquals("5.0", onScale(10.0, scale))
        assertNull(onScale(50.0, listOf(ScaleRow(75.0, "3.0"))))
    }

    @Test fun `makes a scale with either end as the best grade`() {
        val high = makeScale(5.0, 3.0, 60.0, 0.5, "")!!
        assertEquals(listOf("5.0", "4.5", "4.0", "3.5", "3.0", "Failed"), high.map { it.label })
        assertEquals("5.0", onScale(100.0, high))
        assertEquals("3.0", onScale(60.0, high))
        assertEquals("Failed", onScale(59.9, high))
        val low = makeScale(1.0, 3.0, 75.0, 0.25, "5.0")!!
        assertEquals("1.00", onScale(98.0, low))
        assertEquals("3.00", onScale(75.0, low))
        assertEquals("5.0", onScale(40.0, low))
        assertEquals(low, low.sortedByDescending { it.from })
        assertNull(makeScale(3.0, 3.0, 75.0, 0.1, ""))
        assertNull(makeScale(5.0, 3.0, 100.0, 0.1, ""))
        assertNull(makeScale(5.0, 3.0, 60.0, 0.0, ""))
    }

    @Test fun `warns about the first busy pair of days only`() {
        val items = listOf(work("2027-01-15"), work("2027-01-16"), work("2027-01-16", done = "2027-01-12T10:00"))
        assertNull(busyStretch(items, Settings(), now.toLocalDate()))
        val busy = busyStretch(items + work("2027-01-16"), Settings(), now.toLocalDate())!!
        assertEquals(LocalDate.of(2027, 1, 15), busy.start)
        assertEquals(3, busy.items.size)
        assertNull(busyStretch(items + work("2027-01-16"), Settings(busyWarning = false), now.toLocalDate()))
    }

    @Test fun `streak breaks on late or missed work but not on quiet days`() {
        val good = listOf(work("2027-01-02", done = "2027-01-01T10:00"), work("2027-01-09", done = "2027-01-09T10:00"))
        assertEquals(2, statsOf(good, now).streak)
        assertEquals(100, statsOf(good, now).onTimePercent)
        val missed = statsOf(good + work("2027-01-12"), now)
        assertEquals(0, missed.streak)
        assertEquals(2, missed.best)
        assertEquals(66, missed.onTimePercent)
        assertNull(statsOf(emptyList(), now).onTimePercent)
        assertEquals(1, statsOf(good, now).weeks[6].onTime)
    }

    @Test fun `shows classes only during the term`() {
        val s = math.copy(classes = listOf(ClassTime(3, 600, 660), ClassTime(3, 540, 600)))
        val library = Library(subjects = listOf(s), settings = Settings(termEnd = "2027-01-13"))
        assertEquals(listOf(540, 600), classesOn(now.toLocalDate(), library).map { it.time.start })
        assertTrue(classesOn(now.toLocalDate().plusWeeks(1), library).isEmpty())
    }
}
