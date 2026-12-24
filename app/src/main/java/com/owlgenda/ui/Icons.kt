package com.owlgenda.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The app's own line icons, drawn on a 24 grid with one stroke weight. */
object Icons {
    val Home = icon("Home", "M4 11l8-7 8 7v9H4z")
    val List = icon("List", "M4 7l2 2 3-4M4 16l2 2 3-4M13 7h7M13 16h7")
    val Calendar = icon("Calendar", "M4 6h16v14H4zM4 11h16M8 3v5M16 3v5")
    val Book = icon("Book", "M12 6C9 4 6 4 3 5v14c3-1 6-1 9 1c3-2 6-2 9-1V5c-3-1-6-1-9 1zM12 6v14")
    val Settings = icon(
        "Settings",
        "M4 7h9M19 7h1M4 17h1M11 17h9M13.4 7a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0-5.2 0M5.4 17a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0-5.2 0",
    )
    val Stats = icon("Stats", "M5 20v-7M12 20V5M19 20v-10")
    val Search = icon("Search", "M4 10.5a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0-13 0M15.5 15.5L20 20")
    val Back = icon("Back", "M15 5l-7 7 7 7")
    val Next = icon("Next", "M9 5l7 7-7 7")
    val Close = icon("Close", "M6 6l12 12M18 6L6 18")
    val Add = icon("Add", "M12 5v14M5 12h14")
    val Edit = icon("Edit", "M5 19l1-4L16 5l3 3L9 18z")
    val Delete = icon("Delete", "M5 7h14M10 4h4M7 7l1 13h8l1-13")
    val Check = icon("Check", "M5 12.5l4.5 4.5L19 7.5")
    val Clock = icon("Clock", "M4 12a8 8 0 1 0 16 0a8 8 0 1 0-16 0M12 7.5V12l3 2")
    val More = icon("More", "M12 5.5v.01M12 12v.01M12 18.5v.01")

    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(path),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()
}
