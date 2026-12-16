package at.nichtzuspaet.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import at.nichtzuspaet.app.alarm.AlarmForegroundService
import at.nichtzuspaet.app.alarm.AlarmReceiver
import at.nichtzuspaet.app.ui.screens.AlarmRingingScreen

class AlarmRingingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        val alarmId = intent.getStringExtra(AlarmReceiver.EXTRA_ALARM_ID)
        val isPreview = intent.getBooleanExtra(EXTRA_IS_PREVIEW, false)
        val isDepReminder = intent.getBooleanExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, false)
        val app = application as NichtZuSpaetApp
        val alarm = alarmId?.let { app.container.database.getAlarmById(it) }
            ?: app.container.database.getAllAlarmsSnapshot().firstOrNull()

        setContent {
            AlarmRingingScreen(
                alarm = alarm,
                isDepartureReminder = isDepReminder,
                onWakeUp = {
                    if (!isPreview && alarmId != null) {
                        startService(
                            Intent(this, AlarmForegroundService::class.java).apply {
                                action = AlarmForegroundService.ACTION_STOP_AND_WAKE
                                putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
                                putExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, isDepReminder)
                            }
                        )
                    }
                    finish()
                },
                onSnooze = {
                    if (!isPreview && alarmId != null) {
                        startService(
                            Intent(this, AlarmForegroundService::class.java).apply {
                                action = AlarmForegroundService.ACTION_SNOOZE
                                putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
                                putExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, isDepReminder)
                            }
                        )
                    }
                    finish()
                },
            )
        }
    }

    companion object {
        const val EXTRA_IS_PREVIEW = "extra_is_preview"
    }
}
