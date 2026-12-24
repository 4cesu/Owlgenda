package com.owlgenda.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.owlgenda.MainActivity
import com.owlgenda.OwlgendaApp
import com.owlgenda.R
import com.owlgenda.data.Assignment
import com.owlgenda.data.Library
import com.owlgenda.logic.Group
import com.owlgenda.logic.grouped
import com.owlgenda.ui.nearDate
import com.owlgenda.ui.timeText
import java.time.LocalDateTime
import kotlinx.coroutines.flow.filter

private val SMALL = DpSize(110.dp, 60.dp)
private val WIDE = DpSize(220.dp, 60.dp)
private val TALL = DpSize(110.dp, 140.dp)
private val BIG = DpSize(220.dp, 140.dp)
private const val MAX_ROWS = 20

private val card = ColorProvider(Color(0xFFFFFFFF), Color(0xFF1A2D26))
private val ink = ColorProvider(Color(0xFF14261F), Color(0xFFE9F1EC))
private val soft = ColorProvider(Color(0xFF52645C), Color(0xFFA9BDB3))
private val due = ColorProvider(Color(0xFFB8431C), Color(0xFFFFA684))
private val main = ColorProvider(Color(0xFF1F5C4D), Color(0xFF8FD3BA))
private val onMain = ColorProvider(Color(0xFFFFFFFF), Color(0xFF0B2A20))

/** What is due next, on the home screen. */
class DueWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, TALL, BIG))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = (context.applicationContext as OwlgendaApp).store
        val first = store.current()
        // Watched from inside, because Android keeps a widget running for a while without starting over.
        val saved = store.library.filter { it.loaded }
        provideContent {
            val library by saved.collectAsState(first)
            Content(library, LocalDateTime.now())
        }
    }
}

class DueWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = DueWidget()
}

@Composable
private fun Content(library: Library, now: LocalDateTime) {
    val context = LocalContext.current
    val size = LocalSize.current
    val open = (grouped(library.assignments, now) - Group.Done).values.flatten()
    Column(GlanceModifier.fillMaxSize().background(card).cornerRadius(24.dp).padding(12.dp).clickable(actionStartActivity(MainActivity.intent(context)))) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (open.isEmpty()) "Nothing due" else if (size.width >= WIDE.width) "Due next" else "${open.size} due",
                GlanceModifier.defaultWeight(), TextStyle(ink, 16.sp, FontWeight.Bold), maxLines = 1,
            )
            Box(GlanceModifier.size(48.dp).clickable(actionStartActivity(MainActivity.newIntent(context))), Alignment.Center) {
                Box(GlanceModifier.size(36.dp).background(main).cornerRadius(12.dp), Alignment.Center) {
                    Image(ImageProvider(R.drawable.ic_add), "Add an assignment", GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(onMain))
                }
            }
        }
        if (size.height >= TALL.height) LazyColumn(GlanceModifier.fillMaxSize()) { items(open.take(MAX_ROWS)) { Line(it, library, now, size.width >= WIDE.width) } }
        else open.firstOrNull()?.let { Line(it, library, now, size.width >= WIDE.width) }
    }
}

@Composable
private fun Line(item: Assignment, library: Library, now: LocalDateTime, wide: Boolean) {
    val day = nearDate(item.date, now.toLocalDate())
    val time = listOfNotNull(day, item.time?.let(::timeText)).joinToString(" ")
    val urgent = item.date <= now.toLocalDate()
    val about = listOfNotNull(library.subject(item.subjectId)?.name, if (wide) null else time).joinToString(", ")
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 6.dp).clickable(actionStartActivity(MainActivity.intent(LocalContext.current, item.id))), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            Text(item.title, style = TextStyle(ink, 14.sp, FontWeight.Medium), maxLines = 1)
            if (about.isNotEmpty()) Text(about, style = TextStyle(if (urgent && !wide) due else soft, 12.sp), maxLines = 1)
        }
        if (wide) {
            Spacer(GlanceModifier.width(8.dp))
            Text(time, style = TextStyle(if (urgent) due else soft, 12.sp, FontWeight.Medium), maxLines = 1)
        }
    }
}
