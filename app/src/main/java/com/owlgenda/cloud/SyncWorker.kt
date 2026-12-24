package com.owlgenda.cloud

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.owlgenda.OwlgendaApp

/** Syncs when the app opens and closes, as soon as there is internet. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as OwlgendaApp
        val result = app.sync.sync()
        // Android may stop the app right after this, so don't wait for it to notice the changes.
        app.afterChange()
        return if (result == SyncResult.Offline) Result.retry() else Result.success()
    }

    companion object {
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniqueWork("sync", ExistingWorkPolicy.REPLACE, request)
        }
    }
}
