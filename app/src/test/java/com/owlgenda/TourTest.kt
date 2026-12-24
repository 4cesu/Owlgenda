package com.owlgenda

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.WorkManager
import com.owlgenda.data.*
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Walks through the whole app at different screen sizes. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TourTest {
    @get:Rule(order = 0) val background = object : ExternalResource() {
        override fun before() {
            if (!WorkManager.isInitialized()) WorkManager.initialize(ApplicationProvider.getApplicationContext(), Configuration.Builder().build())
        }
    }
    @get:Rule(order = 1) val screen = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<OwlgendaApp>()

    @Before fun fill() = runBlocking {
        val quizzes = Category("q", "Quizzes", 60.0)
        val today = LocalDate.now()
        app.store.save(Subject("m", "Math", 0, "Ms. Reyes", "Room 1", (1..7).map { ClassTime(it, 540, 600) }, listOf(quizzes, Category("e", "Exams", 40.0))))
        app.store.save(Score("s", "m", "q", "Quiz 1", 18.0, 20.0, "$today"))
        app.store.save((0..3L).map { Assignment("a$it", "Task $it", "m", "${today.plusDays(it)}", "23:59", steps = listOf(Step("One", true), Step("Two")), notes = "Read this", links = listOf("https://example.com")) })
        app.store.save(Assignment("done", "Old", "m", "${today.minusDays(3)}", doneAt = "${LocalDateTime.now().minusDays(4)}"))
        app.device.change { it.copy(welcomed = true) }
        waitFor("Due next")
    }

    private fun waitFor(text: String) = screen.waitUntilAtLeastOneExists(hasText(text, substring = true) or hasContentDescription(text), 10_000)
    private fun tap(text: String) {
        waitFor(text)
        val all = screen.onAllNodes((hasText(text) or hasContentDescription(text)) and hasClickAction())
        val node = all[0]
        try { node.performScrollTo() } catch (_: AssertionError) { }
        node.performClick()
        screen.waitForIdle()
    }
    private fun back() { screen.runOnUiThread { screen.activity.onBackPressedDispatcher.onBackPressed() }; screen.waitForIdle() }

    private fun tour() {
        tap("Stats"); waitFor("Finished on time"); back()
        tap("Settings"); waitFor("Phone calendar")
        tap("Dark"); assertEquals(ThemeChoice.Dark, app.device.state.value.theme)
        screen.onNode(hasText("Import a school calendar file", substring = true) and hasClickAction()).performScrollTo().performClick(); waitFor("Choose a file"); back()
        back()
        tap("Assignments"); waitFor("Task 1"); tap("Search")
        tap("Calendar"); tap("Week"); tap("Month"); tap("Month after"); tap("Today")
        tap("Subjects"); waitFor("Monday")
        screen.onAllNodes(hasText("Math") and hasClickAction())[0].performClick(); waitFor("90%"); back()
        tap("Home"); waitFor("Due next")
        screen.onAllNodes(hasText("Task 0") and hasClickAction())[0].performScrollTo().performClick(); waitFor("Read this")
        tap("Edit"); waitFor("Save changes"); back()
        tap("Mark as done")
        screen.waitUntil(10_000) { app.store.library.value.assignment("a0")!!.isDone }
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun `small phone`() = tour()
    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") fun `phone on its side`() = tour()
    @Test @Config(qualifiers = "w673dp-h841dp-xhdpi") fun `unfolded foldable`() = tour()
    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi") fun `tablet`() = tour()

    @Test fun `adds an assignment by typing`() {
        tap("Add")
        screen.onNode(hasSetTextAction() and hasText("Such as", substring = true)).performTextInput("Math worksheet tomorrow 5pm")
        tap("Save assignment")
        screen.waitUntil(10_000) { app.store.library.value.assignments.any { it.title == "Worksheet" && it.subjectId == "m" && it.dueTime == "17:00" } }
    }

    @Test fun `makes a scale where 5 is the best, and keeps it when the phone turns`() {
        tap("Settings")
        screen.onNode(hasText("Grading scale") and hasClickAction()).performScrollTo().performClick()
        tap("5.0 is the best"); tap("Fill in the table")
        screen.activityRule.scenario.recreate()
        tap("Save scale")
        screen.waitUntil(10_000) { app.store.library.value.settings.scale.firstOrNull()?.label == "5.0" }
    }

    @Test fun `opens the assignment from a notification`() {
        screen.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(screen.activity, MainActivity.intent(app, "a1")) }
        waitFor("Read this")
        assertTrue(screen.onAllNodes(hasText("Task 1")).fetchSemanticsNodes().isNotEmpty())
    }
}
