package com.owlgenda.data

import android.util.Log
import androidx.room.withTransaction
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

const val ASSIGNMENT = "assignment"
const val SUBJECT = "subject"
const val SCORE = "score"
const val SETTINGS = "settings"
val KINDS = setOf(ASSIGNMENT, SUBJECT, SCORE, SETTINGS)

val AppJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

private val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")
private val YEARS = 1900..2200
private val DAY = 0 until DAY_MINUTES
private const val MAX_REMINDER = 366 * DAY_MINUTES

private fun checkReminders(minutes: List<Int>) = require(minutes.all { it in 0..MAX_REMINDER })

private val WEB_LINK = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

/** Turns saved records into objects, or null when a record can't be read. */
fun readItem(item: Item): Any? = try {
    require(item.kind == SETTINGS || SAFE_ID.matches(item.id))
    when (item.kind) {
        ASSIGNMENT -> AppJson.decodeFromString<Assignment>(item.data).also {
            require(it.id == item.id)
            require(it.date.year in YEARS)
            it.reminders?.let(::checkReminders)
            it.due
            it.doneAt?.let(LocalDateTime::parse)
            it.snoozedUntil?.let(LocalDateTime::parse)
        }.run {
            // A record can come from a file somebody else made, so a photo must be in our folder and a link must be a web page.
            copy(photos = photos.filter(PHOTO_NAME::matches), links = links.filter(WEB_LINK::matches))
        }
        SUBJECT -> AppJson.decodeFromString<Subject>(item.data).also { s -> require(s.id == item.id); s.classes.forEach { it.dayOfWeek; require(it.start in DAY && it.end in DAY) } }
        SCORE -> AppJson.decodeFromString<Score>(item.data).also { require(it.id == item.id); java.time.LocalDate.parse(it.date) }
        SETTINGS -> AppJson.decodeFromString<Settings>(item.data).also {
            checkReminders(it.reminders)
            it.termStart?.let(java.time.LocalDate::parse)
            it.termEnd?.let(java.time.LocalDate::parse)
        }
        else -> null
    }
} catch (e: SerializationException) {
    unreadable(item, e)
} catch (e: java.time.DateTimeException) {
    unreadable(item, e)
} catch (e: IllegalArgumentException) {
    unreadable(item, e)
}

private fun unreadable(item: Item, e: Exception): Any? {
    Log.w("Owlgenda", "Unreadable ${item.kind} ${item.id}: ${e.javaClass.simpleName}")
    return null
}

fun libraryOf(items: List<Item>): Library {
    val read = items.map { it to readItem(it) }
    return Library(
        assignments = read.mapNotNull { it.second as? Assignment },
        subjects = read.mapNotNull { it.second as? Subject }.sortedBy { it.name.lowercase() },
        scores = read.mapNotNull { it.second as? Score }.sortedByDescending { it.date },
        settings = read.firstNotNullOfOrNull { it.second as? Settings } ?: Settings(),
        changedAt = items.filter { it.kind == ASSIGNMENT }
            .associate { it.id to LocalDateTime.ofInstant(Instant.ofEpochMilli(it.updatedAt), ZoneId.systemDefault()) },
        loaded = true,
    )
}

/** Saves everything the user makes. Deleting leaves a mark, so other devices hear about it. */
class Store(private val db: ItemDb, scope: CoroutineScope, private val now: () -> Long = System::currentTimeMillis) {
    private val dao = db.dao()
    val library: StateFlow<Library> = dao.watch().map(::libraryOf).stateIn(scope, SharingStarted.Eagerly, Library())

    suspend fun current() = libraryOf(dao.all())

    suspend fun save(assignments: List<Assignment>) = write(assignments.map { Triple(ASSIGNMENT, it.id, AppJson.encodeToString(it)) })
    suspend fun save(assignment: Assignment) = save(listOf(assignment))
    suspend fun save(subject: Subject) = write(listOf(Triple(SUBJECT, subject.id, AppJson.encodeToString(subject))))
    suspend fun save(score: Score) = write(listOf(Triple(SCORE, score.id, AppJson.encodeToString(score))))
    suspend fun save(settings: Settings) = write(listOf(Triple(SETTINGS, SETTINGS, AppJson.encodeToString(settings))))

    suspend fun delete(kind: String, ids: List<String>) = write(ids.map { Triple(kind, it, null) })

    /** Deletes a subject and its scores. Its assignments stay, without a subject. */
    suspend fun deleteSubject(id: String) {
        val library = current()
        write(
            library.assignments.filter { it.subjectId == id }.map { Triple(ASSIGNMENT, it.id, AppJson.encodeToString(it.copy(subjectId = null))) } +
                library.scores.filter { it.subjectId == id }.map { Triple(SCORE, it.id, null) } + Triple(SUBJECT, id, null),
        )
    }

    /** Replaces everything with [items], as when restoring a backup. */
    suspend fun replaceAll(items: List<Item>) {
        val keep = items.map { it.kind to it.id }.toSet()
        write(dao.all().filter { (it.kind to it.id) !in keep }.map { Triple(it.kind, it.id, null) } + items.map { Triple(it.kind, it.id, it.data) })
    }

    /** Each change gets a later time than the one before, even if the phone's clock was turned back. */
    private suspend fun write(changes: List<Triple<String, String, String?>>) = db.withTransaction {
        val time = now()
        dao.put(
            changes.map { (kind, id, data) ->
                val old = dao.find(kind, id)
                Item(kind, id, data ?: "{}", maxOf(time, (old?.updatedAt ?: 0) + 1), data == null, old?.sentAt ?: 0)
            },
        )
    }
}
