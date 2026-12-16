package at.nichtzuspaet.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import at.nichtzuspaet.app.MainActivity
import at.nichtzuspaet.app.model.TransitAlarm
import java.util.concurrent.TimeUnit

class AlarmScheduler(private val context: Context) {

    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun scheduleAlarm(alarm: TransitAlarm) {
        cancelAlarm(alarm.id)
        if (!alarm.enabled) return
        val triggerAt = alarm.scheduledWakeEpochMillis ?: return
        val now = System.currentTimeMillis()
        if (triggerAt <= now - 5_000L) return

        val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIGGER_ALARM
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarm.id)
        }
        val operationPi = PendingIntent.getBroadcast(
            context,
            alarm.id.hashCode(),
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val showIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val showPi = PendingIntent.getActivity(
            context,
            alarm.id.hashCode() + 17,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val info = AlarmManager.AlarmClockInfo(triggerAt, showPi)
        runCatching {
            alarmManager.setAlarmClock(info, operationPi)
        }.onFailure {
            // Fallback if exact alarm permission was revoked
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operationPi)
        }

        schedulePreWakeChecks(alarm.id, triggerAt)
    }

    fun scheduleSnooze(alarmId: String, snoozeMinutes: Int, isDepartureReminder: Boolean = false) {
        val triggerAt = System.currentTimeMillis() + snoozeMinutes.coerceAtLeast(1) * 60_000L
        val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIGGER_ALARM
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_IS_SNOOZE, true)
            putExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, isDepartureReminder)
        }
        val operationPi = PendingIntent.getBroadcast(
            context,
            (alarmId + "_snooze").hashCode(),
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val showPi = PendingIntent.getActivity(
            context,
            (alarmId + "_snooze_show").hashCode(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showPi), operationPi)
        }.onFailure {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operationPi)
        }
    }

    /**
     * Schedules the post-wakeup "Losgeh-Wecker" (e.g. 10 min before the first vehicle departs).
     */
    fun scheduleDepartureReminder(alarmId: String, triggerAtMillis: Long) {
        cancelDepartureReminder(alarmId)
        if (triggerAtMillis <= System.currentTimeMillis() + 5_000L) return

        val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIGGER_ALARM
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, true)
        }
        val operationPi = PendingIntent.getBroadcast(
            context,
            (alarmId + "_dep_rem").hashCode(),
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val showPi = PendingIntent.getActivity(
            context,
            (alarmId + "_dep_rem_show").hashCode(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showPi), operationPi)
        }.onFailure {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operationPi)
        }
    }

    fun cancelDepartureReminder(alarmId: String) {
        val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIGGER_ALARM
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, true)
        }
        val operationPi = PendingIntent.getBroadcast(
            context,
            (alarmId + "_dep_rem").hashCode(),
            alarmIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (operationPi != null) {
            alarmManager.cancel(operationPi)
            operationPi.cancel()
        }
    }

    fun cancelAlarm(alarmId: String) {
        val alarmIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIGGER_ALARM
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
        }
        val operationPi = PendingIntent.getBroadcast(
            context,
            alarmId.hashCode(),
            alarmIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (operationPi != null) {
            alarmManager.cancel(operationPi)
            operationPi.cancel()
        }
        WorkManager.getInstance(context).cancelUniqueWork("recheck_45_$alarmId")
        WorkManager.getInstance(context).cancelUniqueWork("recheck_15_$alarmId")
    }

    private fun schedulePreWakeChecks(alarmId: String, wakeEpochMillis: Long) {
        val wm = WorkManager.getInstance(context)
        val now = System.currentTimeMillis()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        listOf(45L to "recheck_45_$alarmId", 15L to "recheck_15_$alarmId").forEach { (minutesBefore, workName) ->
            val checkAt = wakeEpochMillis - minutesBefore * 60_000L
            val delayMillis = checkAt - now
            if (delayMillis > 60_000L) {
                val request = OneTimeWorkRequestBuilder<AlarmRecheckWorker>()
                    .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                    .setConstraints(constraints)
                    .setInputData(workDataOf(AlarmRecheckWorker.KEY_ALARM_ID to alarmId))
                    .build()
                wm.enqueueUniqueWork(workName, ExistingWorkPolicy.REPLACE, request)
            }
        }
    }
}
