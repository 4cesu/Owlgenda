package com.owlgenda

import com.owlgenda.data.Subject
import com.owlgenda.data.WorkType
import com.owlgenda.logic.readQuickAdd
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickAddTest {
    private val math = Subject(id = "m", name = "Math")
    private val adv = Subject(id = "a", name = "Math 2")
    private val now = LocalDateTime.of(2027, 1, 11, 10, 0) // a Monday
    private fun read(text: String) = readQuickAdd(text, listOf(math, adv), now)
    private fun day(d: Int, m: Int = 1, y: Int = 2027) = LocalDate.of(y, m, d)

    @Test fun `reads the example from the plan`() {
        val p = read("Math worksheet Friday 5pm")
        assertEquals("Worksheet", p.title)
        assertEquals("m", p.subjectId)
        assertEquals(day(15), p.date)
        assertEquals(LocalTime.of(17, 0), p.time)
    }

    @Test fun `understands many ways to write a date`() {
        mapOf(
            "essay today" to day(11), "essay tonight" to day(11), "essay tomorrow" to day(12), "essay tmrw" to day(12),
            "essay monday" to day(11), "essay next monday" to day(18), "essay next fri" to day(22), "essay wed" to day(13),
            "essay in 3 days" to day(14), "essay in a week" to day(18), "essay next week" to day(18),
            "essay Jan 20" to day(20), "essay 20 January" to day(20), "essay on the 3rd of March" to day(3, 3),
            "essay Jan 5" to day(5, 1, 2028), "essay March 3, 2029" to day(3, 3, 2029), "essay 2027-02-28" to day(28, 2),
        ).forEach { (text, date) -> assertEquals(text, date, read(text).date) }
    }

    @Test fun `understands times`() {
        mapOf(
            "essay 5pm" to LocalTime.of(17, 0), "essay at 11:59 PM" to LocalTime.of(23, 59), "essay 12am" to LocalTime.MIDNIGHT,
            "essay 12pm" to LocalTime.NOON, "essay 17:30" to LocalTime.of(17, 30), "essay by noon" to LocalTime.NOON,
        ).forEach { (text, time) -> assertEquals(text, time, read(text).time) }
    }

    @Test fun `leaves out what it cannot read instead of guessing`() {
        val p = read("read chapter 5")
        assertEquals("Read chapter 5", p.title)
        assertNull(p.date)
        assertNull(p.time)
        assertNull(read("essay Feb 30").date)
        assertNull(read("essay 13pm").time)
    }

    @Test fun `removes filler words but keeps the real title`() {
        assertEquals("Lab report", read("Lab report due on Friday at 8am").title)
        assertEquals("Mayan history", read("mayan history tomorrow").title)
        assertEquals("Math", read("math tomorrow").title)
    }

    @Test fun `prefers the longest subject name and finds the type`() {
        assertEquals("a", read("Math 2 quiz friday").subjectId)
        assertEquals(WorkType.Quiz, read("Math 2 quiz friday").type)
        assertEquals(WorkType.Exam, read("biology midterm friday").type)
        assertNull(read("aftermath reading").subjectId)
    }
}
