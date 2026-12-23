package at.nichtzuspaet.app.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import at.nichtzuspaet.app.NichtZuSpaetApp
import at.nichtzuspaet.app.alarm.DepartureCountdownService
import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.ActiveCountdown
import at.nichtzuspaet.app.model.AppSettings
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.model.OriginType
import at.nichtzuspaet.app.model.Place
import at.nichtzuspaet.app.model.TransitAlarm
import at.nichtzuspaet.app.model.TransitItinerary
import at.nichtzuspaet.app.model.UntisConfig
import at.nichtzuspaet.app.model.UntisSchool
import at.nichtzuspaet.app.widget.OeffiWidgetProvider
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as NichtZuSpaetApp).container
    val repository = container.repository
    val settingsStore = container.settingsStore
    val untisClient = container.untisClient
    val alarmScheduler = container.alarmScheduler
    val locationHelper = container.locationHelper

    val alarms: StateFlow<List<TransitAlarm>> = repository.alarms
    val places: StateFlow<List<Place>> = repository.places
    val settings: StateFlow<AppSettings> = settingsStore.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    fun toggleTheme() {
        viewModelScope.launch {
            settingsStore.toggleDesignTheme(settings.value.designTheme)
        }
    }

    fun setTheme(theme: DesignTheme) {
        viewModelScope.launch {
            settingsStore.setDesignTheme(theme)
        }
    }

    fun setCityPreset(presetId: String) {
        viewModelScope.launch {
            settingsStore.setCityPreset(presetId)
        }
    }

    fun setBackgroundStyle(style: at.nichtzuspaet.app.model.BackgroundStyle) {
        viewModelScope.launch {
            settingsStore.setBackgroundStyle(style)
        }
    }

    fun setDebugLoggingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setDebugLoggingEnabled(enabled)
        }
    }

    fun updateDefaults(prepLead: Int, buffer: Int, maxPull: Int) {
        viewModelScope.launch {
            settingsStore.updateDefaults(prepLead, buffer, maxPull)
        }
    }

    fun applyDefaultsToAllAlarms(prepLead: Int, buffer: Int, maxPull: Int) {
        viewModelScope.launch {
            settingsStore.updateDefaults(prepLead, buffer, maxPull)
            val snapshot = alarms.value
            for (alarm in snapshot) {
                val updated = alarm.copy(
                    prepLeadMinutes = prepLead,
                    arrivalBufferMinutes = buffer,
                    maxPullForwardMinutes = maxPull,
                )
                repository.saveAndScheduleAlarm(updated)
            }
            OeffiWidgetProvider.updateAll(getApplication())
        }
    }

    fun updateCompanionDefaults(
        depReminderEnabled: Boolean,
        depReminderMinutes: Int,
        liveCompanionEnabled: Boolean,
    ) {
        viewModelScope.launch {
            settingsStore.updateCompanionDefaults(depReminderEnabled, depReminderMinutes, liveCompanionEnabled)
            if (!liveCompanionEnabled) {
                dismissActiveCountdown()
            } else {
                OeffiWidgetProvider.updateAll(getApplication())
            }
        }
    }

    fun toggleAlarm(alarmId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleAlarm(alarmId, enabled)
            OeffiWidgetProvider.updateAll(getApplication())
        }
    }

    fun refreshAlarm(alarmId: String) {
        viewModelScope.launch {
            repository.refreshAlarmLive(alarmId, isLiveBackgroundRecheck = false)
            OeffiWidgetProvider.updateAll(getApplication())
        }
    }

    fun saveAlarm(alarm: TransitAlarm, onSaved: () -> Unit) {
        viewModelScope.launch {
            repository.saveAndScheduleAlarm(alarm)
            OeffiWidgetProvider.updateAll(getApplication())
            onSaved()
        }
    }

    fun deleteAlarm(alarmId: String) {
        alarmScheduler.cancelDepartureReminder(alarmId)
        repository.deleteAlarm(alarmId)
        OeffiWidgetProvider.updateAll(getApplication())
    }

    fun selectItinerary(alarmId: String, itinerary: TransitItinerary) {
        repository.selectItineraryForAlarm(alarmId, itinerary)
        OeffiWidgetProvider.updateAll(getApplication())
    }

    fun savePlace(place: Place) {
        repository.savePlace(place)
    }

    fun deletePlace(placeId: String) {
        repository.deletePlace(placeId)
    }

    suspend fun searchPlaces(query: String): List<Place> {
        return repository.searchPlaces(query)
    }

    suspend fun searchUntisSchools(query: String): List<UntisSchool> {
        return runCatching { untisClient.searchSchools(query) }.getOrDefault(emptyList())
    }

    suspend fun connectUntis(
        school: UntisSchool,
        username: String,
        credential: String,
        useLoginKey: Boolean,
    ): Result<UntisConfig> {
        val authRes = if (useLoginKey) {
            untisClient.authenticateWithLoginKey(
                server = school.server,
                schoolLoginName = school.loginName,
                username = username,
                loginKey = credential,
            )
        } else {
            untisClient.authenticate(
                server = school.server,
                schoolLoginName = school.loginName,
                username = username,
                password = credential,
            )
        }
        return authRes.map { session ->
            val cfg = UntisConfig(
                connected = true,
                schoolDisplayName = school.displayName,
                schoolLoginName = school.loginName,
                serverUrl = school.server,
                username = username.trim(),
                password = if (useLoginKey) at.nichtzuspaet.app.data.WebUntisClient.normalizeSecret(credential) else credential,
                useLoginKey = useLoginKey,
                personId = session.personId,
                personType = session.personType,
            )
            settingsStore.setUntisConfig(cfg)
            cfg
        }
    }

    fun disconnectUntis() {
        viewModelScope.launch {
            settingsStore.setUntisConfig(UntisConfig())
        }
    }

    fun syncAllUntisAlarms() {
        viewModelScope.launch {
            alarms.value.filter { it.useUntisTimetable }.forEach { alarm ->
                repository.refreshAlarmLive(alarm.id, isLiveBackgroundRecheck = false)
            }
            OeffiWidgetProvider.updateAll(getApplication())
        }
    }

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
    ): Result<at.nichtzuspaet.app.data.RoutePreviewResult> {
        return repository.previewRoutes(
            originType = originType,
            originPlace = originPlace,
            destinationPlace = destinationPlace,
            targetArrivalHour = targetArrivalHour,
            targetArrivalMinute = targetArrivalMinute,
            arrivalBufferMinutes = arrivalBufferMinutes,
            prepLeadMinutes = prepLeadMinutes,
            repeatDays = repeatDays,
            useUntisTimetable = useUntisTimetable,
        )
    }

    /**
     * Allows starting the optional Live Companion & Departure Reminder manually from Route Detail or Alarm Card.
     */
    fun startLiveCompanionForAlarm(alarm: TransitAlarm) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val leaveMs = alarm.scheduledLeaveEpochMillis ?: (System.currentTimeMillis() + 15 * 60_000L)
            val arrMs = alarm.scheduledArrivalEpochMillis ?: (leaveMs + 35 * 60_000L)
            val lines = alarm.selectedItinerary?.transitLegs
                ?.mapNotNull { it.lineName }
                ?.joinToString(" → ")
                .orEmpty()
            val (stepTitle, stepSub) = AlarmCalculator.describeNextStep(alarm.selectedItinerary, alarm.destinationPlace.label)
            val depRem = if (alarm.departureReminderEnabled) {
                AlarmCalculator.computeDepartureReminderMillis(
                    alarm.selectedItinerary,
                    leaveMs,
                    alarm.departureReminderMinutesBeforeVehicle,
                )?.also { alarmScheduler.scheduleDepartureReminder(alarm.id, it) }
            } else null

            settingsStore.setActiveCountdown(
                ActiveCountdown(
                    alarmId = alarm.id,
                    destinationName = alarm.destinationPlace.label,
                    leaveEpochMillis = leaveMs,
                    arrivalEpochMillis = arrMs,
                    lineSummary = lines.ifBlank { "Öffis" },
                    activeItinerary = alarm.selectedItinerary,
                    nextStepTitle = stepTitle,
                    nextStepSubtitle = stepSub,
                    departureReminderEpochMillis = depRem,
                    lastCheckedEpochMillis = System.currentTimeMillis(),
                )
            )
            OeffiWidgetProvider.updateAll(app)
            ContextCompat.startForegroundService(
                app,
                Intent(app, DepartureCountdownService::class.java).apply {
                    action = DepartureCountdownService.ACTION_START
                    putExtra(DepartureCountdownService.EXTRA_ALARM_ID, alarm.id)
                }
            )
        }
    }

    fun rerouteActiveCompanion() {
        val app = getApplication<Application>()
        ContextCompat.startForegroundService(
            app,
            Intent(app, DepartureCountdownService::class.java).apply {
                action = DepartureCountdownService.ACTION_REROUTE_NOW
            }
        )
    }

    fun acceptCompanionAlternative() {
        val app = getApplication<Application>()
        ContextCompat.startForegroundService(
            app,
            Intent(app, DepartureCountdownService::class.java).apply {
                action = DepartureCountdownService.ACTION_ACCEPT_ALTERNATIVE
            }
        )
    }

    fun dismissActiveCountdown() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            settingsStore.setActiveCountdown(null)
            OeffiWidgetProvider.updateAll(app)
        }
        runCatching {
            app.startService(
                Intent(app, DepartureCountdownService::class.java).apply {
                    action = DepartureCountdownService.ACTION_STOP
                }
            )
        }
    }
}
