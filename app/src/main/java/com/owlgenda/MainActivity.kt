package com.owlgenda

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.owlgenda.cloud.SyncWorker
import com.owlgenda.notify.Notices
import com.owlgenda.ui.OwlgendaUi
import com.owlgenda.ui.clock24
import com.owlgenda.update.UpdateWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val OPEN = "open"
private const val NEW = "new"
private const val MAX_SHARED = 10_000

/** Something outside the app asked for a screen. */
sealed interface Request {
    data class Open(val assignmentId: String) : Request
    data class New(val text: String = "", val photo: Uri? = null) : Request
}

class MainActivity : ComponentActivity() {
    private val request = MutableStateFlow<Request?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as OwlgendaApp
        UpdateWorker.plan(this)
        // After turning the phone, the same intent comes again and has already been answered.
        if (savedInstanceState == null) request.value = read(intent)
        lifecycleScope.launch { app.photos.tidy(app.store.library.first { it.loaded }) }
        setContent { OwlgendaUi(app, request) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        request.value = read(intent)
    }

    override fun onStart() {
        super.onStart()
        clock24 = DateFormat.is24HourFormat(this)
        val app = application as OwlgendaApp
        Notices.clearUpdate(this)
        app.updater.checkQuietly()
        if (app.sync.account.value != null) SyncWorker.start(this)
        // The user may have changed the phone's calendar in the meantime.
        lifecycleScope.launch { app.calendar.push() }
    }

    override fun onStop() {
        super.onStop()
        if ((application as OwlgendaApp).sync.account.value != null) SyncWorker.start(this)
    }

    private fun read(intent: Intent): Request? = when {
        intent.action == Intent.ACTION_SEND -> Request.New(
            text = listOfNotNull(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getStringExtra(Intent.EXTRA_TEXT)).distinct().joinToString("\n").take(MAX_SHARED),
            photo = if (intent.type?.startsWith("image/") == true) IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.takeIf { it.scheme == "content" } else null,
        )
        intent.getBooleanExtra(NEW, false) -> Request.New()
        else -> intent.getStringExtra(OPEN)?.takeIf { '/' !in it }?.let(Request::Open)
    }

    companion object {
        /** @param assignmentId the assignment to open, or null for the first screen. */
        fun intent(context: Context, assignmentId: String? = null): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            .setData(Uri.parse("owlgenda:open/${assignmentId.orEmpty()}")).putExtra(OPEN, assignmentId)

        fun newIntent(context: Context): Intent = intent(context).setData(Uri.parse("owlgenda:new")).putExtra(NEW, true)
    }
}
