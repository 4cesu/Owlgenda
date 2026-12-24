package com.owlgenda.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.owlgenda.data.Library
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

private const val WEEKS = 2L
private const val MAX_DOTS = 3
private val EAR = 30.dp

/** The owl's eyes and beak. It sleeps when nothing is due. */
@Composable
fun OwlFace(asleep: Boolean, size: Int, modifier: Modifier = Modifier) = Canvas(modifier.size(size.dp, (size * 0.52f).dp)) {
    val radius = this.size.width * 0.235f
    listOf(radius, this.size.width - radius).forEach { x ->
        val center = Offset(x, radius)
        drawCircle(Owl.eye, radius, center)
        if (asleep) {
            val half = radius * 0.5f
            drawArc(Owl.ink, 10f, 160f, false, Offset(x - half, radius - half * 0.8f), Size(half * 2, half * 1.4f), style = Stroke(radius * 0.17f, cap = StrokeCap.Round))
        } else {
            drawCircle(Owl.ink, radius * 0.52f, center)
        }
    }
    val middle = this.size.width / 2
    drawPath(
        Path().apply {
            moveTo(middle - radius * 0.42f, radius * 1.42f)
            lineTo(middle + radius * 0.42f, radius * 1.42f)
            lineTo(middle, radius * 2.15f)
            close()
        },
        Owl.beak,
    )
}

/** The icon come to life: the owl's belly is a calendar of this week and the next. */
@Composable
fun OwlCalendar(library: Library, today: LocalDate, onDay: (LocalDate) -> Unit) {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val days = (0 until WEEKS * 7).map(monday::plusDays)
    val open = library.assignments.filter { !it.isDone && it.date in days.first()..days.last() }.groupBy { it.date }
    val density = LocalDensity.current
    val ears = GenericShape { size, _ ->
        with(density) {
            val ear = EAR.toPx()
            val width = 64.dp.toPx()
            val round = 22.dp.toPx()
            moveTo(0f, 0f)
            lineTo(width, ear)
            lineTo(size.width - width, ear)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height - round)
            quadraticTo(size.width, size.height, size.width - round, size.height)
            lineTo(round, size.height)
            quadraticTo(0f, size.height, 0f, size.height - round)
            close()
        }
    }
    // The eyes reach above the page, so the page's shape is behind them instead of cutting them off.
    Column(
        Modifier.fillMaxWidth().background(Owl.page, ears).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        OwlFace(asleep = open.isEmpty(), size = 104)
        Row(Modifier.clearAndSetSemantics {}) {
            days.take(7).forEach { Text(dayName(it).take(1), Modifier.weight(1f), color = Owl.soft, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium) }
        }
        days.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                week.forEach { day ->
                    val due = open[day].orEmpty()
                    val label = longDate(day) + ", " + if (due.isEmpty()) "nothing due" else plural(due.size, "thing") + " due"
                    Column(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(if (day < today) Owl.page else Owl.cell)
                            .then(if (day == today) Modifier.border(2.dp, Owl.ink, RoundedCornerShape(10.dp)) else Modifier)
                            .clickable { onDay(day) }.clearAndSetSemantics { contentDescription = label; onClick("open this day") { onDay(day); true } },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            "${day.dayOfMonth}", color = if (day < today) Owl.soft else Owl.ink,
                            style = MaterialTheme.typography.titleSmall, fontWeight = if (day == today) FontWeight(600) else FontWeight(500),
                        )
                        Row(Modifier.heightIn(min = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            due.take(MAX_DOTS).forEach { item ->
                                val color = library.subject(item.subjectId)?.let { Owl.dots[it.color.mod(Owl.dots.size)] } ?: Owl.soft
                                Spacer(Modifier.size(7.dp).clip(CircleShape).background(color))
                            }
                        }
                    }
                }
            }
        }
    }
}
