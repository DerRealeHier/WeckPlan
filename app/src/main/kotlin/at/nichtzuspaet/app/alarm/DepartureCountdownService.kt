package at.nichtzuspaet.app.alarm

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import at.nichtzuspaet.app.MainActivity
import at.nichtzuspaet.app.NichtZuSpaetApp
import at.nichtzuspaet.app.R
import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.ActiveCountdown
import at.nichtzuspaet.app.widget.OeffiWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Battery-friendly Live Trip Companion after waking up.
 * - No continuous GPS polling (uses passive last-known location only if available, or saved origin).
 * - Checks live Vienna/ÖBB departures sparsely (every 2.5 min) and on explicit "Verpasst / Neu planen" tap.
 * - Suggests a timely alternative route when a vehicle is delayed, cancelled, or missed.
 * - Auto-stops after reaching the destination.
 */
class DepartureCountdownService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null
    private var currentAlarmId: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AlarmForegroundService.ensureNotificationChannels(this)
        when (intent?.action) {
            ACTION_START -> {
                val alarmId = intent.getStringExtra(EXTRA_ALARM_ID)
                if (alarmId != null) {
                    currentAlarmId = alarmId
                    startCompanionLoop(alarmId)
                }
            }
            ACTION_REROUTE_NOW -> {
                scope.launch {
                    val id = currentAlarmId ?: (applicationContext as? NichtZuSpaetApp)
                        ?.container?.settingsStore?.settings?.first()?.activeCountdown?.alarmId
                    if (id != null) {
                        recheckAndSuggestAlternative(id, forceAlternative = true)
                    }
                }
            }
            ACTION_ACCEPT_ALTERNATIVE -> {
                scope.launch {
                    acceptSuggestedAlternative()
                }
            }
            ACTION_STOP -> stopCompanion()
        }
        return START_NOT_STICKY
    }

    private fun startCompanionLoop(alarmId: String) {
        loopJob?.cancel()
        loopJob = scope.launch {
            var tickCount = 0
            while (isActive) {
                val app = applicationContext as? NichtZuSpaetApp ?: break
                val alarm = app.container.database.getAlarmById(alarmId)
                val settings = app.container.settingsStore.settings.first()
                val current = settings.activeCountdown

                if (alarm == null || current == null || !settings.liveCompanionFeatureEnabled) {
                    stopCompanion()
                    break
                }

                val now = System.currentTimeMillis()
                // Auto-stop 5 min after arrival to save battery
                if (now > current.arrivalEpochMillis + 5 * 60_000L) {
                    stopCompanion()
                    break
                }

                // Update next-step text locally every 60s using the SNAPSHOTTED today itinerary
                // (never reading tomorrow's rescheduled alarm.selectedItinerary!)
                val tripItin = current.activeItinerary ?: alarm.selectedItinerary
                val (stepTitle, stepSub) = AlarmCalculator.describeNextStep(
                    itinerary = tripItin,
                    destinationName = alarm.destinationPlace.label,
                    nowMillis = now,
                )
                val updatedLocal = current.copy(
                    nextStepTitle = stepTitle,
                    nextStepSubtitle = stepSub,
                )
                app.container.settingsStore.setActiveCountdown(updatedLocal)
                postNotification(updatedLocal)
                OeffiWidgetProvider.updateAll(this@DepartureCountdownService)

                // Battery-friendly live transit check only every ~3 minutes (every 3rd tick)
                if (tickCount % 3 == 2) {
                    recheckAndSuggestAlternative(alarmId, forceAlternative = false)
                }

                tickCount++
                delay(60_000L)
            }
        }
    }

    private suspend fun recheckAndSuggestAlternative(alarmId: String, forceAlternative: Boolean) {
        val app = applicationContext as? NichtZuSpaetApp ?: return
        val alarm = app.container.database.getAlarmById(alarmId) ?: return
        val current = app.container.settingsStore.settings.first().activeCountdown ?: return

        val (fromLat, fromLon) = app.container.locationHelper.getBestLastKnownCoordinates()
            ?: (alarm.originPlace.lat to alarm.originPlace.lon)

        val alternatives = runCatching {
            app.container.apiClient.planRoutesDepartingAt(
                fromLat = fromLat,
                fromLon = fromLon,
                toLat = alarm.destinationPlace.lat,
                toLon = alarm.destinationPlace.lon,
            )
        }.getOrDefault(emptyList())

        // Extra safety: never suggest an alternative arriving more than 2 hours after original arrival
        val maxReasonableArrival = current.arrivalEpochMillis + 120 * 60_000L
        val bestNew = alternatives.firstOrNull { alt ->
            AlarmCalculator.parseIsoInstant(alt.endTimeIso).toEpochMilli() <= maxReasonableArrival
        }

        if (bestNew == null) {
            if (forceAlternative) {
                at.nichtzuspaet.app.data.AppLogger.log("Companion", "Reroute: keine zeitnahe ÖPNV-Verbindung gefunden")
                val updated = current.copy(
                    alternativeSuggestion = "Aktuell keine zeitnahe Verbindung gefunden",
                    alternativeItinerary = null,
                    lastCheckedEpochMillis = System.currentTimeMillis(),
                )
                app.container.settingsStore.setActiveCountdown(updated)
                postNotification(updated)
                OeffiWidgetProvider.updateAll(this)
            }
            return
        }
        val currentItin = current.activeItinerary ?: alarm.selectedItinerary
        val hasProblem = forceAlternative ||
            (currentItin?.legs?.any { !it.isWalk && (it.cancelled || it.delayMinutes >= 4) } == true) ||
            (currentItin != null && AlarmCalculator.parseIsoInstant(currentItin.startTimeIso).toEpochMilli() < System.currentTimeMillis() - 60_000L &&
                bestNew.id != currentItin.id)

        if (hasProblem) {
            val newLines = bestNew.transitLegs.mapNotNull { it.lineName }.joinToString(" → ").ifBlank { "Fußweg" }
            val newDep = AlarmCalculator.formatIsoTime(bestNew.startTimeIso)
            val newArr = AlarmCalculator.formatIsoTime(bestNew.endTimeIso)
            val suggestionText = "Neue Route: $newLines (ab $newDep · Ankunft $newArr)"
            val updated = current.copy(
                alternativeSuggestion = suggestionText,
                alternativeItinerary = bestNew,
                lastCheckedEpochMillis = System.currentTimeMillis(),
            )
            app.container.settingsStore.setActiveCountdown(updated)
            postNotification(updated)
            OeffiWidgetProvider.updateAll(this)
        }
    }

    private suspend fun acceptSuggestedAlternative() {
        val app = applicationContext as? NichtZuSpaetApp ?: return
        val current = app.container.settingsStore.settings.first().activeCountdown ?: return
        val alt = current.alternativeItinerary ?: return
        val alarm = app.container.database.getAlarmById(current.alarmId) ?: return

        app.container.repository.selectItineraryForAlarm(alarm.id, alt)
        val leaveMs = AlarmCalculator.parseIsoInstant(alt.startTimeIso).toEpochMilli()
        val arrMs = AlarmCalculator.parseIsoInstant(alt.endTimeIso).toEpochMilli()
        val lines = alt.transitLegs.mapNotNull { it.lineName }.joinToString(" → ").ifBlank { "Öffis" }
        val (stepTitle, stepSub) = AlarmCalculator.describeNextStep(alt, alarm.destinationPlace.label)

        // Also update the departure reminder if still in the future
        val newDepReminder = if (alarm.departureReminderEnabled) {
            AlarmCalculator.computeDepartureReminderMillis(alt, leaveMs, alarm.departureReminderMinutesBeforeVehicle)
                ?.also { app.container.alarmScheduler.scheduleDepartureReminder(alarm.id, it) }
        } else null

        val updated = current.copy(
            leaveEpochMillis = leaveMs,
            arrivalEpochMillis = arrMs,
            lineSummary = lines,
            activeItinerary = alt,
            nextStepTitle = stepTitle,
            nextStepSubtitle = stepSub,
            alternativeSuggestion = null,
            alternativeItinerary = null,
            departureReminderEpochMillis = newDepReminder,
        )
        app.container.settingsStore.setActiveCountdown(updated)
        postNotification(updated)
        OeffiWidgetProvider.updateAll(this)
    }

    private fun postNotification(cd: ActiveCountdown) {
        val openPi = PendingIntent.getActivity(
            this,
            5001,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val reroutePi = PendingIntent.getBroadcast(
            this,
            5003,
            Intent(this, AlarmReceiver::class.java).apply { action = AlarmReceiver.ACTION_REROUTE_NOW },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getBroadcast(
            this,
            5002,
            Intent(this, AlarmReceiver::class.java).apply { action = AlarmReceiver.ACTION_DISMISS_COUNTDOWN },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = cd.nextStepTitle.ifBlank { "Unterwegs nach ${cd.destinationName}" }
        val body = buildString {
            append(cd.nextStepSubtitle)
            if (cd.alternativeSuggestion != null) {
                append("\n⚠️ ").append(cd.alternativeSuggestion)
            }
        }

        val builder = NotificationCompat.Builder(this, AlarmForegroundService.CHANNEL_COUNTDOWN)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(cd.alternativeSuggestion ?: cd.nextStepSubtitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setOnlyAlertOnce(cd.alternativeSuggestion == null)
            .setContentIntent(openPi)

        if (cd.alternativeItinerary != null) {
            val acceptPi = PendingIntent.getBroadcast(
                this,
                5004,
                Intent(this, AlarmReceiver::class.java).apply { action = AlarmReceiver.ACTION_ACCEPT_ALTERNATIVE },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Neue Route nehmen", acceptPi)
        } else {
            builder.addAction(0, "Verpasst / Neu planen", reroutePi)
        }
        builder.addAction(0, "Beenden", stopPi)

        startForeground(AlarmForegroundService.NOTIF_ID_COUNTDOWN, builder.build())
    }

    private fun stopCompanion() {
        loopJob?.cancel()
        val app = applicationContext as? NichtZuSpaetApp
        if (app != null) {
            scope.launch {
                app.container.settingsStore.setActiveCountdown(null)
                OeffiWidgetProvider.updateAll(this@DepartureCountdownService)
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        loopJob?.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "at.nichtzuspaet.app.COUNTDOWN_START"
        const val ACTION_STOP = "at.nichtzuspaet.app.COUNTDOWN_STOP"
        const val ACTION_REROUTE_NOW = "at.nichtzuspaet.app.COUNTDOWN_REROUTE_NOW"
        const val ACTION_ACCEPT_ALTERNATIVE = "at.nichtzuspaet.app.COUNTDOWN_ACCEPT_ALT"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
    }
}
