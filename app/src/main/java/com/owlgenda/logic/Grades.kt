package com.owlgenda.logic

import com.owlgenda.data.Category
import com.owlgenda.data.ScaleRow
import com.owlgenda.data.Score
import com.owlgenda.data.Subject
import kotlin.math.abs

/** @param percent null when there are no scores yet. */
data class CategoryGrade(val category: Category, val percent: Double?)

/** @param isPartial true when a category has no scores yet, so the grade is only "so far". */
data class Grade(val percent: Double?, val categories: List<CategoryGrade>, val isPartial: Boolean, val weightsAddUp: Boolean)

/**
 * Points are added up inside a category, then categories count by weight.
 * Categories without scores are left out and the others are scaled up to fill the gap.
 */
fun gradeOf(subject: Subject, scores: List<Score>): Grade {
    val byCategory = scores.filter { it.subjectId == subject.id }.groupBy { it.categoryId }
    val categories = subject.categories.map { category ->
        val own = byCategory[category.id].orEmpty()
        val outOf = own.sumOf { it.outOf }
        CategoryGrade(category, if (outOf > 0) own.sumOf { it.points } / outOf * 100 else null)
    }
    val counted = categories.filter { it.percent != null && it.category.weight > 0 }
    val weight = counted.sumOf { it.category.weight }
    return Grade(
        percent = if (weight > 0) counted.sumOf { it.percent!! * it.category.weight } / weight else null,
        categories = categories,
        isPartial = counted.size < categories.count { it.category.weight > 0 },
        weightsAddUp = abs(subject.categories.sumOf { it.weight } - 100) < 0.01,
    )
}

/** The school's own grade for a percent, or null when no row fits. */
fun onScale(percent: Double, scale: List<ScaleRow>): String? =
    scale.filter { percent + 1e-9 >= it.from }.maxByOrNull { it.from }?.label

private const val MAX_ROWS = 100

/**
 * Fills in a school's scale, whether the best grade is the highest number (5.0) or the lowest (1.0).
 * The percents from [passPercent] to 100 are split evenly between the passing grades. Returns null when the numbers don't fit together.
 */
fun makeScale(best: Double, passing: Double, passPercent: Double, step: Double, failing: String): List<ScaleRow>? {
    if (step <= 0 || best == passing || passPercent <= 0 || passPercent >= 100) return null
    val steps = Math.round(abs(best - passing) / step).toInt()
    if (steps !in 1..MAX_ROWS) return null
    val decimals = if (step * 10 % 1 < 1e-9) 1 else 2
    val passed = (steps downTo 0).map { i ->
        val grade = passing + (best - passing) * i / steps
        val from = passPercent + (100 - passPercent) * i / (steps + 1)
        ScaleRow(Math.round(from * 100) / 100.0, String.format(java.util.Locale.ENGLISH, "%.${decimals}f", grade))
    }
    return passed + ScaleRow(0.0, failing.trim().ifEmpty { "Failed" })
}
