package at.nichtzuspaet.app.data

import at.nichtzuspaet.app.domain.AlarmCalculator
import at.nichtzuspaet.app.model.IntermediateStop
import at.nichtzuspaet.app.model.Place
import at.nichtzuspaet.app.model.TransitItinerary
import at.nichtzuspaet.app.model.TransitLeg
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Duration
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.TimeUnit

class TransitApiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun searchPlaces(
        query: String,
        biasLat: Double? = null,
        biasLon: Double? = null,
    ): List<Place> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        coroutineScope {
            val photonDeferred = async { runCatching { searchPhotonAddresses(trimmed, biasLat, biasLon) }.getOrDefault(emptyList()) }
            val transitDeferred = async { runCatching { searchTransitousStops(trimmed, biasLat, biasLon) }.getOrDefault(emptyList()) }

            val addresses = photonDeferred.await()
            val stops = transitDeferred.await()

            val looksLikeHouseNumber = Regex("\\d+").containsMatchIn(trimmed)
            val combined = if (looksLikeHouseNumber) {
                addresses + stops
            } else {
                // Interleave stops & addresses so both exact stops and street addresses are immediately visible
                buildList {
                    val maxLen = maxOf(stops.size, addresses.size)
                    for (i in 0 until maxLen) {
                        if (i < stops.size) add(stops[i])
                        if (i < addresses.size) add(addresses[i])
                    }
                }
            }
            combined
                .distinctBy { "${it.label.lowercase()}_${"%.4f".format(it.lat)}_${"%.4f".format(it.lon)}" }
                .take(10)
        }
    }

    private fun searchPhotonAddresses(
        query: String,
        biasLat: Double?,
        biasLon: Double?,
    ): List<Place> {
        val urlBuilder = "https://photon.komoot.io/api/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("lang", "de")
            .addQueryParameter("limit", "6")
        if (biasLat != null && biasLon != null) {
            urlBuilder.addQueryParameter("lat", biasLat.toString())
            urlBuilder.addQueryParameter("lon", biasLon.toString())
        }
        val req = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", "WeckPlanAndroid/1.2 (DACH Transit Alarm)")
            .build()

        return httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val root = json.parseToJsonElement(res.body?.string().orEmpty()).jsonObject
            val features = root["features"]?.jsonArray ?: return emptyList()
            val seen = HashSet<String>()
            features.mapNotNull { el ->
                val obj = el.jsonObject
                val coords = obj["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: return@mapNotNull null
                val lon = coords.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                val lat = coords.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                val props = obj["properties"]?.jsonObject ?: return@mapNotNull null

                val name = props["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val street = props["street"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val house = props["housenumber"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val postcode = props["postcode"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val city = props["city"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: props["locality"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: props["town"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: ""

                val streetLine = listOf(street, house).filter { it.isNotBlank() }.joinToString(" ")
                val cityLine = listOf(postcode, city).filter { it.isNotBlank() }.joinToString(" ")

                val primaryLabel = when {
                    streetLine.isNotBlank() && name.isBlank() -> streetLine
                    streetLine.isNotBlank() && house.isNotBlank() -> streetLine
                    name.isNotBlank() -> name
                    else -> cityLine
                }
                if (primaryLabel.isBlank()) return@mapNotNull null

                val dedupKey = "${primaryLabel.lowercase()}|${cityLine.lowercase()}"
                if (!seen.add(dedupKey)) return@mapNotNull null

                val fullSubtitle = buildList {
                    if (name.isNotBlank() && name != primaryLabel) add(name)
                    if (streetLine.isNotBlank() && streetLine != primaryLabel) add(streetLine)
                    if (cityLine.isNotBlank()) add(cityLine)
                }.joinToString(", ")

                Place(
                    id = "osm_${lat}_${lon}",
                    label = primaryLabel,
                    name = if (fullSubtitle.isNotBlank()) "$primaryLabel · $fullSubtitle" else primaryLabel,
                    lat = lat,
                    lon = lon,
                )
            }
        }
    }

    private fun searchTransitousStops(
        query: String,
        biasLat: Double?,
        biasLon: Double?,
    ): List<Place> {
        val urlBuilder = "https://api.transitous.org/api/v1/geocode".toHttpUrl().newBuilder()
            .addQueryParameter("text", query)
            .addQueryParameter("language", "de")
        if (biasLat != null && biasLon != null) {
            urlBuilder.addQueryParameter("place", "$biasLat,$biasLon")
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", "WeckPlanAndroid/1.2 (DACH Transit Alarm)")
            .build()

        return httpClient.newCall(request).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val body = res.body?.string().orEmpty()
            val items = json.decodeFromString<List<TransitousGeocodeItem>>(body)
            items.take(6).map { item ->
                val subtitle = buildList {
                    if (!item.street.isNullOrBlank()) {
                        add(listOfNotNull(item.street, item.houseNumber).joinToString(" "))
                    }
                    if (!item.zip.isNullOrBlank() || !item.city.isNullOrBlank()) {
                        add(listOfNotNull(item.zip, item.city).joinToString(" "))
                    }
                }.joinToString(", ")
                val displayName = if (subtitle.isNotBlank() && !item.name.contains(subtitle, ignoreCase = true)) {
                    "Haltestelle · ${item.name}, $subtitle"
                } else {
                    "Haltestelle · ${item.name}"
                }
                Place(
                    id = item.id ?: UUID.randomUUID().toString(),
                    label = item.name,
                    name = displayName,
                    lat = item.lat,
                    lon = item.lon,
                )
            }
        }
    }

    /**
     * Plans door-to-door Vienna / Austria transit routes arriving by [arriveBy] (Wiener Linien + ÖBB + VOR).
     */
    suspend fun planRoutes(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        arriveBy: ZonedDateTime,
    ): List<TransitItinerary> = planInternal(
        fromLat = fromLat,
        fromLon = fromLon,
        toLat = toLat,
        toLon = toLon,
        time = arriveBy,
        isArriveBy = true,
    )

    /**
     * Plans fastest door-to-door routes departing NOW (used by Live Companion if user missed a bus/tram or on major delay).
     */
    suspend fun planRoutesDepartingAt(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        departAt: ZonedDateTime = ZonedDateTime.now(AlarmCalculator.VIENNA_ZONE),
    ): List<TransitItinerary> = planInternal(
        fromLat = fromLat,
        fromLon = fromLon,
        toLat = toLat,
        toLon = toLon,
        time = departAt,
        isArriveBy = false,
    )

    private suspend fun planInternal(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        time: ZonedDateTime,
        isArriveBy: Boolean,
    ): List<TransitItinerary> = withContext(Dispatchers.IO) {
        val isoUtc = DateTimeFormatter.ISO_INSTANT.format(time.withZoneSameInstant(ZoneOffset.UTC).toInstant())

        val url = "https://api.transitous.org/api/v1/plan".toHttpUrl().newBuilder()
            .addQueryParameter("fromPlace", "$fromLat,$fromLon")
            .addQueryParameter("toPlace", "$toLat,$toLon")
            .addQueryParameter("time", isoUtc)
            .addQueryParameter("arriveBy", isArriveBy.toString())
            .addQueryParameter("transitModes", "TRANSIT")
            .addQueryParameter("pedestrianProfile", "FOOT")
            .addQueryParameter("detailedTransfers", "true")
            .addQueryParameter("numItineraries", "4")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "OeffiWeckerAndroid/1.0 (Vienna Transit Alarm)")
            .build()

        val response = httpClient.newCall(request).execute()
        response.use { res ->
            if (!res.isSuccessful) {
                throw IllegalStateException("Transit API HTTP ${res.code}")
            }
            val body = res.body?.string().orEmpty()
            val parsed = json.decodeFromString<TransitousPlanResponse>(body)
            val deadlineInstant = time.toInstant()

            val mapped = parsed.itineraries.mapIndexed { idx, it ->
                val legs = it.legs.map { leg ->
                    val startI = AlarmCalculator.parseIsoInstant(leg.startTime)
                    val endI = AlarmCalculator.parseIsoInstant(leg.endTime)
                    val durMin = Duration.between(startI, endI).toMinutes().toInt().coerceAtLeast(1)
                    val delayMin = if (!leg.scheduledStartTime.isNullOrBlank()) {
                        val sched = AlarmCalculator.parseIsoInstant(leg.scheduledStartTime)
                        Duration.between(sched, startI).toMinutes().toInt().coerceAtLeast(0)
                    } else {
                        0
                    }
                    val (bgHex, fgHex) = if (leg.mode.equals("WALK", ignoreCase = true)) {
                        "#8A8F98" to "#FFFFFF"
                    } else {
                        AlarmCalculator.viennaLineColors(leg.mode, leg.routeShortName, leg.routeColor)
                    }
                    val stops = leg.intermediateStops.map { st ->
                        IntermediateStop(
                            name = st.name.orEmpty(),
                            timeIso = st.departure ?: st.arrival ?: "",
                            track = st.track,
                        )
                    }
                    TransitLeg(
                        mode = leg.mode,
                        lineName = leg.routeShortName,
                        lineColorHex = bgHex,
                        textColorHex = fgHex,
                        headsign = leg.headsign,
                        fromName = leg.from?.name ?: "Start",
                        toName = leg.to?.name ?: "Ziel",
                        startTimeIso = leg.startTime,
                        endTimeIso = leg.endTime,
                        durationMinutes = durMin,
                        realTime = leg.realTime,
                        delayMinutes = delayMin,
                        track = leg.from?.track ?: leg.from?.scheduledTrack,
                        agencyName = leg.agencyName,
                        cancelled = leg.cancelled,
                        intermediateStops = stops,
                    )
                }
                val cancelledLeg = legs.firstOrNull { !it.isWalk && it.cancelled }
                val delayedLeg = legs.firstOrNull { !it.isWalk && it.delayMinutes >= 2 }
                TransitItinerary(
                    id = it.id ?: "itin-$idx-${it.startTime}",
                    startTimeIso = it.startTime,
                    endTimeIso = it.endTime,
                    durationMinutes = (it.duration / 60).coerceAtLeast(1),
                    transfers = it.transfers,
                    legs = legs,
                    isOfflineFallback = false,
                    delayNote = when {
                        cancelledLeg != null -> "Ausfall auf Linie ${cancelledLeg.lineName}"
                        delayedLeg != null -> "Verspätung +${delayedLeg.delayMinutes} min auf Linie ${delayedLeg.lineName}"
                        else -> null
                    },
                )
            }

            if (isArriveBy) {
                // Filter out absurd multi-hour or next-day routes (> 4h duration or > 2h off target)
                val reasonable = mapped.filter { isReasonableArriveBy(it, deadlineInstant) }
                if (reasonable.size < mapped.size) {
                    AppLogger.log("Transit", "Filtered ${mapped.size - reasonable.size} unrealistic arriveBy routes")
                }
                val onTime = reasonable
                    .filter { !AlarmCalculator.parseIsoInstant(it.endTimeIso).isAfter(deadlineInstant.plusSeconds(60)) }
                    .sortedByDescending { AlarmCalculator.parseIsoInstant(it.startTimeIso) }
                val fallback = reasonable.sortedBy {
                    kotlin.math.abs(Duration.between(AlarmCalculator.parseIsoInstant(it.endTimeIso), deadlineInstant).toMinutes())
                }
                (onTime + fallback).distinctBy { "${it.startTimeIso}-${it.endTimeIso}" }.take(4)
            } else {
                // Departing NOW (e.g. missed bus/tram): reject routes departing > 90 min from now or lasting > 3h
                val reasonable = mapped.filter { isReasonableDepartNow(it, deadlineInstant) }
                if (reasonable.size < mapped.size) {
                    AppLogger.log("Transit", "Filtered ${mapped.size - reasonable.size} unrealistic departNow routes (e.g. next-day/20h)")
                }
                reasonable
                    .sortedBy { AlarmCalculator.parseIsoInstant(it.endTimeIso) }
                    .distinctBy { "${it.startTimeIso}-${it.endTimeIso}" }
                    .take(4)
            }
        }
    }

    companion object {
        const val MAX_TRIP_DURATION_MINUTES = 240 // 4 hours max
        const val MAX_REROUTE_WAIT_MINUTES = 90L // don't suggest a bus leaving > 90 min from now
        const val MAX_REROUTE_DURATION_MINUTES = 180 // 3 hours max for live reroute

        fun isReasonableArriveBy(
            itinerary: TransitItinerary,
            deadline: java.time.Instant,
            now: java.time.Instant = java.time.Instant.now(),
        ): Boolean {
            if (itinerary.durationMinutes > MAX_TRIP_DURATION_MINUTES) return false
            val start = AlarmCalculator.parseIsoInstant(itinerary.startTimeIso)
            // Never suggest a route that already departed in the past!
            if (start.isBefore(now.minusSeconds(60))) return false
            val end = AlarmCalculator.parseIsoInstant(itinerary.endTimeIso)
            val diffMin = Duration.between(deadline, end).toMinutes()
            return diffMin in -120L..45L
        }

        fun isReasonableDepartNow(
            itinerary: TransitItinerary,
            departFrom: java.time.Instant,
        ): Boolean {
            if (itinerary.durationMinutes > MAX_REROUTE_DURATION_MINUTES) return false
            val start = AlarmCalculator.parseIsoInstant(itinerary.startTimeIso)
            val waitMin = Duration.between(departFrom, start).toMinutes()
            return waitMin in -5L..MAX_REROUTE_WAIT_MINUTES
        }
    }
}

@Serializable
private data class TransitousGeocodeItem(
    val id: String? = null,
    val name: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val street: String? = null,
    val houseNumber: String? = null,
    val zip: String? = null,
    val city: String? = null,
)

@Serializable
private data class TransitousPlanResponse(
    val itineraries: List<TransitousItineraryDto> = emptyList(),
)

@Serializable
private data class TransitousItineraryDto(
    val id: String? = null,
    val duration: Int = 0,
    val startTime: String = "",
    val endTime: String = "",
    val transfers: Int = 0,
    val legs: List<TransitousLegDto> = emptyList(),
)

@Serializable
private data class TransitousLegDto(
    val mode: String = "WALK",
    val startTime: String = "",
    val endTime: String = "",
    val scheduledStartTime: String? = null,
    val scheduledEndTime: String? = null,
    val realTime: Boolean = false,
    val cancelled: Boolean = false,
    val agencyName: String? = null,
    val routeShortName: String? = null,
    val routeColor: String? = null,
    val headsign: String? = null,
    val from: TransitousPlaceDto? = null,
    val to: TransitousPlaceDto? = null,
    val intermediateStops: List<TransitousPlaceDto> = emptyList(),
)

@Serializable
private data class TransitousPlaceDto(
    val name: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val track: String? = null,
    val scheduledTrack: String? = null,
    val arrival: String? = null,
    val departure: String? = null,
)
