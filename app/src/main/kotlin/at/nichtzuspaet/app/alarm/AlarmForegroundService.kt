package at.nichtzuspaet.app.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import at.nichtzuspaet.app.AlarmRingingActivity
import at.nichtzuspaet.app.NichtZuSpaetApp
import at.nichtzuspaet.app.R
import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.ActiveCountdown
import at.nichtzuspaet.app.widget.OeffiWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AlarmForegroundService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val alarmId = intent?.getStringExtra(AlarmReceiver.EXTRA_ALARM_ID)
        val isDepReminder = intent?.getBooleanExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, false) ?: false

        when (action) {
            ACTION_START_RINGING -> {
                if (alarmId != null) {
                    startRinging(alarmId, isDepReminder)
                }
            }
            ACTION_STOP_AND_WAKE -> {
                stopSoundAndVibration()
                if (alarmId != null && !isDepReminder) {
                    onUserWokeUp(alarmId)
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_SNOOZE -> {
                stopSoundAndVibration()
                if (alarmId != null) {
                    val app = applicationContext as? NichtZuSpaetApp
                    val alarm = app?.container?.database?.getAlarmById(alarmId)
                    val snoozeMin = if (isDepReminder) 3 else (alarm?.snoozeMinutes ?: 5)
                    app?.container?.alarmScheduler?.scheduleSnooze(alarmId, snoozeMin, isDepReminder)
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startRinging(alarmId: String, isDepReminder: Boolean) {
        ensureNotificationChannels(this)
        val app = applicationContext as? NichtZuSpaetApp
        val alarm = app?.container?.database?.getAlarmById(alarmId)

        val fullScreenIntent = Intent(this, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, isDepReminder)
        }
        val fullScreenPi = PendingIntent.getActivity(
            this,
            alarmId.hashCode() + if (isDepReminder) 201 else 101,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, AlarmForegroundService::class.java).apply {
            action = ACTION_STOP_AND_WAKE
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, isDepReminder)
        }
        val stopPi = PendingIntent.getService(
            this,
            alarmId.hashCode() + if (isDepReminder) 202 else 102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(this, AlarmForegroundService::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_IS_DEPARTURE_REMINDER, isDepReminder)
        }
        val snoozePi = PendingIntent.getService(
            this,
            alarmId.hashCode() + if (isDepReminder) 203 else 103,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (isDepReminder) "WeckPlan · Jetzt losgehen!" else "WeckPlan · Guten Morgen"
        val firstLeg = alarm?.selectedItinerary?.transitLegs?.firstOrNull()
        val bodyText = if (isDepReminder && firstLeg != null) {
            "Linie ${firstLeg.lineName} ab ${firstLeg.fromName} um ${AlarmCalculator.formatIsoTime(firstLeg.startTimeIso)}"
        } else {
            alarm?.scheduledLeaveEpochMillis?.let {
                "Losgehen um ${AlarmCalculator.formatTime(it)} · ${alarm.destinationPlace.label}"
            } ?: "Zeit zum Aufstehen!"
        }

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ALARM)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(bodyText)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .addAction(0, if (isDepReminder) "Ich gehe los" else "Aufstehen", stopPi)
            .addAction(0, "Schlummern", snoozePi)
            .build()

        startForeground(NOTIF_ID_ALARM, notification)

        runCatching { startActivity(fullScreenIntent) }
        startAudio(alarm?.ringtoneUri)
        if (alarm?.vibrate != false) {
            startVibration()
        }
    }

    private fun onUserWokeUp(alarmId: String) {
        val app = applicationContext as? NichtZuSpaetApp ?: return
        val alarm = app.container.database.getAlarmById(alarmId) ?: return

        serviceScope.launch {
            val settings = app.container.settingsStore.settings.first()
            val leaveMillis = alarm.scheduledLeaveEpochMillis
            val arrivalMillis = alarm.scheduledArrivalEpochMillis

            // 1. Schedule optional post-wakeup "Losgeh-Wecker" (e.g. 10 min before first vehicle departs)
            val depReminderMillis = if (alarm.departureReminderEnabled) {
                AlarmCalculator.computeDepartureReminderMillis(
                    itinerary = alarm.selectedItinerary,
                    fallbackLeaveMillis = leaveMillis,
                    minutesBeforeVehicle = alarm.departureReminderMinutesBeforeVehicle,
                )?.also { triggerMs ->
                    app.container.alarmScheduler.scheduleDepartureReminder(alarm.id, triggerMs)
                }
            } else {
                null
            }

            // 2. Start optional battery-friendly Live Companion (notification + widget)
            val companionActive = settings.liveCompanionFeatureEnabled && alarm.liveCompanionEnabled
            if (companionActive && leaveMillis != null && (arrivalMillis ?: leaveMillis) > System.currentTimeMillis()) {
                val lines = alarm.selectedItinerary?.transitLegs
                    ?.mapNotNull { it.lineName }
                    ?.joinToString(" → ")
                    .orEmpty()
                val (nextTitle, nextSub) = AlarmCalculator.describeNextStep(
                    itinerary = alarm.selectedItinerary,
                    destinationName = alarm.destinationPlace.label,
                )
                val countdown = ActiveCountdown(
                    alarmId = alarm.id,
                    destinationName = alarm.destinationPlace.label,
                    leaveEpochMillis = leaveMillis,
                    arrivalEpochMillis = arrivalMillis ?: (leaveMillis + 35 * 60_000L),
                    lineSummary = lines.ifBlank { "Öffis" },
                    activeItinerary = alarm.selectedItinerary,
                    nextStepTitle = nextTitle,
                    nextStepSubtitle = nextSub,
                    departureReminderEpochMillis = depReminderMillis,
                    lastCheckedEpochMillis = System.currentTimeMillis(),
                )
                app.container.settingsStore.setActiveCountdown(countdown)
                OeffiWidgetProvider.updateAll(this@AlarmForegroundService)

                val cdIntent = Intent(this@AlarmForegroundService, DepartureCountdownService::class.java).apply {
                    action = DepartureCountdownService.ACTION_START
                    putExtra(DepartureCountdownService.EXTRA_ALARM_ID, alarm.id)
                }
                runCatching { startForegroundService(cdIntent) }
            }

            // 3. If recurring, plan STRICTLY for the next valid day (starting tomorrow!)
            if (alarm.repeatDays.isEmpty()) {
                app.container.repository.toggleAlarm(alarm.id, false)
            } else {
                app.container.repository.refreshAlarmLive(
                    alarmId = alarm.id,
                    isLiveBackgroundRecheck = false,
                    startFromTomorrow = true,
                )
            }
            OeffiWidgetProvider.updateAll(this@AlarmForegroundService)
        }
    }

    private fun startAudio(ringtoneUriString: String?) {
        stopSoundAndVibration()
        val uri: Uri = ringtoneUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return

        runCatching {
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmForegroundService, uri)
                isLooping = true
                prepare()
                start()
            }
        }
    }

    private fun startVibration() {
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        val pattern = longArrayOf(0, 600, 400, 600, 800)
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
    }

    private fun stopSoundAndVibration() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    override fun onDestroy() {
        stopSoundAndVibration()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ALARM = "channel_alarm_ringing"
        const val CHANNEL_COUNTDOWN = "channel_departure_countdown"
        const val NOTIF_ID_ALARM = 4901
        const val NOTIF_ID_COUNTDOWN = 4902

        const val ACTION_START_RINGING = "at.nichtzuspaet.app.ACTION_START_RINGING"
        const val ACTION_STOP_AND_WAKE = "at.nichtzuspaet.app.ACTION_STOP_AND_WAKE"
        const val ACTION_SNOOZE = "at.nichtzuspaet.app.ACTION_SNOOZE"

        fun ensureNotificationChannels(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val alarmChannel = NotificationChannel(
                CHANNEL_ALARM,
                "WeckPlan Alarm",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Vollbild-Wecker & Losgeh-Wecker für pünktliche Abfahrten"
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
            }
            val countdownChannel = NotificationChannel(
                CHANNEL_COUNTDOWN,
                "Live-Reisebegleiter",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Zeigt den nächsten Schritt, Verspätungen und Alternativen nach dem Aufstehen"
                setSound(null, null)
            }
            nm.createNotificationChannel(alarmChannel)
            nm.createNotificationChannel(countdownChannel)
        }
    }
}
