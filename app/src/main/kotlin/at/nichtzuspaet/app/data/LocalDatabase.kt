package at.nichtzuspaet.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.AlarmStatus
import at.nichtzuspaet.app.model.OriginType
import at.nichtzuspaet.app.model.Place
import at.nichtzuspaet.app.model.TransitAlarm
import at.nichtzuspaet.app.model.TransitItinerary
import at.nichtzuspaet.app.model.TransitLeg
import at.nichtzuspaet.app.model.UntisDayResolution
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.ZonedDateTime

class LocalDatabase(context: Context) : SQLiteOpenHelper(context, "nicht_zu_spaet.db", null, 2) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _places = MutableStateFlow<List<Place>>(emptyList())
    val places: StateFlow<List<Place>> = _places.asStateFlow()

    private val _alarms = MutableStateFlow<List<TransitAlarm>>(emptyList())
    val alarms: StateFlow<List<TransitAlarm>> = _alarms.asStateFlow()

    init {
        ensureSeedData()
        reloadAll()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE places (
                id TEXT PRIMARY KEY,
                payload TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS alarms (
                id TEXT PRIMARY KEY,
                payload TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS untis_day_cache (
                date_iso TEXT PRIMARY KEY,
                payload TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS untis_day_cache (
                    date_iso TEXT PRIMARY KEY,
                    payload TEXT NOT NULL
                )
                """.trimIndent()
            )
        }
    }

    fun saveUntisDayCache(date: LocalDate, resolution: UntisDayResolution) {
        val cv = ContentValues().apply {
            put("date_iso", date.toString())
            put("payload", json.encodeToString(resolution))
        }
        writableDatabase.insertWithOnConflict("untis_day_cache", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        purgeExpiredUntisCache()
    }

    fun getUntisDayCache(date: LocalDate): UntisDayResolution? {
        purgeExpiredUntisCache()
        readableDatabase.rawQuery(
            "SELECT payload FROM untis_day_cache WHERE date_iso = ?",
            arrayOf(date.toString()),
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return runCatching { json.decodeFromString<UntisDayResolution>(cursor.getString(0)) }.getOrNull()
            }
        }
        return null
    }

    /**
     * Automatically deletes all cached WebUntis day entries older than today so no stale data piles up.
     */
    fun purgeExpiredUntisCache(today: LocalDate = LocalDate.now()) {
        val deleted = writableDatabase.delete("untis_day_cache", "date_iso < ?", arrayOf(today.toString()))
        if (deleted > 0) {
            AppLogger.log("Cache", "$deleted veraltete Offline-Stundenpläne gelöscht")
        }
    }

    private fun ensureSeedData() {
        if (readPlacesFromDb().isEmpty()) {
            val home = Place(
                id = "place_home",
                label = "Zuhause",
                name = "Wien Westbahnhof",
                lat = 48.1966,
                lon = 16.3378,
                isHome = true,
            )
            val uni = Place(
                id = "place_uni",
                label = "Uni",
                name = "Universität Wien, Universitätsring 1",
                lat = 48.2132,
                lon = 16.3600,
            )
            val work = Place(
                id = "place_work",
                label = "Arbeit",
                name = "Wien Hauptbahnhof",
                lat = 48.1852,
                lon = 16.3765,
            )
            listOf(home, uni, work).forEach { upsertPlaceInternal(it) }

            if (readAlarmsFromDb().isEmpty()) {
                val now = ZonedDateTime.now(AlarmCalculator.VIENNA_ZONE)
                val targetUni = AlarmCalculator.nextTargetArrival(9, 0, setOf(1, 2, 3, 4, 5), now)
                val arrUni = targetUni.minusMinutes(8)
                val leaveUni = arrUni.minusMinutes(37)
                val wakeUni = leaveUni.minusMinutes(90)

                val sampleItin = TransitItinerary(
                    id = "seed_itin_1",
                    startTimeIso = leaveUni.toInstant().toString(),
                    endTimeIso = arrUni.toInstant().toString(),
                    durationMinutes = 37,
                    transfers = 1,
                    legs = listOf(
                        TransitLeg("WALK", null, "#8A8F98", "#FFFFFF", null, "Zuhause", "Breitensee", leaveUni.toInstant().toString(), leaveUni.plusMinutes(4).toInstant().toString(), 4),
                        TransitLeg("TRAM", "49", "#B5121B", "#FFFFFF", "Ring, Volkstheater", "Breitensee", "Hütteldorfer Straße", leaveUni.plusMinutes(4).toInstant().toString(), leaveUni.plusMinutes(20).toInstant().toString(), 16, realTime = true),
                        TransitLeg("SUBWAY", "U3", "#EF7C00", "#1B1000", "Simmering", "Hütteldorfer Straße", "Herrengasse", leaveUni.plusMinutes(20).toInstant().toString(), leaveUni.plusMinutes(32).toInstant().toString(), 12, realTime = true),
                        TransitLeg("WALK", null, "#8A8F98", "#FFFFFF", null, "Herrengasse", "Uni Wien", leaveUni.plusMinutes(32).toInstant().toString(), arrUni.toInstant().toString(), 5),
                    ),
                )
                val alarm1 = TransitAlarm(
                    id = "alarm_uni_seed",
                    enabled = true,
                    originType = OriginType.SAVED_PLACE,
                    originPlace = home,
                    destinationPlace = uni,
                    targetArrivalHour = 9,
                    targetArrivalMinute = 0,
                    arrivalBufferMinutes = 8,
                    prepLeadMinutes = 90,
                    maxPullForwardMinutes = 30,
                    repeatDays = setOf(1, 2, 3, 4, 5),
                    selectedItinerary = sampleItin,
                    baselineWakeEpochMillis = wakeUni.toInstant().toEpochMilli(),
                    scheduledWakeEpochMillis = wakeUni.toInstant().toEpochMilli(),
                    scheduledLeaveEpochMillis = leaveUni.toInstant().toEpochMilli(),
                    scheduledArrivalEpochMillis = arrUni.toInstant().toEpochMilli(),
                    status = AlarmStatus.ON_TIME,
                )
                upsertAlarmInternal(alarm1)
            }
        }
    }

    fun reloadAll() {
        _places.value = readPlacesFromDb()
        _alarms.value = readAlarmsFromDb().sortedBy { it.scheduledWakeEpochMillis ?: Long.MAX_VALUE }
    }

    private fun readPlacesFromDb(): List<Place> {
        val result = mutableListOf<Place>()
        readableDatabase.rawQuery("SELECT payload FROM places", null).use { cursor ->
            while (cursor.moveToNext()) {
                runCatching { json.decodeFromString<Place>(cursor.getString(0)) }
                    .onSuccess { result.add(it) }
            }
        }
        return result.sortedByDescending { it.isHome }
    }

    private fun readAlarmsFromDb(): List<TransitAlarm> {
        val result = mutableListOf<TransitAlarm>()
        readableDatabase.rawQuery("SELECT payload FROM alarms", null).use { cursor ->
            while (cursor.moveToNext()) {
                runCatching { json.decodeFromString<TransitAlarm>(cursor.getString(0)) }
                    .onSuccess { result.add(it) }
            }
        }
        return result
    }

    private fun upsertPlaceInternal(place: Place) {
        val cv = ContentValues().apply {
            put("id", place.id)
            put("payload", json.encodeToString(place))
        }
        writableDatabase.insertWithOnConflict("places", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun upsertAlarmInternal(alarm: TransitAlarm) {
        val cv = ContentValues().apply {
            put("id", alarm.id)
            put("payload", json.encodeToString(alarm))
        }
        writableDatabase.insertWithOnConflict("alarms", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun savePlace(place: Place) {
        if (place.isHome) {
            // Ensure only one home place
            readPlacesFromDb().filter { it.isHome && it.id != place.id }.forEach {
                upsertPlaceInternal(it.copy(isHome = false))
            }
        }
        upsertPlaceInternal(place)
        reloadAll()
    }

    fun deletePlace(placeId: String) {
        writableDatabase.delete("places", "id = ?", arrayOf(placeId))
        reloadAll()
    }

    fun saveAlarm(alarm: TransitAlarm) {
        upsertAlarmInternal(alarm)
        reloadAll()
    }

    fun getAlarmById(id: String): TransitAlarm? {
        return readAlarmsFromDb().firstOrNull { it.id == id }
    }

    fun getAllAlarmsSnapshot(): List<TransitAlarm> = readAlarmsFromDb()

    fun deleteAlarm(alarmId: String) {
        writableDatabase.delete("alarms", "id = ?", arrayOf(alarmId))
        reloadAll()
    }
}
