package com.owlgenda

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.WorkManager
import com.owlgenda.data.*
import com.owlgenda.notify.Reminders
import com.owlgenda.notify.RestartReceiver
import com.owlgenda.notify.Snooze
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
        // Not a touch, because a message at the bottom may be over the button for a moment.
        node.performSemanticsAction(SemanticsActions.OnClick)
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

    private fun type(label: String, text: String) {
        val field = screen.onAllNodes(hasSetTextAction() and hasText(label, substring = true))[0]
        try { field.performScrollTo() } catch (_: AssertionError) { }
        field.performTextInput(text)
        screen.waitForIdle()
    }
    private fun until(check: (Library) -> Boolean) = screen.waitUntil(10_000) { check(app.store.library.value) }

    @Test fun `makes a subject, adds a score and deletes it again`() {
        tap("Subjects"); tap("Add a subject")
        tap("Save subject"); waitFor("Give it a name")
        type("Name", "Art"); type("Teacher", "Mr. Tan"); tap("Red"); tap("Add a class"); tap("Tue")
        tap("9:00 AM"); waitFor("Starts at"); tap("Cancel")
        tap("Use an example"); tap("Add a part"); tap("Save subject"); waitFor("Give every part a weight")
        type("Weight", "5"); screen.onAllNodes(hasContentDescription("Remove ") and hasClickAction())[0].performScrollTo().performClick()
        tap("Save subject")
        until { l -> l.subjects.any { it.name == "Art" && it.classes.single().day == 2 && it.categories.size == 3 } }
        screen.onAllNodes(hasText("Art") and hasClickAction())[0].performClick()
        tap("Add a score"); type("Points", "18"); type("Out of", "20"); tap("Save")
        until { it.scores.size == 2 }
        waitFor("90%")
        tap("Edit subject"); tap("Delete subject"); tap("Delete")
        until { l -> l.subjects.size == 1 && l.scores.size == 1 }
    }

    @Test fun `repeats work, then changes and deletes the later ones`() {
        tap("Add"); type("Such as", "Weekly quiz tomorrow 9am"); tap("Add a step"); type("Step 1", "Study"); type("Add a link", "example.com")
        screen.onAllNodes(hasText("Add") and hasClickAction() and isEnabled())[0].performScrollTo().performClick()
        val day = LocalDate.now().plusDays(1).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)
        tap(day); tap("Save assignment")
        until { l -> l.assignments.count { it.title == "Weekly quiz" } > 10 }
        val first = app.store.library.value.assignments.filter { it.title == "Weekly quiz" }.minBy { it.dueDate }
        assertEquals(listOf("https://example.com"), first.links)
        screen.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(screen.activity, MainActivity.intent(app, first.id)) }
        tap("Edit"); type("Notes", "Chapter 1"); tap("Save changes"); tap("This and later ones")
        until { l -> l.assignments.count { it.notes == "Chapter 1" } > 10 }
        waitFor("Chapter 1")
        tap("Snooze or delete"); tap("Remind me in 1 hour")
        until { l -> l.assignment(first.id)?.snoozedUntil != null }
        tap("Snooze or delete"); tap("Delete"); tap("This and later ones")
        until { l -> l.assignments.none { it.title == "Weekly quiz" } }
        tap("Undo")
        until { l -> l.assignments.count { it.title == "Weekly quiz" } > 10 }
    }

    @Test fun `the buttons on a reminder snooze and finish`() {
        Reminders.snoozeIntent(app, "a1", Snooze.Tomorrow).send()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        until { it.assignment("a1")?.snoozedUntil == "${LocalDate.now().plusDays(1)}T08:00" }
        Reminders.doneIntent(app, "a1").send()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        until { it.assignment("a1")!!.isDone }
        app.sendBroadcast(android.content.Intent(app, RestartReceiver::class.java).setAction(android.content.Intent.ACTION_MY_PACKAGE_REPLACED))
        screen.waitForIdle()
    }

    @Test fun `Home goes back home after opening a day from its calendar`() {
        repeat(2) {
            screen.onAllNodes(hasContentDescription("thing due", substring = true) and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
            screen.waitForIdle()
            waitFor("Month after")
            tap("Home"); waitFor("Due next")
        }
        tap("Calendar"); waitFor("Month after")
        tap("Home"); waitFor("Due next")
    }

    @Test fun `opens the assignment from a notification`() {
        screen.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(screen.activity, MainActivity.intent(app, "a1")) }
        waitFor("Read this")
        assertTrue(screen.onAllNodes(hasText("Task 1")).fetchSemanticsNodes().isNotEmpty())
    }
}
