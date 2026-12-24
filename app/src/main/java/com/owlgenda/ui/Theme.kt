package com.owlgenda.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.owlgenda.R
import com.owlgenda.data.ThemeChoice

/** The approved colours, from section 5 of plan.md and design/mockups.html. */
data class Palette(
    val background: Color, val card: Color, val text: Color, val soft: Color, val line: Color,
    val main: Color, val onMain: Color, val tint: Color, val due: Color, val dueTint: Color,
    val header: Color, val subjects: List<Color>, val isDark: Boolean,
)

private val Light = Palette(
    Color(0xFFF2F6F3), Color(0xFFFFFFFF), Color(0xFF14261F), Color(0xFF52645C), Color(0xFFD9E3DD),
    Color(0xFF1F5C4D), Color(0xFFFFFFFF), Color(0xFFDCEBE4), Color(0xFFB8431C), Color(0xFFFCE6DC), Color(0xFF1F5C4D),
    listOf(0xFF2F6FDE, 0xFF2E8B57, 0xFFA8509B, 0xFFC4552D, 0xFF9A7400, 0xFF1B8A9C, 0xFFC93A5B, 0xFF6A5ACD).map(::Color), false,
)
private val Dark = Palette(
    Color(0xFF0F1D18), Color(0xFF1A2D26), Color(0xFFE9F1EC), Color(0xFFA9BDB3), Color(0xFF2C443A),
    Color(0xFF8FD3BA), Color(0xFF0B2A20), Color(0xFF24433A), Color(0xFFFFA684), Color(0xFF4A2718), Color(0xFF16443A),
    listOf(0xFF7FAAF5, 0xFF6CCB94, 0xFFDC8FD0, 0xFFF08F68, 0xFFE0BA4C, 0xFF67C5D5, 0xFFF38AA2, 0xFFABA0F2).map(::Color), true,
)
val SUBJECT_COLORS = listOf("Blue", "Green", "Purple", "Orange", "Gold", "Teal", "Red", "Violet")

/** The owl's page looks the same in both themes, like the icon. */
object Owl {
    val page = Color(0xFFFFF6E0)
    val ink = Color(0xFF173F36)
    val soft = Color(0xFF4D6A60)
    val cell = Color(0xFFE3EBDD)
    val eye = Color(0xFFF4B13E)
    val beak = Color(0xFFE4653A)
    val dots = Light.subjects
}

val LocalPalette = staticCompositionLocalOf { Light }
val palette: Palette @Composable get() = LocalPalette.current

@OptIn(ExperimentalTextApi::class)
private val Lexend = FontFamily(
    listOf(400, 500, 600).map { Font(R.font.lexend, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

private val OwlgendaType = Typography().run {
    fun TextStyle.at(size: Int, line: Int, weight: Int = 400) =
        copy(fontFamily = Lexend, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp)
    copy(
        displaySmall = displaySmall.at(40, 46, 600),
        headlineMedium = headlineMedium.at(26, 32, 600),
        headlineSmall = headlineSmall.at(22, 28, 600),
        titleLarge = titleLarge.at(20, 26, 600),
        titleMedium = titleMedium.at(17, 23, 600),
        titleSmall = titleSmall.at(15, 21, 500),
        bodyLarge = bodyLarge.at(16, 23),
        bodyMedium = bodyMedium.at(15, 21),
        bodySmall = bodySmall.at(14, 19),
        labelLarge = labelLarge.at(15, 20, 600),
        labelMedium = labelMedium.at(13, 17, 500),
        labelSmall = labelSmall.at(12, 16, 500),
    )
}

@Composable
fun OwlgendaTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val dark = choice == ThemeChoice.Dark || (choice == ThemeChoice.Phone && isSystemInDarkTheme())
    val p = if (dark) Dark else Light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(
            colorScheme = base.copy(
                primary = p.main, onPrimary = p.onMain, primaryContainer = p.tint, onPrimaryContainer = p.text,
                secondary = p.main, onSecondary = p.onMain, secondaryContainer = p.tint, onSecondaryContainer = p.text,
                tertiary = p.due, onTertiary = p.onMain, tertiaryContainer = p.dueTint, onTertiaryContainer = p.due,
                background = p.background, onBackground = p.text, surface = p.background, onSurface = p.text,
                surfaceVariant = p.tint, onSurfaceVariant = p.soft,
                surfaceContainerLowest = p.card, surfaceContainerLow = p.card, surfaceContainer = p.card,
                surfaceContainerHigh = p.card, surfaceContainerHighest = p.tint,
                outline = p.soft, outlineVariant = p.line, error = p.due, onError = p.onMain,
                inverseSurface = Owl.ink, inverseOnSurface = Color.White, inversePrimary = Owl.eye,
            ),
            typography = OwlgendaType,
            content = content,
        )
    }
}
