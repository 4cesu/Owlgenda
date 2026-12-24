package com.owlgenda.logic

import com.owlgenda.data.Subject
import com.owlgenda.data.WorkType
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** What the app understood from a typed line. [date] is null when none was found: it is never guessed. */
data class Parsed(val title: String, val subjectId: String?, val date: LocalDate?, val time: LocalTime?, val type: WorkType?)

private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
private const val MONTH = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
private const val DAY = "(mon(?:day)?|tue(?:s(?:day)?)?|wed(?:nesday)?|thu(?:rs(?:day)?)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)"
private const val LEAD = "(?:\\b(?:due|on|by|at|before|this)\\s+)*"

private fun rule(pattern: String) = Regex("$LEAD\\b$pattern\\b", RegexOption.IGNORE_CASE)

private val CLOCK_12 = rule("(\\d{1,2})(?:[:.](\\d{2}))?\\s?(am|pm)")
private val CLOCK_24 = rule("([01]?\\d|2[0-3]):([0-5]\\d)")
private val NAMED_TIME = rule("(noon|midnight)")
private val ISO = rule("(\\d{4})-(\\d{1,2})-(\\d{1,2})")
private val MONTH_DAY = rule("$MONTH\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?(?:,?\\s+(\\d{4}))?")
private val DAY_MONTH = rule("(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?$MONTH(?:,?\\s+(\\d{4}))?")
private val NEAR = rule("(today|tonight|tomorrow|tmrw|tmr)")
private val IN_DAYS = rule("in\\s+(\\d{1,3}|an?)\\s+(day|week)s?")
private val WEEKDAY = rule("(next\\s+)?$DAY")
private val NEXT_WEEK = rule("next\\s+week")

/** Reads lines such as "Math worksheet Friday 5pm" with plain rules, without internet. */
fun readQuickAdd(text: String, subjects: List<Subject>, now: LocalDateTime): Parsed {
    var rest = text.trim()
    fun <T> take(rule: Regex, last: Boolean = false, read: (MatchResult) -> T?): T? {
        val match = (if (last) rule.findAll(rest).lastOrNull() else rule.find(rest)) ?: return null
        val value = read(match) ?: return null
        rest = rest.removeRange(match.range)
        return value
    }

    val today = now.toLocalDate()
    val date = take(ISO) { m -> dateOf(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
        ?: take(MONTH_DAY) { m -> monthDay(m.groupValues[1], m.groupValues[2], m.groupValues[3], today) }
        ?: take(DAY_MONTH) { m -> monthDay(m.groupValues[2], m.groupValues[1], m.groupValues[3], today) }
        ?: take(NEAR) { m -> near(m.groupValues[1], today) }
        ?: take(IN_DAYS) { m -> today.plusDays((m.groupValues[1].toLongOrNull() ?: 1) * if (m.groupValues[2].equals("week", true)) 7 else 1) }
        // The last one, because "SAT prep Friday" is about Friday.
        ?: take(WEEKDAY, last = true) { m -> weekday(m.groupValues[2], m.groupValues[1].isNotEmpty(), today) }
        ?: take(NEXT_WEEK) { today.plusWeeks(1) }
    val time = take(CLOCK_12) { m -> clock12(m.groupValues[1].toInt(), m.groupValues[2].toIntOrNull() ?: 0, m.groupValues[3]) }
        ?: take(CLOCK_24) { m -> LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }
        ?: take(NAMED_TIME) { m -> if (m.groupValues[1].equals("noon", true)) LocalTime.NOON else LocalTime.of(23, 59) }

    val subject = subjects.filter { it.name.isNotBlank() }.sortedByDescending { it.name.length }
        .firstOrNull { wordRule(it.name).containsMatchIn(rest) }
    val type = WorkType.entries.firstOrNull { it != WorkType.Other && wordRule(it.label).containsMatchIn(rest) }
        ?: if (Regex("\\b(test|midterm|finals?)\\b", RegexOption.IGNORE_CASE).containsMatchIn(rest)) WorkType.Exam else null
    val withoutSubject = subject?.let { rest.replaceFirst(wordRule(it.name), "") }.orEmpty().tidy()
    // "Math" alone still needs a title, so the subject stays when nothing else is left.
    val title = withoutSubject.ifEmpty { rest.tidy() }
    return Parsed(title.replaceFirstChar(Char::uppercase), subject?.id, date, time, type)
}

private fun wordRule(word: String) = Regex("(?<![\\p{L}\\d])${Regex.escape(word)}(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)

private fun String.tidy() = replace(Regex("\\s+"), " ").trim(' ', ',', '-', ':', ';')
    .replace(Regex("\\s+(due|on|by|at|for)$", RegexOption.IGNORE_CASE), "")

private fun near(word: String, today: LocalDate) =
    if (word.equals("today", true) || word.equals("tonight", true)) today else today.plusDays(1)

private fun dateOf(year: Int, month: Int, day: Int): LocalDate? = try {
    LocalDate.of(year, month, day)
} catch (_: DateTimeException) {
    null
}

/** Without a year, a date that has passed means next year's. */
private fun monthDay(month: String, day: String, year: String, today: LocalDate): LocalDate? {
    val number = MONTHS.indexOf(month.lowercase().take(3)) + 1
    if (year.isNotEmpty()) return dateOf(year.toInt(), number, day.toInt())
    val date = dateOf(today.year, number, day.toInt()) ?: return null
    return if (date < today) dateOf(today.year + 1, number, day.toInt()) else date
}

/** "Friday" is the coming one, today included. "Next Friday" is the one in next week. */
private fun weekday(name: String, next: Boolean, today: LocalDate): LocalDate {
    val day = DayOfWeek.entries.first { it.name.startsWith(name.take(3).uppercase()) }
    if (!next) return today.with(TemporalAdjusters.nextOrSame(day))
    return today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.nextOrSame(day))
}

private fun clock12(hour: Int, minute: Int, half: String): LocalTime? {
    if (hour !in 1..12 || minute !in 0..59) return null
    return LocalTime.of(hour % 12 + if (half.equals("pm", true)) 12 else 0, minute)
}
