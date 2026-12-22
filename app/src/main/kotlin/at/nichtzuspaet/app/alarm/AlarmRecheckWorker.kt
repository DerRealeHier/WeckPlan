package at.nichtzuspaet.app.alarm

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import at.nichtzuspaet.app.NichtZuSpaetApp
import java.util.concurrent.TimeUnit

class AlarmRecheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val alarmId = inputData.getString(KEY_ALARM_ID) ?: return Result.success()
        val app = applicationContext as? NichtZuSpaetApp ?: return Result.success()
        app.container.repository.refreshAlarmLive(alarmId = alarmId, isLiveBackgroundRecheck = true)
        return Result.success()
    }

    companion object {
        const val KEY_ALARM_ID = "alarm_id"
    }
}

/**
 * Battery-friendly 6-hour background worker:
 * - Prefetches tomorrow's WebUntis timetable & transit route while online so offline mornings work seamlessly.
 * - Automatically deletes expired offline cache entries (< today).
 * - Guarantees every enabled alarm has a valid future trigger scheduled in AlarmManager.
 */
class OfflinePrefetchWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NichtZuSpaetApp ?: return Result.success()
        app.container.repository.prefetchForOfflineAndEnsureScheduled()
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "weckplan_offline_prefetch_v1"

        fun enqueuePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val req = PeriodicWorkRequestBuilder<OfflinePrefetchWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }
    }
}
