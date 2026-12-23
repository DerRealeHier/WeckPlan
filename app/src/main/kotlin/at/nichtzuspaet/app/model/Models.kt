package at.nichtzuspaet.app.model

import kotlinx.serialization.Serializable

@Serializable
enum class DesignTheme {
    DAY,
    NIGHT,
}

@Serializable
enum class BackgroundStyle(val label: String, val subtitle: String) {
    ANIMATED_SKYLINE("Animierte Skyline", "Fahrende U-Bahn, Bim & Bus"),
    STATIC_SKYLINE("Ruhige Skyline", "Statisches Stadtbild ohne Bewegung"),
    MATERIAL_SOLID("Material", "Schlichte, ruhige Oberfläche"),
    LIQUID_GLASS("Liquid Style", "Sanfte Glas- & Farbtiefe ohne Bewegung"),
}

@Serializable
enum class OriginType {
    SAVED_PLACE,
    CURRENT_GPS,
}

@Serializable
enum class AlarmStatus {
    ON_TIME,
    PULLED_FORWARD,
    OFFLINE_FALLBACK,
    CALCULATING,
}

@Serializable
data class Place(
    val id: String,
    val label: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val isHome: Boolean = false,
)

@Serializable
data class IntermediateStop(
    val name: String,
    val timeIso: String = "",
    val track: String? = null,
)

@Serializable
data class TransitLeg(
    val mode: String, // WALK, TRAM, SUBWAY, RAIL, BUS, REGIONAL_RAIL, etc.
    val lineName: String? = null,
    val lineColorHex: String = "#8a8f98",
    val textColorHex: String = "#ffffff",
    val headsign: String? = null,
    val fromName: String = "",
    val toName: String = "",
    val startTimeIso: String = "",
    val endTimeIso: String = "",
    val durationMinutes: Int = 0,
    val realTime: Boolean = false,
    val delayMinutes: Int = 0,
    val track: String? = null,
    val agencyName: String? = null,
    val cancelled: Boolean = false,
    val intermediateStops: List<IntermediateStop> = emptyList(),
) {
    val isWalk: Boolean
        get() = mode.equals("WALK", ignoreCase = true)
}

@Serializable
data class TransitItinerary(
    val id: String,
    val startTimeIso: String,
    val endTimeIso: String,
    val durationMinutes: Int,
    val transfers: Int,
    val legs: List<TransitLeg>,
    val isOfflineFallback: Boolean = false,
    val delayNote: String? = null,
) {
    val transitLegs: List<TransitLeg>
        get() = legs.filter { !it.isWalk && !it.lineName.isNullOrBlank() }
}

@Serializable
data class TransitAlarm(
    val id: String,
    val enabled: Boolean = true,
    val originType: OriginType = OriginType.SAVED_PLACE,
    val originPlace: Place,
    val destinationPlace: Place,
    val targetArrivalHour: Int = 9,
    val targetArrivalMinute: Int = 0,
    val arrivalBufferMinutes: Int = 8,
    val prepLeadMinutes: Int = 90,
    val maxPullForwardMinutes: Int = 30,
    val repeatDays: Set<Int> = setOf(1, 2, 3, 4, 5), // ISO 1=Mo .. 7=So
    val snoozeMinutes: Int = 5,
    val vibrate: Boolean = true,
    val ringtoneUri: String? = null,
    // Post-wakeup "Losgeh-Wecker" (e.g. 10 min before first vehicle departs)
    val departureReminderEnabled: Boolean = true,
    val departureReminderMinutesBeforeVehicle: Int = 10,
    // Optional battery-friendly live companion notification & widget
    val liveCompanionEnabled: Boolean = true,
    // Optional WebUntis timetable link (auto-adjusts wake time if lessons are cancelled)
    val useUntisTimetable: Boolean = false,
    val untisNote: String? = null,
    val selectedItinerary: TransitItinerary? = null,
    val alternativeItineraries: List<TransitItinerary> = emptyList(),
    val baselineWakeEpochMillis: Long? = null,
    val scheduledWakeEpochMillis: Long? = null,
    val scheduledLeaveEpochMillis: Long? = null,
    val scheduledArrivalEpochMillis: Long? = null,
    val pulledForwardMinutes: Int = 0,
    val status: AlarmStatus = AlarmStatus.ON_TIME,
    val statusMessage: String? = null,
)

@Serializable
data class ActiveCountdown(
    val alarmId: String,
    val destinationName: String,
    val leaveEpochMillis: Long,
    val arrivalEpochMillis: Long,
    val lineSummary: String,
    val activeItinerary: TransitItinerary? = null,
    val nextStepTitle: String = "",
    val nextStepSubtitle: String = "",
    val alternativeSuggestion: String? = null,
    val alternativeItinerary: TransitItinerary? = null,
    val departureReminderEpochMillis: Long? = null,
    val lastCheckedEpochMillis: Long = 0L,
)

@Serializable
data class UntisSchool(
    val displayName: String,
    val loginName: String,
    val server: String,
    val address: String = "",
)

@Serializable
data class UntisConfig(
    val connected: Boolean = false,
    val schoolDisplayName: String = "",
    val schoolLoginName: String = "",
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val useLoginKey: Boolean = false,
    val personId: Int = 0,
    val personType: Int = 5,
)

@Serializable
data class UntisLesson(
    val id: Long = 0L,
    val dateInt: Int = 0,
    val startMinutes: Int = 0, // minutes since midnight, e.g. 8*60 = 480
    val endMinutes: Int = 0,
    val cancelled: Boolean = false,
    val irregular: Boolean = false,
    val substText: String? = null,
)

@Serializable
data class UntisDayResolution(
    val hasLessons: Boolean = false,
    val allCancelled: Boolean = false,
    val firstActiveHour: Int? = null,
    val firstActiveMinute: Int? = null,
    val cancelledBeforeStartCount: Int = 0,
    val note: String? = null,
)

@Serializable
data class CityPreset(
    val id: String,
    val name: String,
    val lat: Double?,
    val lon: Double?,
)

@Serializable
data class AppSettings(
    val designTheme: DesignTheme = DesignTheme.DAY,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.ANIMATED_SKYLINE,
    val debugLoggingEnabled: Boolean = false,
    val defaultPrepLeadMinutes: Int = 90,
    val defaultArrivalBufferMinutes: Int = 8,
    val defaultMaxPullForwardMinutes: Int = 30,
    val defaultDepartureReminderEnabled: Boolean = true,
    val defaultDepartureReminderMinutes: Int = 10,
    val liveCompanionFeatureEnabled: Boolean = true,
    val activeCountdown: ActiveCountdown? = null,
    val untisConfig: UntisConfig = UntisConfig(),
    val cityPresetId: String = "auto",
) {
    companion object {
        val CITY_PRESETS = listOf(
            CityPreset("auto", "Automatisch (Standort / Zuhause)", null, null),
            CityPreset("berlin", "Berlin (BVG / VBB)", 52.5200, 13.4050),
            CityPreset("wien", "Wien (Wiener Linien / ÖBB)", 48.2082, 16.3738),
            CityPreset("muenchen", "München (MVV)", 48.1351, 11.5820),
            CityPreset("hamburg", "Hamburg (HVV)", 53.5511, 9.9937),
            CityPreset("koeln", "Köln / NRW (KVB / VRR)", 50.9375, 6.9603),
            CityPreset("frankfurt", "Frankfurt (RMV)", 50.1109, 8.6821),
            CityPreset("stuttgart", "Stuttgart (VVS)", 48.7758, 9.1829),
            CityPreset("graz", "Graz / Steiermark", 47.0707, 15.4395),
            CityPreset("zuerich", "Zürich (ZVV / SBB)", 47.3769, 8.5417),
        )
    }
}
