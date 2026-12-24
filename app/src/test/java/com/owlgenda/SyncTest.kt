package com.owlgenda

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.owlgenda.cloud.*
import com.owlgenda.data.*
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Two phones and one account, against a pretend server with the same rules as supabase/migrations. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SyncTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var time = 1_800_000_000_000L
    private val cloud = FakeCloud()
    private val server = MockWebServer().apply { dispatcher = cloud }
    private val phones = mutableListOf<Phone>()

    private inner class Phone {
        val db = Room.inMemoryDatabaseBuilder(context, ItemDb::class.java).allowMainThreadQueries().build()
        val box = object : SecretBox {
            override fun lock(text: String) = text.reversed()
            override fun unlock(locked: String) = locked.reversed()
        }
        val name = UUID.randomUUID().toString()
        var cleaned = 0
        val account = AccountStore(context, box, name)
        val sync = Sync(db, account, CloudApi(server.url("/").toString().trimEnd('/')) { time }, { cleaned++ }) { time }
        val store = Store(db, scope) { time }

        init { phones += this }

        suspend fun titles() = store.current().assignments.map { it.title }.toSet()
        suspend fun signIn(user: String = "sam") = assertEquals(SyncResult.Done, sync.signIn(user, "nonce"))
        suspend fun sync() = assertEquals(SyncResult.Done, sync.sync())
    }

    private fun work(id: String, title: String = id) = Assignment(id = id, title = title, dueDate = "2027-01-11")

    @Before fun start() = server.start()

    @After fun stop() {
        scope.cancel()
        phones.forEach { it.db.close() }
        server.close()
    }

    @Test fun `everything follows the user to a new phone`() = runBlocking {
        val old = Phone()
        old.store.save(List(620) { work("a$it") })
        old.store.save(Subject(id = "s", name = "English"))
        old.store.save(Score(id = "x", subjectId = "s", categoryId = "c", title = "Quiz", points = 8.5, outOf = 10.0, date = "2027-01-01"))
        old.store.save(old.store.current().settings.copy(reminders = listOf(30)))
        old.signIn()
        assertEquals(0, old.sync.unsent())

        val new = Phone().apply { signIn() }
        val (a, b) = old.store.current() to new.store.current()
        assertEquals(a.assignments.toSet(), b.assignments.toSet())
        assertEquals(a.subjects, b.subjects)
        assertEquals(a.scores, b.scores)
        assertEquals(a.settings, b.settings)
        assertEquals("sam@example.com", new.sync.account.value!!.email)
        val sent = cloud.saves
        new.sync()
        assertEquals("nothing new, so nothing is sent", sent, cloud.saves)
    }

    @Test fun `the newest edit wins and deleting works across phones`() = runBlocking {
        val a = Phone()
        a.store.save(listOf(work("a", "Old"), work("gone")))
        a.signIn()
        val b = Phone().apply { signIn() }
        time += 1000
        a.store.save(work("a", "From A"))
        time += 1000
        b.store.save(work("a", "From B"))
        b.store.delete(ASSIGNMENT, listOf("gone"))
        listOf(b, a, b).forEach { it.sync() }
        listOf(a, b).forEach { assertEquals(setOf("From B"), it.titles()); assertEquals(0, it.sync.unsent()) }
    }

    @Test fun `an older edit online doesn't undo a newer one here`() = runBlocking {
        val a = Phone().apply { store.save(work("a", "Old")); signIn() }
        val b = Phone().apply { signIn() }
        time += 1000
        a.store.save(work("a", "Earlier"))
        time += 1000
        b.store.save(work("a", "Later"))
        a.sync()
        b.sync()
        a.sync()
        assertEquals(setOf("Later"), a.titles() + b.titles())
    }

    @Test fun `a phone with a slow clock still sends its edits`() = runBlocking {
        val a = Phone().apply { store.save(work("a", "Old")); signIn() }
        val b = Phone().apply { signIn() }
        time -= 600_000
        b.store.save(work("a", "New"))
        b.sync()
        a.sync()
        assertEquals(setOf("New"), a.titles())
    }

    @Test fun `another person's work is never added to an account without asking`() = runBlocking {
        val phone = Phone()
        phone.store.save(work("sams"))
        phone.signIn("sam")
        phone.sync.signOut(removeWork = false)

        assertEquals(SyncResult.NeedsChoice, phone.sync.signIn("kim", "nonce"))
        assertTrue(phone.sync.status.value.choosing)
        phone.sync.choose(null)
        assertNull("cancelled", phone.sync.account.value)
        assertEquals("nothing reached Kim", 0, cloud.sizeOf("kim"))

        phone.sync.signIn("kim", "nonce")
        assertEquals(SyncResult.Done, phone.sync.choose(removeWork = true))
        assertTrue(phone.titles().isEmpty())
        assertEquals(1, phone.cleaned)
        assertEquals(0 to 1, cloud.sizeOf("kim") to cloud.sizeOf("sam"))

        phone.store.save(work("kims"))
        phone.sync()
        phone.sync.signOut(removeWork = false)
        phone.signIn("kim")
        assertEquals("the same person isn't asked", 1, cloud.sizeOf("kim"))
    }

    @Test fun `a new phone takes over the account's settings, and later changes still sync`() = runBlocking {
        val old = Phone().apply { store.save(Settings(reminders = listOf(30))); signIn() }
        time += 1000
        val new = Phone().apply { store.save(Settings(busyCount = 5)); signIn() }
        assertEquals(Settings(reminders = listOf(30)), new.store.current().settings)
        new.store.save(Settings(reminders = listOf(45)))
        new.sync()
        old.sync()
        assertEquals(listOf(45), old.store.current().settings.reminders)
        val first = Phone().apply { store.save(Settings(busyCount = 4)); signIn("kim") }
        assertEquals("settings reach an empty account", 1 to 0, cloud.sizeOf("kim") to first.sync.unsent())
    }

    @Test fun `what one person deleted stays in the other person's account`() = runBlocking {
        Phone().apply { store.save(work("shared")); signIn("kim") }
        val phone = Phone().apply { store.save(listOf(work("shared"), work("a"))); signIn("sam") }
        time += 1000
        phone.store.delete(ASSIGNMENT, listOf("shared"))
        phone.sync()
        phone.sync.signOut(removeWork = false)
        phone.sync.signIn("kim", "nonce")
        phone.sync.choose(removeWork = false)
        assertEquals(setOf("shared", "a"), phone.titles())
    }

    @Test fun `an expired sign-in renews itself and an ended one signs out but keeps the work`() = runBlocking {
        val phone = Phone().apply { store.save(work("a")); signIn() }
        assertEquals("the sign-in survives closing the app", phone.sync.account.value, AccountStore(context, phone.box, phone.name).account.value)
        time += 2 * 3_600_000
        phone.sync()
        assertEquals(1, cloud.renewals)
        cloud.revokeAccess()
        phone.sync()
        assertEquals("a refused pass is renewed too", 2, cloud.renewals)

        cloud.revokeEverything()
        assertEquals(SyncResult.SignedOut, phone.sync.sync())
        assertNull(phone.sync.account.value)
        assertNotNull(phone.sync.status.value.problem)
        assertEquals(setOf("a"), phone.titles())
    }

    @Test fun `without internet changes wait and one bad item doesn't block the rest`() = runBlocking {
        val phone = Phone().apply { signIn() }
        phone.store.save(listOf(work("a"), work("b", "REFUSED")))
        cloud.broken = true
        assertEquals(SyncResult.Failed, phone.sync.sync())
        assertEquals(2, phone.sync.unsent())
        cloud.broken = false
        assertEquals(SyncResult.Failed, phone.sync.sync())
        assertEquals("only the refused one is left", 1, phone.sync.unsent())
        server.close()
        assertEquals(SyncResult.Offline, phone.sync.sync())
        assertNotNull("still signed in", phone.sync.account.value)
    }

    @Test fun `signing out can keep or remove the work and deleting empties the cloud`() = runBlocking {
        val phone = Phone().apply { store.save(work("a")); signIn() }
        phone.sync.signOut(removeWork = true)
        assertTrue(phone.titles().isEmpty())
        assertNull(phone.account.session())
        assertEquals("nothing was deleted online", 1, cloud.sizeOf("sam"))
        phone.signIn()
        assertEquals("the work comes back", setOf("a"), phone.titles())
        phone.sync.signOut(removeWork = false)
        phone.signIn()
        assertEquals(SyncResult.Done, phone.sync.deleteAccount())
        assertEquals(0, cloud.sizeOf("sam"))
        assertEquals(setOf("a"), phone.titles())
        assertNull(phone.sync.account.value)
        phone.signIn("sam-again")
        assertEquals("a fresh start asks nothing", 1, cloud.sizeOf("sam-again"))
    }
}

/** Same rules as the real table: newest wins, every change gets the next number, pages of 500. */
private class FakeCloud : Dispatcher() {
    private val accounts = mutableMapOf<String, MutableMap<String, JSONObject>>()
    private var seq = 0L
    private var count = 0
    private val passes = mutableMapOf<String, String>()
    private val renewable = mutableMapOf<String, String>()
    var broken = false
    var renewals = 0
    var saves = 0

    fun sizeOf(user: String) = accounts[user]?.size ?: 0

    fun revokeAccess() = passes.clear()

    fun revokeEverything() {
        passes.clear()
        renewable.clear()
    }

    private fun answer(code: Int, body: String = "") = MockResponse.Builder().code(code).body(body).build()

    @Synchronized
    override fun dispatch(request: RecordedRequest): MockResponse {
        val body = request.body?.utf8().orEmpty()
        val path = request.url.encodedPath
        if (path == "/auth/v1/token") {
            val user = if (request.url.queryParameter("grant_type") == "refresh_token") {
                renewals++
                // Each renewal works once.
                renewable.remove(JSONObject(body).getString("refresh_token")) ?: return answer(400)
            } else {
                JSONObject(body).getString("id_token")
            }
            count++
            passes["Bearer access$count"] = user
            renewable["refresh$count"] = user
            return answer(200, """{"access_token":"access$count","refresh_token":"refresh$count","expires_in":3600,"user":{"id":"$user","email":"$user@example.com"}}""")
        }
        if (broken) return answer(500)
        if (path == "/auth/v1/logout") return answer(204)
        val user = passes[request.headers["Authorization"]] ?: return answer(401)
        val rows = accounts.getOrPut(user) { linkedMapOf() }
        return when {
            path.endsWith("/rpc/delete_account") -> answer(204).also { rows.clear() }
            request.method == "GET" -> {
                val after = request.url.queryParameter("seq")!!.removePrefix("gt.").toLong()
                answer(200, JSONArray(rows.values.filter { it.getLong("seq") > after }.sortedBy { it.getLong("seq") }.take(500)).toString())
            }
            else -> save(rows, JSONArray(body))
        }
    }

    private fun save(rows: MutableMap<String, JSONObject>, items: JSONArray): MockResponse {
        saves++
        val all = List(items.length(), items::getJSONObject)
        if (all.any { it.toString().contains("REFUSED") }) return answer(400)
        all.forEach { item ->
            val key = item.getString("kind") + item.getString("id")
            val mine = rows[key]
            if (mine == null || item.getLong("updated_at") > mine.getLong("updated_at")) rows[key] = item.put("seq", ++seq)
        }
        return answer(201)
    }
}
