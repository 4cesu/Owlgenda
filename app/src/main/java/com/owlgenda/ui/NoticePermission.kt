package com.owlgenda.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** Asks to send notifications where Android needs that, then goes on whatever the answer is. */
@Composable
fun rememberNoticePermission(then: () -> Unit): () -> Unit {
    val ask = rememberLauncherForActivityResult(RequestPermission()) { then() }
    return { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else then() }
}

/** Opens Android's own page for this app's notifications. */
@Composable
fun rememberNoticeSettings(): () -> Unit {
    val context = LocalContext.current
    return { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
}
