package at.nichtzuspaet.app.alarm

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import at.nichtzuspaet.app.NichtZuSpaetApp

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
