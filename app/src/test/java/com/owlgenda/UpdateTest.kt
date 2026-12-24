package com.owlgenda

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.owlgenda.data.DeviceStore
import com.owlgenda.update.AppRelease
import com.owlgenda.update.Updater
import com.owlgenda.update.isNewer
import com.owlgenda.update.plainNotes

import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class UpdateTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val server = MockWebServer()
    private lateinit var updater: Updater
    private lateinit var settings: DeviceStore

    @Before
    fun start() {
        server.start()
        settings = DeviceStore(context)
        updater = Updater(context, settings, server.url("/latest").toString())
    }

    @After
    fun stop() = server.close()

    private fun reply(code: Int, body: String) = server.enqueue(MockResponse(code, headersOf(), body))

    private fun release(version: String, file: String = "Owlgenda.apk") = """{"tag_name":"v$version","body":"**New**\r\n- One `thing`",
        "assets":[{"name":"$file","size":5,"digest":"sha256:abc","browser_download_url":"https://x/$file"}]}"""

    @Test
    fun `a busy GitHub isn't blamed on the internet connection`() = kotlinx.coroutines.runBlocking {
        reply(403, "{}")
        updater.check()
        assertTrue(updater.status.value.problem!!.startsWith("Too many update checks"))
    }

    @Test
    fun `versions are compared as numbers`() {
        assertTrue(isNewer("0.1.10", "0.1.9"))
        assertTrue(isNewer("1.0", "0.9.9"))
        assertFalse(isNewer("0.1.4", "0.1.4"))
        assertFalse(isNewer("0.1", "0.1.0"))
        assertFalse(isNewer("0.1.3", "0.1.4"))
        assertFalse(isNewer("beta", "0.1.4"))
    }

    @Test
    fun `a newer version is offered with readable notes`() = runBlocking {
        reply(200, release("99.0.0"))
        assertEquals(AppRelease("99.0.0", "New\n•  One thing", "https://x/Owlgenda.apk", 5, "abc"), updater.check())
        assertEquals("Title", plainNotes("## Title"))
    }

    @Test
    fun `nothing is offered without a newer app file`() = runBlocking {
        reply(200, release(updater.installed))
        assertNull(updater.check())
        reply(200, release("99.0.0", "notes.txt"))
        assertNull(updater.check())
        reply(404, "")
        assertNull(updater.check())
        assertNull("no release yet isn't a problem", updater.status.value.problem)
    }

    @Test
    fun `coming back to the app offers what was found, until the user says later`() = runBlocking {
        reply(200, release("99.0.0"))
        updater.check()
        updater.checkQuietly()
        withTimeout(5_000) { updater.status.first { it.showing } }
        assertEquals("GitHub is asked once", 1, server.requestCount)
        updater.later()
        withTimeout(5_000) { settings.state.first { it.laterVersion == "99.0.0" } }
        updater.checkQuietly()
        delay(300)
        assertFalse(updater.status.value.showing)
    }

    @Test
    fun `a failed check says so and keeps what was found before`() = runBlocking {
        reply(200, release("99.0.0"))
        updater.check()
        reply(500, "")
        assertEquals("99.0.0", updater.check()?.version)
        reply(200, "not json")
        updater.check()
        assertNotNull(updater.status.value.problem)
    }

    @Test
    fun `only a complete and unchanged file is accepted`() = runBlocking {
        val good = AppRelease("9", "", server.url("/app").toString(), 5, "hello".encodeUtf8().sha256().hex())
        reply(200, "hello")
        assertEquals("hello", updater.download(good).readText())
        listOf("hell", "hello and more", "jello").forEach { body ->
            reply(200, body)
            assertThrows(body, IOException::class.java) { runBlocking { updater.download(good) } }
        }
        reply(404, "")
        assertThrows(IOException::class.java) { runBlocking { updater.download(good) } }
        Unit
    }
}
