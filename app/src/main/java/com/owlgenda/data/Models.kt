package com.owlgenda.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID
import kotlinx.serialization.Serializable

fun newId() = UUID.randomUUID().toString()

enum class WorkType(val label: String) { Homework("Homework"), Quiz("Quiz"), Exam("Exam"), Project("Project"), Other("Other") }

enum class Priority { Low, Medium, High }

@Serializable
data class Step(val text: String, val done: Boolean = false)

/**
 * One piece of school work.
 * Dates and times are what the clock on the wall says, so travelling never moves a due date.
 * @param dueTime null means any time that day.
 * @param reminders minutes before the due time, or null for the defaults in Settings.
 * @param importKey where it came from in an imported file, so importing twice makes no copies.
 */
@Serializable
data class Assignment(
    val id: String = newId(),
    val title: String,
    val subjectId: String? = null,
    val dueDate: String,
    val dueTime: String? = null,
    val type: WorkType = WorkType.Homework,
    val priority: Priority = Priority.Medium,
    val steps: List<Step> = emptyList(),
    val notes: String = "",
    val links: List<String> = emptyList(),
    val photos: List<String> = emptyList(),
    val reminders: List<Int>? = null,
    val snoozedUntil: String? = null,
    val doneAt: String? = null,
    val seriesId: String? = null,
    val importKey: String? = null,
) {
    val date: LocalDate get() = LocalDate.parse(dueDate)
    val time: LocalTime? get() = dueTime?.let(LocalTime::parse)
    val due: LocalDateTime get() = date.atTime(time ?: END_OF_DAY)
    val isDone get() = doneAt != null
    val onTime get() = doneAt?.let { LocalDateTime.parse(it) <= due } ?: false
}

val END_OF_DAY: LocalTime = LocalTime.of(23, 59)

/** @param day 1 is Monday. @param start and @param end are minutes after midnight. */
@Serializable
data class ClassTime(val day: Int, val start: Int, val end: Int, val room: String = "") {
    val dayOfWeek: DayOfWeek get() = DayOfWeek.of(day)
}

@Serializable
data class Category(val id: String = newId(), val name: String, val weight: Double)

@Serializable
data class Subject(
    val id: String = newId(),
    val name: String,
    val color: Int = 0,
    val teacher: String = "",
    val room: String = "",
    val classes: List<ClassTime> = emptyList(),
    val categories: List<Category> = emptyList(),
)

@Serializable
data class Score(
    val id: String = newId(),
    val subjectId: String,
    val categoryId: String,
    val title: String,
    val points: Double,
    val outOf: Double,
    val date: String,
    val assignmentId: String? = null,
)

/** The grade [label] is given from [from] percent and up. */
@Serializable
data class ScaleRow(val from: Double, val label: String)

/** Settings that belong to the person, not the phone. They are in the backup file and sync. */
@Serializable
data class Settings(
    val reminders: List<Int> = listOf(DAY_MINUTES, 120),
    val busyWarning: Boolean = true,
    val busyCount: Int = 3,
    val termStart: String? = null,
    val termEnd: String? = null,
    val scale: List<ScaleRow> = emptyList(),
)

const val DAY_MINUTES = 1440

/** Everything the user has saved, as one unchanging snapshot. */
data class Library(
    val assignments: List<Assignment> = emptyList(),
    val subjects: List<Subject> = emptyList(),
    val scores: List<Score> = emptyList(),
    val settings: Settings = Settings(),
    /** When each assignment was last changed, by its id. */
    val changedAt: Map<String, LocalDateTime> = emptyMap(),
    val loaded: Boolean = false,
) {
    private val byId = subjects.associateBy { it.id }
    fun subject(id: String?) = id?.let(byId::get)
    fun assignment(id: String?) = assignments.find { it.id == id }
}
