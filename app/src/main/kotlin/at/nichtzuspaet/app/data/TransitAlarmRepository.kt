package at.nichtzuspaet.app.data

import at.nichtzuspaet.app.alarm.AlarmScheduler
import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.AlarmStatus
import at.nichtzuspaet.app.model.OriginType
import at.nichtzuspaet.app.model.Place
import at.nichtzuspaet.app.model.TransitAlarm
import at.nichtzuspaet.app.model.TransitItinerary
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import java.time.LocalTime
import java.time.ZonedDateTime

data class RoutePreviewResult(
    val itineraries: List<TransitItinerary>,
    val effectiveArrivalHour: Int,
    val effectiveArrivalMinute: Int,
    val untisNote: String?,
)

class TransitAlarmRepository(
    private val database: LocalDatabase,
    private val apiClient: TransitApiClient,
    private val untisClient: WebUntisClient,
    private val settingsStore: SettingsStore,
    private val locationHelper: LocationHelper,
    private val alarmScheduler: AlarmScheduler,
) {
    val alarms: StateFlow<List<TransitAlarm>> = database.alarms
    val places: StateFlow<List<Place>> = database.places

    suspend fun searchPlaces(query: String): List<Place> {
        val settings = runCatching { settingsStore.settings.first() }.getOrNull()
        val preset = at.nichtzuspaet.app.model.AppSettings.CITY_PRESETS
            .firstOrNull { it.id == (settings?.cityPresetId ?: "auto") }

        val (biasLat, biasLon) = when {
            preset?.lat != null && preset.lon != null -> preset.lat to preset.lon
            else -> {
                // Automatic: prefer current GPS, then saved home address, then global DACH search
                locationHelper.getBestLastKnownCoordinates()
                    ?: places.value.firstOrNull { it.isHome }?.let { it.lat to it.lon }
                    ?: (null to null)
            }
        }
        return runCatching { apiClient.searchPlaces(query, biasLat, biasLon) }.getOrDefault(emptyList())
    }

    fun savePlace(place: Place) {
        database.savePlace(place)
    }

    fun deletePlace(placeId: String) {
        database.deletePlace(placeId)
    }

    /**
     * Fetches live itineraries for preview in the Editor or Route Detail screen.
     * When [useUntisTimetable] is true, resolves the real WebUntis lesson start time first
     * and plans arrival for (lessonStart - arrivalBufferMinutes).
     */
    suspend fun previewRoutes(
        originType: OriginType,
        originPlace: Place,
        destinationPlace: Place,
        targetArrivalHour: Int,
        targetArrivalMinute: Int,
        arrivalBufferMinutes: Int,
        prepLeadMinutes: Int,
        repeatDays: Set<Int>,
        useUntisTimetable: Boolean,
    ): Result<RoutePreviewResult> {
        val (fromLat, fromLon) = resolveOriginCoordinates(originType, originPlace)
        val now = ZonedDateTime.now(AlarmCalculator.VIENNA_ZONE)
        val minLead = (prepLeadMinutes + arrivalBufferMinutes + 10).toLong()
        var targetArrival = AlarmCalculator.nextTargetArrival(
            targetHour = targetArrivalHour,
            targetMinute = targetArrivalMinute,
            repeatDays = repeatDays,
            now = now,
            minMinutesBeforeArrival = minLead,
        )
        var untisNote: String? = null

        if (useUntisTimetable) {
            val untisConfig = runCatching { settingsStore.settings.first().untisConfig }.getOrNull()
            if (untisConfig != null && untisConfig.connected) {
                val targetDate = targetArrival.toLocalDate()
                val liveResult = untisClient.fetchDayResolution(untisConfig, targetDate)
                val res = liveResult.getOrNull()?.also {
                    database.saveUntisDayCache(targetDate, it)
                } ?: database.getUntisDayCache(targetDate)?.also {
                    AppLogger.log("Untis", "Preview nutzt Offline-Cache für $targetDate")
                }

                if (res != null) {
                    untisNote = if (liveResult.isFailure) "${res.note} (Offline)" else res.note
                    if (res.firstActiveHour != null && res.firstActiveMinute != null) {
                        targetArrival = targetArrival
                            .with(LocalTime.of(res.firstActiveHour, res.firstActiveMinute))
                            .withSecond(0)
                            .withNano(0)
                    } else if (!res.hasLessons) {
                        untisNote = "WebUntis: Frei am ${targetDate.dayOfMonth}.${targetDate.monthValue}. (Ersatzzeit)"
                    }
                } else {
                    val err = liveResult.exceptionOrNull()?.message ?: "nicht erreichbar"
                    AppLogger.log("Untis", "Preview-Abruf fehlgeschlagen: $err")
                    untisNote = "WebUntis-Fehler ($err) → Ersatzzeit"
                }
            }
        }

        val deadline = AlarmCalculator.effectiveArrivalDeadline(targetArrival, arrivalBufferMinutes)
        return runCatching {
            val routes = apiClient.planRoutes(fromLat, fromLon, destinationPlace.lat, destinationPlace.lon, deadline)
            RoutePreviewResult(
                itineraries = routes,
                effectiveArrivalHour = targetArrival.hour,
                effectiveArrivalMinute = targetArrival.minute,
                untisNote = untisNote,
            )
        }
    }

    /**
     * Saves an alarm, calculates its live Vienna/ÖBB itinerary (with safe offline fallback),
     * persists to SQLite, and schedules it with AlarmManager.setAlarmClock.
     */
    suspend fun saveAndScheduleAlarm(alarm: TransitAlarm): TransitAlarm {
        val updated = calculateAndApplyRoute(alarm, isLiveBackgroundRecheck = false)
        database.saveAlarm(updated)
        if (updated.enabled) {
            alarmScheduler.scheduleAlarm(updated)
        } else {
            alarmScheduler.cancelAlarm(updated.id)
        }
        return updated
    }

    /**
     * Switches the selected itinerary on an existing alarm (from Route Detail screen).
     */
    fun selectItineraryForAlarm(alarmId: String, itinerary: TransitItinerary) {
        val existing = database.getAlarmById(alarmId) ?: return
        val computed = AlarmCalculator.computeSchedule(
            itinerary = itinerary,
            prepLeadMinutes = existing.prepLeadMinutes,
            maxPullForwardMinutes = existing.maxPullForwardMinutes,
            existingBaselineWakeMillis = null,
            isLiveRefresh = false,
        )
        val updated = existing.copy(
            selectedItinerary = itinerary,
            baselineWakeEpochMillis = computed.baselineWakeEpochMillis,
            scheduledWakeEpochMillis = computed.scheduledWakeEpochMillis,
            scheduledLeaveEpochMillis = computed.scheduledLeaveEpochMillis,
            scheduledArrivalEpochMillis = computed.scheduledArrivalEpochMillis,
            pulledForwardMinutes = computed.pulledForwardMinutes,
            status = computed.status,
            statusMessage = computed.statusMessage,
        )
        database.saveAlarm(updated)
        if (updated.enabled) {
            alarmScheduler.scheduleAlarm(updated)
        }
    }

    suspend fun toggleAlarm(alarmId: String, enabled: Boolean) {
        val existing = database.getAlarmById(alarmId) ?: return
        val toggled = existing.copy(enabled = enabled)
        if (enabled) {
            val refreshed = calculateAndApplyRoute(toggled, isLiveBackgroundRecheck = false)
            database.saveAlarm(refreshed)
            alarmScheduler.scheduleAlarm(refreshed)
        } else {
            database.saveAlarm(toggled)
            alarmScheduler.cancelAlarm(alarmId)
        }
    }

    fun deleteAlarm(alarmId: String) {
        alarmScheduler.cancelAlarm(alarmId)
        database.deleteAlarm(alarmId)
    }

    suspend fun refreshAlarmLive(
        alarmId: String,
        isLiveBackgroundRecheck: Boolean,
        startFromTomorrow: Boolean = false,
    ): TransitAlarm? {
        val existing = database.getAlarmById(alarmId) ?: return null
        val updated = calculateAndApplyRoute(
            alarm = existing,
            isLiveBackgroundRecheck = isLiveBackgroundRecheck,
            startFromTomorrow = startFromTomorrow,
        )
        database.saveAlarm(updated)
        if (updated.enabled) {
            alarmScheduler.scheduleAlarm(updated)
        }
        return updated
    }

    /**
     * Prefetches tomorrow's WebUntis timetable & transit routes for all enabled alarms while online,
     * purges expired cache entries, and guarantees every enabled alarm is scheduled in AlarmManager.
     */
    suspend fun prefetchForOfflineAndEnsureScheduled() {
        database.purgeExpiredUntisCache()
        val nowMillis = System.currentTimeMillis()
        val enabledAlarms = database.getAllAlarmsSnapshot().filter { it.enabled }
        for (alarm in enabledAlarms) {
            val wakeMs = alarm.scheduledWakeEpochMillis
            val needsRollover = wakeMs == null || wakeMs <= nowMillis + 30_000L
            val refreshed = calculateAndApplyRoute(
                alarm = alarm,
                isLiveBackgroundRecheck = !needsRollover,
                startFromTomorrow = false,
            )
            database.saveAlarm(refreshed)
            alarmScheduler.scheduleAlarm(refreshed)
        }
        AppLogger.log("Prefetch", "Offline-Sync & Alarm-Check für ${enabledAlarms.size} aktive Wecker abgeschlossen")
    }

    fun rescheduleAllEnabledAlarms() {
        database.purgeExpiredUntisCache()
        val nowMillis = System.currentTimeMillis()
        database.getAllAlarmsSnapshot()
            .filter { it.enabled }
            .forEach { alarm ->
                if (alarm.scheduledWakeEpochMillis != null && alarm.scheduledWakeEpochMillis > nowMillis + 15_000L) {
                    alarmScheduler.scheduleAlarm(alarm)
                }
            }
    }

    private suspend fun calculateAndApplyRoute(
        alarm: TransitAlarm,
        isLiveBackgroundRecheck: Boolean,
        startFromTomorrow: Boolean = false,
    ): TransitAlarm {
        val (fromLat, fromLon) = resolveOriginCoordinates(alarm.originType, alarm.originPlace)
        val now = ZonedDateTime.now(AlarmCalculator.VIENNA_ZONE)
        val nowMillis = now.toInstant().toEpochMilli()

        // Ensure we pick an arrival day where the wake-up time itself is still in the future!
        val minLeadBeforeArrival = (alarm.prepLeadMinutes + alarm.arrivalBufferMinutes + 10).toLong()
        var targetArrival = AlarmCalculator.nextTargetArrival(
            targetHour = alarm.targetArrivalHour,
            targetMinute = alarm.targetArrivalMinute,
            repeatDays = alarm.repeatDays,
            now = now,
            minMinutesBeforeArrival = if (isLiveBackgroundRecheck) 5L else minLeadBeforeArrival,
            startFromTomorrow = startFromTomorrow,
        )
        var untisNote: String? = null
        var untisShiftedLater = false

        // Optional WebUntis timetable auto-adjustment with offline cache fallback!
        if (alarm.useUntisTimetable) {
            val untisConfig = runCatching { settingsStore.settings.first().untisConfig }.getOrNull()
            if (untisConfig != null && untisConfig.connected) {
                val targetDate = targetArrival.toLocalDate()
                val liveResult = untisClient.fetchDayResolution(untisConfig, targetDate)
                val liveRes = liveResult.getOrNull()
                val res = if (liveRes != null) {
                    database.saveUntisDayCache(targetDate, liveRes)
                    liveRes
                } else {
                    val err = liveResult.exceptionOrNull()?.message ?: "offline"
                    AppLogger.log("Untis", "Live-Abruf fehlgeschlagen ($err), prüfe Offline-Cache für $targetDate")
                    database.getUntisDayCache(targetDate)?.also {
                        AppLogger.log("Untis", "Offline-Cache für $targetDate verwendet")
                    }
                }
                if (res != null) {
                    untisNote = if (liveRes == null) "${res.note} (Offline)" else res.note
                    if (res.allCancelled) {
                        if (alarm.repeatDays.isNotEmpty()) {
                            targetArrival = AlarmCalculator.nextTargetArrival(
                                targetHour = alarm.targetArrivalHour,
                                targetMinute = alarm.targetArrivalMinute,
                                repeatDays = alarm.repeatDays,
                                now = targetArrival.plusDays(1).withHour(0).withMinute(1),
                                minMinutesBeforeArrival = 5L,
                                startFromTomorrow = false,
                            )
                            untisNote = "Heute entfallen → nächster Schultag"
                            untisShiftedLater = true
                        }
                    } else if (res.firstActiveHour != null && res.firstActiveMinute != null) {
                        val untisStart = targetArrival
                            .with(LocalTime.of(res.firstActiveHour, res.firstActiveMinute))
                            .withSecond(0)
                            .withNano(0)
                        if (untisStart.isAfter(now.plusMinutes(5))) {
                            if (untisStart.isAfter(targetArrival)) {
                                untisShiftedLater = true
                            }
                            targetArrival = untisStart
                        }
                    } else if (!res.hasLessons) {
                        untisNote = "WebUntis: Frei am ${targetDate.dayOfMonth}.${targetDate.monthValue}. (Ersatzzeit)"
                    }
                } else {
                    val err = liveResult.exceptionOrNull()?.message ?: "offline"
                    untisNote = "WebUntis nicht erreichbar ($err)"
                }
            }
        }

        val deadline = AlarmCalculator.effectiveArrivalDeadline(targetArrival, alarm.arrivalBufferMinutes)

        val fetched = runCatching {
            apiClient.planRoutes(fromLat, fromLon, alarm.destinationPlace.lat, alarm.destinationPlace.lon, deadline)
        }.getOrNull()

        val primary = fetched?.firstOrNull()
        val resultAlarm = if (primary != null) {
            AppLogger.log(
                "Alarm",
                "Route für '${alarm.destinationPlace.label}' berechnet (${primary.durationMinutes} min, ${primary.transfers} Umstiege, recheck=$isLiveBackgroundRecheck)",
            )
            val computed = AlarmCalculator.computeSchedule(
                itinerary = primary,
                prepLeadMinutes = alarm.prepLeadMinutes,
                maxPullForwardMinutes = alarm.maxPullForwardMinutes,
                existingBaselineWakeMillis = if (untisShiftedLater) null else alarm.baselineWakeEpochMillis,
                isLiveRefresh = isLiveBackgroundRecheck && !untisShiftedLater,
            )
            alarm.copy(
                selectedItinerary = primary,
                alternativeItineraries = fetched.drop(1),
                baselineWakeEpochMillis = computed.baselineWakeEpochMillis,
                scheduledWakeEpochMillis = computed.scheduledWakeEpochMillis,
                scheduledLeaveEpochMillis = computed.scheduledLeaveEpochMillis,
                scheduledArrivalEpochMillis = computed.scheduledArrivalEpochMillis,
                pulledForwardMinutes = computed.pulledForwardMinutes,
                status = computed.status,
                statusMessage = computed.statusMessage,
                untisNote = untisNote,
            )
        } else {
            val fallback = AlarmCalculator.computeOfflineFallback(alarm, now)
            alarm.copy(
                baselineWakeEpochMillis = fallback.baselineWakeEpochMillis,
                scheduledWakeEpochMillis = fallback.scheduledWakeEpochMillis,
                scheduledLeaveEpochMillis = fallback.scheduledLeaveEpochMillis,
                scheduledArrivalEpochMillis = fallback.scheduledArrivalEpochMillis,
                pulledForwardMinutes = fallback.pulledForwardMinutes,
                status = AlarmStatus.OFFLINE_FALLBACK,
                statusMessage = fallback.statusMessage,
                untisNote = untisNote,
            )
        }

        // Final safety net: if the computed wake time is already in the past for a non-recheck, roll over to tomorrow!
        val finalWake = resultAlarm.scheduledWakeEpochMillis
        if (!isLiveBackgroundRecheck && !startFromTomorrow && finalWake != null && finalWake <= nowMillis + 30_000L) {
            AppLogger.log("Alarm", "Weckzeit lag in Vergangenheit → plane automatisch für nächsten Tag")
            return calculateAndApplyRoute(alarm, isLiveBackgroundRecheck = false, startFromTomorrow = true)
        }
        return resultAlarm
    }

    private fun resolveOriginCoordinates(originType: OriginType, fallbackPlace: Place): Pair<Double, Double> {
        if (originType == OriginType.CURRENT_GPS) {
            locationHelper.getBestLastKnownCoordinates()?.let { return it }
        }
        return fallbackPlace.lat to fallbackPlace.lon
    }
}
