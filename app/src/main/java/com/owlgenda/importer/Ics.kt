package com.owlgenda.importer

import biweekly.Biweekly
import biweekly.component.ICalComponent
import biweekly.component.VEvent
import biweekly.property.DateOrDateTimeProperty
import biweekly.util.Frequency
import com.owlgenda.data.Assignment
import com.owlgenda.data.ClassTime
import com.owlgenda.data.Library
import com.owlgenda.data.WorkType
import com.owlgenda.logic.readQuickAdd
import java.io.IOException
import java.io.InputStream
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

private const val MAX_BYTES = 10 * 1024 * 1024
private const val MAX_FOUND = 2_000
private const val MAX_CLASSES = 200
private const val MAX_TEXT = 200
private const val MAX_REPEATS = 100
/** The same event this many times at the same hour is a class, even when the file lists each day by itself. */
private const val CLASS_COUNT = 3

data class FoundClass(val name: String, val time: ClassTime)

/** What a file holds that isn't in the app yet. */
data class Found(val classes: List<FoundClass>, val work: List<Assignment>)

class ImportError(message: String) : Exception(message)

private data class Entry(val key: String, val title: String, val start: LocalDateTime, val end: LocalDateTime?, val hasTime: Boolean, val room: String, val days: List<DayOfWeek>)

/** Reads an .ics calendar file. Weekly events are classes. The rest are due dates. */
fun readIcs(input: InputStream, library: Library, zone: ZoneId = ZoneId.systemDefault()): Found {
    val bytes = input.readNBytesCompat(MAX_BYTES + 1)
    if (bytes.size > MAX_BYTES) throw ImportError("This file is too large.")
    val calendars = try {
        Biweekly.parse(bytes.decodeToString()).all()
    } catch (_: IOException) {
        throw ImportError("This file couldn't be read.")
    }
    if (calendars.isEmpty()) throw ImportError("This isn't a calendar file.")
    // One at a time, so a file with endless repeats stops at the limit.
    val entries = calendars.asSequence().flatMap { c -> events(c.events, zone) + c.todos.asSequence().mapNotNull { todo -> todo.dateDue?.let { entry(todo, todo.uid?.value, todo.summary?.value, it, null, "", emptyList(), zone) } } }.take(MAX_FOUND).toList()
    val (weekly, single) = entries.partition { it.days.isNotEmpty() && it.hasTime && it.end != null }
    val (listed, work) = single.groupBy { listOf(it.title, it.start.dayOfWeek, it.start.toLocalTime(), it.end?.toLocalTime()) }.values
        .partition { it.size >= CLASS_COUNT && it[0].hasTime && it[0].end != null && it[0].end != it[0].start }
    val classes = (weekly + listed.map { it.first().copy(days = listOf(it.first().start.dayOfWeek)) }).flatMap { e -> e.days.map { FoundClass(e.title, classTime(e, it)) } }
    val known = library.subjects.flatMap { s -> s.classes.map { Triple(s.name.lowercase(), it.day, it.start) } }.toSet()
    val imported = library.assignments.mapNotNull { it.importKey }.toSet()
    return Found(
        classes = classes.distinct().filter { Triple(it.name.lowercase(), it.time.day, it.time.start) !in known }.take(MAX_CLASSES),
        work = work.flatten().filter { it.key !in imported }.distinctBy { it.key }.sortedBy { it.start }.map { assignment(it, library) },
    )
}

private fun events(all: List<VEvent>, zone: ZoneId): Sequence<Entry> {
    val series = all.filter { it.recurrenceRule != null }.mapNotNull { it.uid?.value }.toSet()
    return all.asSequence()
        // One changed day of a class is not a due date.
        .filter { it.status?.isCancelled != true && !(it.recurrenceId != null && it.uid?.value in series) }
        .flatMap { event ->
            val entry = entry(event, zone) ?: return@flatMap emptySequence()
            if (event.recurrenceRule == null || (entry.days.isNotEmpty() && entry.hasTime && entry.end != null)) return@flatMap sequenceOf(entry)
            val length = entry.end?.let { java.time.Duration.between(entry.start, it) }
            val limit = entry.start.plusYears(1)
            event.getDateIterator(TimeZone.getTimeZone(if (entry.hasTime) zone else ZoneId.systemDefault())).asSequence()
                .map { LocalDateTime.ofInstant(it.toInstant(), if (entry.hasTime) zone else ZoneId.systemDefault()) }
                .take(MAX_REPEATS).takeWhile { it < limit }
                .map { entry.copy(key = entry.key.substringBeforeLast('@') + "@$it", start = it, end = length?.let(it::plus), days = emptyList()) }
        }
}

private fun entry(event: VEvent, zone: ZoneId): Entry? {
    val start = event.dateStart ?: return null
    val rule = event.recurrenceRule?.value
    val weekly = rule?.frequency == Frequency.WEEKLY || (rule?.frequency == Frequency.DAILY && rule.byDay.isNotEmpty())
    val named = rule?.byDay.orEmpty().map { DayOfWeek.of((it.day.calendarConstant + 5) % 7 + 1) }
    val end = event.dateEnd?.value?.time ?: event.duration?.value?.let { it.add(start.value).time }
    val days = if (!weekly) emptyList() else named.ifEmpty { listOf(start.value.toInstant().atZone(zone).dayOfWeek) }
    return entry(event, event.uid?.value, event.summary?.value, start, end, event.location?.value.orEmpty(), days, zone)
}

@Suppress("UNUSED_PARAMETER")
private fun entry(component: ICalComponent, uid: String?, title: String?, start: DateOrDateTimeProperty, end: Long?, room: String, days: List<DayOfWeek>, zone: ZoneId): Entry? {
    val date = start.value ?: return null
    val name = title?.trim().orEmpty().take(MAX_TEXT).ifEmpty { return null }
    val begin = LocalDateTime.ofInstant(date.toInstant(), if (date.hasTime()) zone else ZoneId.systemDefault())
    return Entry(
        key = "${uid?.take(MAX_TEXT) ?: name}@$begin", title = name, start = begin,
        end = end?.let { LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), zone) }, hasTime = date.hasTime(), room = room.trim().take(MAX_TEXT), days = days,
    )
}

private fun classTime(entry: Entry, day: DayOfWeek): ClassTime {
    val start = entry.start.hour * 60 + entry.start.minute
    val end = entry.end!!.hour * 60 + entry.end.minute
    return ClassTime(day.value, start, if (end > start) end else minOf(start + 60, 24 * 60 - 1), entry.room)
}

private fun assignment(entry: Entry, library: Library): Assignment {
    // The date comes from the file. The title only tells which subject and kind of work it is.
    val read = readQuickAdd(entry.title, library.subjects, entry.start)
    return Assignment(
        title = entry.title, subjectId = read.subjectId, dueDate = entry.start.toLocalDate().toString(),
        dueTime = if (entry.hasTime) entry.start.toLocalTime().withSecond(0).toString() else null,
        type = read.type ?: WorkType.Homework, importKey = entry.key,
    )
}

/** Like readNBytes, which older Androids don't have. */
private fun InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < max) {
        val count = read(buffer, 0, minOf(buffer.size, max - out.size()))
        if (count < 0) break
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}
