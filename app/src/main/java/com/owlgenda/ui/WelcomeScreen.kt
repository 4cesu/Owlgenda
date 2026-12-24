package com.owlgenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.owlgenda.cloud.hasAccounts

@Composable
fun WelcomeScreen(onStart: () -> Unit) = Box(Modifier.fillMaxSize().background(palette.header).safeDrawingPadding(), contentAlignment = Alignment.Center) {
    StatusBarColour(darkBehind = true)
    val permission = rememberNoticePermission(onStart)
    val account by LocalActions.current.app.sync.account.collectAsStateWithLifecycle()
    LaunchedEffect(account != null) { if (account != null) permission() }
    Column(Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(28.dp)) {
        OwlFace(asleep = false, size = 132)
        Text("Owlgenda keeps an eye on your due dates", Modifier.padding(top = 26.dp), color = Color.White, style = MaterialTheme.typography.headlineMedium)
        Text(
            "Write down an assignment in seconds, see it next to your classes, and get a reminder before it's due. " +
                if (hasAccounts) "It works without an account. If you sign in, your work is also saved online so it follows you to other devices." else "Everything stays on this phone.",
            Modifier.padding(top = 14.dp), color = Color(0xFFDCEBE4), style = MaterialTheme.typography.bodyLarge,
        )
        Button(
            permission, Modifier.fillMaxWidth().padding(top = 30.dp).heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Owl.page, contentColor = Owl.ink),
        ) { Text("Get started") }
        if (hasAccounts) {
            GoogleButton(Color.White)
        }
        Text("Android will ask if Owlgenda may send reminders.", Modifier.padding(top = 12.dp), color = Color(0xFFDCEBE4), style = MaterialTheme.typography.bodySmall)
    }
}
