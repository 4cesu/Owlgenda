package com.owlgenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.owlgenda.data.Library
import com.owlgenda.logic.WeekCount
import com.owlgenda.logic.statsOf

private const val BAR_HEIGHT = 120

@Composable
fun StatsScreen(library: Library, back: () -> Unit) {
    val stats = statsOf(library.assignments, rememberNow())
    Page {
        TopRow("Stats", back)
        if (stats.onTimePercent == null) return@Page EmptyNote("Nothing to count yet", "Finish an assignment and your progress shows up here.")
        SettingRow("On time in a row", "Best so far: ${stats.best}") { Text("${stats.streak}", style = MaterialTheme.typography.headlineSmall) }
        HorizontalDivider(color = palette.line)
        SettingRow("Finished on time", "Late and missed work counts against this") { Text("${stats.onTimePercent}%", style = MaterialTheme.typography.headlineSmall) }
        Heading("Finished each week")
        Weeks(stats.weeks)
        Heading("Work in each subject")
        stats.perSubject.forEach { (id, count) ->
            val subject = library.subject(id)
            SettingRow(subject?.name ?: "No subject", plural(count, "assignment")) { subject?.let { SubjectMark(it, size = 18) } }
            HorizontalDivider(color = palette.line)
        }
    }
}

/** On-time work fills a bar, late work sits on top in orange. Every number is also written. */
@Composable
private fun Weeks(weeks: List<WeekCount>) {
    val most = weeks.maxOf { it.onTime + it.late }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        weeks.forEach { week ->
            val label = "Week of ${shortDate(week.monday)}: ${week.onTime} on time, ${week.late} late"
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${week.onTime + week.late}", style = MaterialTheme.typography.labelMedium)
                if (week.late > 0) Spacer(Modifier.fillMaxWidth().height((BAR_HEIGHT * week.late / most).dp).background(palette.due, RoundedCornerShape(6.dp)))
                Spacer(Modifier.fillMaxWidth().height(maxOf(BAR_HEIGHT * week.onTime / most, 3).dp).background(if (week.onTime > 0) palette.main else palette.line, RoundedCornerShape(6.dp)))
                Text("${week.monday.dayOfMonth}/${week.monday.monthValue}", color = palette.soft, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        SoftText("Green is on time")
        SoftText("Orange is late")
    }
}
