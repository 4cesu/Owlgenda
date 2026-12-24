package com.owlgenda

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.owlgenda.data.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DataTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, ItemDb::class.java).allowMainThreadQueries().build()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var clock = 1_000L
    private val store = Store(db, scope) { clock }
    private val photos = File(context.filesDir, "photos").apply { mkdirs() }
    private val backup = Backup(store, db.dao(), photos, context.cacheDir)
    private val work = Assignment(id = "a", title = "Essay", dueDate = "2027-01-11", subjectId = "s")

    @After fun stop() { scope.cancel(); db.close() }

    @Test fun `saves, reads back and deletes with a mark`() = runBlocking {
        store.save(work)
        assertEquals(work, store.current().assignment("a"))
        store.delete(ASSIGNMENT, listOf("a"))
        assertNull(store.current().assignment("a"))
        assertTrue(db.dao().find(ASSIGNMENT, "a")!!.deleted)
    }

    @Test fun `a change is always newer, even when the clock went back`() = runBlocking {
        store.save(work)
        clock = 500
        store.save(work.copy(title = "New"))
        assertEquals(1_001, db.dao().find(ASSIGNMENT, "a")!!.updatedAt)
    }

    @Test fun `deleting a subject keeps its work but not its scores`() = runBlocking {
        store.save(work)
        store.save(Subject(id = "s", name = "English"))
        store.save(Score(id = "x", subjectId = "s", categoryId = "c", title = "", points = 1.0, outOf = 2.0, date = "2027-01-01"))
        store.deleteSubject("s")
        val library = store.current()
        assertNull(library.assignments.single().subjectId)
        assertTrue(library.subjects.isEmpty() && library.scores.isEmpty())
    }

    @Test fun `a damaged record is skipped and the rest still opens`() {
        val good = Item(ASSIGNMENT, "a", AppJson.encodeToString(work), 1)
        val library = libraryOf(listOf(good, Item(ASSIGNMENT, "b", "nonsense", 1), Item(ASSIGNMENT, "c", good.data.replace("2027-01-11", "someday"), 1), Item("later", "d", "{}", 1)))
        assertEquals(listOf(work), library.assignments)
    }

    @Test fun `a backup brings everything back, photos too`() = runBlocking {
        val name = "${newId()}.jpg"
        File(photos, name).writeText("picture")
        store.save(work.copy(photos = listOf(name)))
        store.save(Settings(busyCount = 5))
        val file = ByteArrayOutputStream().also { backup.write(it) }.toByteArray()
        File(photos, name).delete()
        store.delete(ASSIGNMENT, listOf("a"))
        store.save(Assignment(id = "other", title = "Other", dueDate = "2027-01-12"))
        val ready = backup.read(ByteArrayInputStream(file))
        assertEquals("nothing changes before the user agrees", "Other", store.current().assignments.single().title)
        backup.restore(ready)
        assertEquals(listOf("a"), store.current().assignments.map { it.id })
        assertEquals(5, store.current().settings.busyCount)
        assertEquals("picture", File(photos, name).readText())
    }

    private fun zip(vararg files: Pair<String, String>) = ByteArrayInputStream(
        ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip -> files.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) } } }.toByteArray(),
    )

    @Test fun `refuses files that aren't a good backup`() {
        listOf(
            ByteArrayInputStream("hello".toByteArray()), zip("x.txt" to "x"), zip("owlgenda.json" to "{"),
            zip("owlgenda.json" to """{"app":"other","format":1,"items":[]}"""), zip("owlgenda.json" to """{"app":"owlgenda","format":99,"items":[]}"""),
            zip("owlgenda.json" to """{"app":"owlgenda","format":1,"items":[]}"""),
        ).forEach { assertThrows(BackupError::class.java) { backup.read(it) } }
    }

    @Test fun `a hostile file name can't leave the photo folder`() {
        val item = AppJson.encodeToString(AppJson.encodeToString(work))
        val ready = backup.read(zip("owlgenda.json" to """{"app":"owlgenda","format":1,"items":[{"kind":"assignment","id":"a","data":$item}]}""", "photos/../../evil.jpg" to "x"))
        assertTrue(ready.photos.listFiles()!!.isEmpty())
    }

    @Test fun `unsafe photo names, links and mismatched records are dropped`() {
        val photo = "${newId()}.jpg"
        val bad = work.copy(photos = listOf("../databases/owlgenda.db", photo), links = listOf("file:///data/x", "intent://x", "https://example.com"))
        val read = readItem(Item(ASSIGNMENT, "a", AppJson.encodeToString(bad), 1)) as Assignment
        assertEquals(listOf(photo), read.photos)
        assertEquals(listOf("https://example.com"), read.links)
        assertNull(readItem(Item(ASSIGNMENT, "other", AppJson.encodeToString(work), 1)))
        assertThrows(IllegalArgumentException::class.java) { Photos(context).file("../x.jpg") }
    }

    @Test fun `values that would break the app are refused`() {
        fun refused(kind: String, id: String, data: String) = assertNull(data, readItem(Item(kind, id, data, 1)))
        refused(ASSIGNMENT, "a/b", AppJson.encodeToString(work.copy(id = "a/b")))
        refused(ASSIGNMENT, "a", AppJson.encodeToString(work.copy(dueDate = "+999999999-01-01")))
        refused(ASSIGNMENT, "a", AppJson.encodeToString(work.copy(reminders = listOf(-5))))
        refused(SETTINGS, "settings", AppJson.encodeToString(Settings(reminders = listOf(Int.MAX_VALUE))))
        refused(SUBJECT, "s", AppJson.encodeToString(Subject(id = "s", name = "x", classes = listOf(ClassTime(1, 100_000, 100_060)))))
        val huge = AppJson.encodeToString(AppJson.encodeToString(work.copy(notes = "x".repeat(300_000))))
        assertThrows(BackupError::class.java) { backup.read(zip("owlgenda.json" to """{"app":"owlgenda","format":1,"items":[{"kind":"assignment","id":"a","data":$huge}]}""")) }
        assertFalse("nothing is left behind", File(context.cacheDir, "restore").exists())
    }

    @Test fun `phone settings are remembered`() {
        DeviceStore(context).change { it.copy(calendarId = 7, theme = ThemeChoice.Dark) }
        assertEquals(7L, DeviceStore(context).state.value.calendarId)
        assertEquals(ThemeChoice.Dark, DeviceStore(context).state.value.theme)
    }
}
