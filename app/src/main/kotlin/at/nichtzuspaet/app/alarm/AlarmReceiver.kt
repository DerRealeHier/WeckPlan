package at.nichtzuspaet.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import at.nichtzuspaet.app.NichtZuSpaetApp
import at.nichtzuspaet.app.widget.OeffiWidgetProvider

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TRIGGER_ALARM -> {
                val alarmId = intent.getStringExtra(EXTRA_ALARM_ID) ?: return
                val isSnooze = intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)
                val isDepReminder = intent.getBooleanExtra(EXTRA_IS_DEPARTURE_REMINDER, false)
                val serviceIntent = Intent(context, AlarmForegroundService::class.java).apply {
                    action = AlarmForegroundService.ACTION_START_RINGING
                    putExtra(EXTRA_ALARM_ID, alarmId)
                    putExtra(EXTRA_IS_SNOOZE, isSnooze)
                    putExtra(EXTRA_IS_DEPARTURE_REMINDER, isDepReminder)
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            }
            ACTION_DISMISS_COUNTDOWN -> {
                val stopIntent = Intent(context, DepartureCountdownService::class.java).apply {
                    action = DepartureCountdownService.ACTION_STOP
                }
                context.startService(stopIntent)
            }
            ACTION_REROUTE_NOW -> {
                val rerouteIntent = Intent(context, DepartureCountdownService::class.java).apply {
                    action = DepartureCountdownService.ACTION_REROUTE_NOW
                }
                ContextCompat.startForegroundService(context, rerouteIntent)
            }
            ACTION_ACCEPT_ALTERNATIVE -> {
                val acceptIntent = Intent(context, DepartureCountdownService::class.java).apply {
                    action = DepartureCountdownService.ACTION_ACCEPT_ALTERNATIVE
                }
                ContextCompat.startForegroundService(context, acceptIntent)
            }
        }
    }

    companion object {
        const val ACTION_TRIGGER_ALARM = "at.nichtzuspaet.app.ACTION_TRIGGER_ALARM"
        const val ACTION_DISMISS_COUNTDOWN = "at.nichtzuspaet.app.ACTION_DISMISS_COUNTDOWN"
        const val ACTION_REROUTE_NOW = "at.nichtzuspaet.app.ACTION_REROUTE_NOW"
        const val ACTION_ACCEPT_ALTERNATIVE = "at.nichtzuspaet.app.ACTION_ACCEPT_ALTERNATIVE"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_IS_SNOOZE = "extra_is_snooze"
        const val EXTRA_IS_DEPARTURE_REMINDER = "extra_is_departure_reminder"
    }
}

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val app = context.applicationContext as? NichtZuSpaetApp ?: return
            app.container.repository.rescheduleAllEnabledAlarms()
            OeffiWidgetProvider.updateAll(context)
        }
    }
}
