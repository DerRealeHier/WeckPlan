package at.nichtzuspaet.app

import android.app.Application
import at.nichtzuspaet.app.alarm.AlarmForegroundService
import at.nichtzuspaet.app.alarm.AlarmScheduler
import at.nichtzuspaet.app.data.LocalDatabase
import at.nichtzuspaet.app.data.LocationHelper
import at.nichtzuspaet.app.data.SettingsStore
import at.nichtzuspaet.app.data.TransitAlarmRepository
import at.nichtzuspaet.app.data.TransitApiClient
import at.nichtzuspaet.app.data.WebUntisClient

class AppContainer(app: Application) {
    val database = LocalDatabase(app)
    val settingsStore = SettingsStore(app)
    val apiClient = TransitApiClient()
    val untisClient = WebUntisClient()
    val locationHelper = LocationHelper(app)
    val alarmScheduler = AlarmScheduler(app)
    val repository = TransitAlarmRepository(
        database = database,
        apiClient = apiClient,
        untisClient = untisClient,
        settingsStore = settingsStore,
        locationHelper = locationHelper,
        alarmScheduler = alarmScheduler,
    )
}

class NichtZuSpaetApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        at.nichtzuspaet.app.data.AppLogger.init(this, isEnabled = false)
        container = AppContainer(this)
        AlarmForegroundService.ensureNotificationChannels(this)
        container.database.purgeExpiredUntisCache()
        at.nichtzuspaet.app.alarm.OfflinePrefetchWorker.enqueuePeriodic(this)
    }
}
