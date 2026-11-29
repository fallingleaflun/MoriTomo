package dev.moritomo.dictionary.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.moritomo.dictionary.MoriTomoApplication
import java.util.concurrent.TimeUnit

class GitHubSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as MoriTomoApplication).container
        val config = container.settingsRepository.getGitHubConfig()
        if (!config.isConfigured) return Result.success()
        return when (container.githubSyncService.syncNow()) {
            is SyncResult.Failed -> Result.retry()
            else -> Result.success()
        }
    }
}

class SyncScheduler(private val context: Context) {
    private val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<GitHubSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "moritomo-github-periodic",
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun syncSoon() {
        val request = OneTimeWorkRequestBuilder<GitHubSyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "moritomo-github-now",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
