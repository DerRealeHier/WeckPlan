package at.nichtzuspaet.app.domain

import at.nichtzuspaet.app.model.AlarmStatus
import at.nichtzuspaet.app.model.TransitAlarm
import at.nichtzuspaet.app.model.TransitItinerary
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

data class ComputedSchedule(
    val baselineWakeEpochMillis: Long,
    val scheduledWakeEpochMillis: Long,
    val scheduledLeaveEpochMillis: Long,
    val scheduledArrivalEpochMillis: Long,
    val pulledForwardMinutes: Int,
    val status: AlarmStatus,
    val statusMessage: String?,
)

object AlarmCalculator {

    val VIENNA_ZONE: ZoneId
        get() = ZoneId.systemDefault()
    private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * Computes the next target arrival date-time strictly in the future such that the
     * resulting wake-up time (approximately targetArrival - arrivalBuffer - estimatedTrip - prepLead)
     * is still in the future. Pass [startFromTomorrow] = true after the user dismisses today's alarm.
     */
    fun nextTargetArrival(
        targetHour: Int,
        targetMinute: Int,
        repeatDays: Set<Int>,
        now: ZonedDateTime = ZonedDateTime.now(VIENNA_ZONE),
        minMinutesBeforeArrival: Long = 5L,
        startFromTomorrow: Boolean = false,
    ): ZonedDateTime {
        val targetTime = LocalTime.of(targetHour.coerceIn(0, 23), targetMinute.coerceIn(0, 59))
        val minStartOffset = if (startFromTomorrow) 1L else 0L
        val earliestAllowedArrival = now.plusMinutes(minMinutesBeforeArrival.coerceAtLeast(1L))

        if (repeatDays.isEmpty()) {
            val candidate = now.plusDays(minStartOffset).with(targetTime).withSecond(0).withNano(0)
            return if (candidate.isAfter(earliestAllowedArrival)) {
                candidate
            } else {
                candidate.plusDays(1)
            }
        }
        for (offset in minStartOffset..8L) {
            val candidate = now.plusDays(offset).with(targetTime).withSecond(0).withNano(0)
            val isoDay = candidate.dayOfWeek.value
            if (isoDay in repeatDays && candidate.isAfter(earliestAllowedArrival)) {
                return candidate
            }
        }
        return now.plusDays(1).with(targetTime).withSecond(0).withNano(0)
    }

    /**
     * Effective arrival deadline = target arrival minus arrival buffer (e.g. 09:00 - 8 min = 08:52).
     */
    fun effectiveArrivalDeadline(targetArrival: ZonedDateTime, arrivalBufferMinutes: Int): ZonedDateTime {
        return targetArrival.minusMinutes(arrivalBufferMinutes.coerceAtLeast(0).toLong())
    }

    /**
     * Computes wake/leave/arrival epoch millis from an itinerary.
     *
     * Smart & safe rule:
     * - On initial calculation ([isLiveRefresh] == false): baseline = leave - prepLead.
     * - On live refresh ([isLiveRefresh] == true): if the new route requires waking earlier
     *   than [existingBaselineWakeMillis], pull forward up to [maxPullForwardMinutes].
     *   Never push the wake time later than the baseline while the user is sleeping.
     */
    fun computeSchedule(
        itinerary: TransitItinerary,
        prepLeadMinutes: Int,
        maxPullForwardMinutes: Int,
        existingBaselineWakeMillis: Long?,
        isLiveRefresh: Boolean,
    ): ComputedSchedule {
        val leaveInstant = parseIsoInstant(itinerary.startTimeIso)
        val arrivalInstant = parseIsoInstant(itinerary.endTimeIso)
        val rawWakeMillis = leaveInstant.minusSeconds(prepLeadMinutes.coerceAtLeast(5) * 60L).toEpochMilli()

        val baseline = if (isLiveRefresh && existingBaselineWakeMillis != null) {
            existingBaselineWakeMillis
        } else {
            rawWakeMillis
        }

        if (!isLiveRefresh) {
            return ComputedSchedule(
                baselineWakeEpochMillis = baseline,
                scheduledWakeEpochMillis = rawWakeMillis,
                scheduledLeaveEpochMillis = leaveInstant.toEpochMilli(),
                scheduledArrivalEpochMillis = arrivalInstant.toEpochMilli(),
                pulledForwardMinutes = 0,
                status = if (itinerary.isOfflineFallback) AlarmStatus.OFFLINE_FALLBACK else AlarmStatus.ON_TIME,
                statusMessage = itinerary.delayNote,
            )
        }

        val maxPullMillis = maxPullForwardMinutes.coerceAtLeast(0) * 60_000L
        return if (rawWakeMillis < baseline) {
            val diffMillis = (baseline - rawWakeMillis).coerceAtMost(maxPullMillis)
            val pulledMinutes = ((diffMillis + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
            val finalWake = baseline - diffMillis
            val delayedLeg = itinerary.transitLegs.firstOrNull { it.delayMinutes > 0 }
            val note = itinerary.delayNote
                ?: delayedLeg?.let { "Verspätung auf der Linie ${it.lineName}" }
                ?: "Frühere Verbindung nötig"
            ComputedSchedule(
                baselineWakeEpochMillis = baseline,
                scheduledWakeEpochMillis = finalWake,
                scheduledLeaveEpochMillis = leaveInstant.toEpochMilli(),
                scheduledArrivalEpochMillis = arrivalInstant.toEpochMilli(),
                pulledForwardMinutes = pulledMinutes,
                status = AlarmStatus.PULLED_FORWARD,
                statusMessage = note,
            )
        } else {
            // Never push wake time later during sleep
            ComputedSchedule(
                baselineWakeEpochMillis = baseline,
                scheduledWakeEpochMillis = baseline,
                scheduledLeaveEpochMillis = leaveInstant.toEpochMilli(),
                scheduledArrivalEpochMillis = arrivalInstant.toEpochMilli(),
                pulledForwardMinutes = 0,
                status = AlarmStatus.ON_TIME,
                statusMessage = null,
            )
        }
    }

    /**
     * Fallback calculation when offline:
     * uses the cached itinerary's departure time if available (recalculating wake time with
     * the alarm's current [prepLeadMinutes]!), or assumes a conservative 35 min Vienna trip.
     */
    fun computeOfflineFallback(
        alarm: TransitAlarm,
        now: ZonedDateTime = ZonedDateTime.now(VIENNA_ZONE),
        defaultTripMinutes: Int = 35,
    ): ComputedSchedule {
        val target = nextTargetArrival(alarm.targetArrivalHour, alarm.targetArrivalMinute, alarm.repeatDays, now)
        val arrival = effectiveArrivalDeadline(target, alarm.arrivalBufferMinutes)
        val defaultLeave = arrival.minusMinutes(defaultTripMinutes.toLong())

        val cachedLeaveMillis = alarm.selectedItinerary?.startTimeIso?.let { parseIsoInstant(it).toEpochMilli() }
            ?.takeIf { it > now.toInstant().toEpochMilli() }
            ?: alarm.scheduledLeaveEpochMillis?.takeIf { it > now.toInstant().toEpochMilli() }
        val cachedArrivalMillis = alarm.selectedItinerary?.endTimeIso?.let { parseIsoInstant(it).toEpochMilli() }
            ?.takeIf { it > now.toInstant().toEpochMilli() }
            ?: alarm.scheduledArrivalEpochMillis?.takeIf { it > now.toInstant().toEpochMilli() }

        val leaveMillis = cachedLeaveMillis ?: defaultLeave.toInstant().toEpochMilli()
        val arrivalMillis = cachedArrivalMillis ?: arrival.toInstant().toEpochMilli()
        val wakeMillis = leaveMillis - alarm.prepLeadMinutes.coerceAtLeast(5) * 60_000L

        return ComputedSchedule(
            baselineWakeEpochMillis = wakeMillis,
            scheduledWakeEpochMillis = wakeMillis,
            scheduledLeaveEpochMillis = leaveMillis,
            scheduledArrivalEpochMillis = arrivalMillis,
            pulledForwardMinutes = 0,
            status = AlarmStatus.OFFLINE_FALLBACK,
            statusMessage = "Offline-Plan (letzte sichere Zeit)",
        )
    }

    fun parseIsoInstant(iso: String): Instant {
        return runCatching { Instant.parse(iso) }
            .recoverCatching { ZonedDateTime.parse(iso).toInstant() }
            .getOrElse { Instant.now() }
    }

    fun formatTime(epochMillis: Long, zone: ZoneId = VIENNA_ZONE): String {
        return Instant.ofEpochMilli(epochMillis).atZone(zone).format(TIME_FMT)
    }

    fun formatIsoTime(iso: String, zone: ZoneId = VIENNA_ZONE): String {
        return parseIsoInstant(iso).atZone(zone).format(TIME_FMT)
    }

    fun formatCountdown(targetEpochMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diffMin = Duration.ofMillis((targetEpochMillis - nowMillis).coerceAtLeast(0L)).toMinutes()
        val hours = diffMin / 60
        val mins = diffMin % 60
        return when {
            hours > 0 -> "$hours h $mins min"
            mins > 0 -> "$mins min"
            else -> "jetzt"
        }
    }

    fun formatRepeatDays(days: Set<Int>): String {
        if (days.isEmpty()) return "Einmalig"
        val sorted = days.sorted()
        if (sorted == listOf(1, 2, 3, 4, 5)) return "Mo–Fr"
        if (sorted == listOf(6, 7)) return "Sa–So"
        if (sorted.size == 7) return "Täglich"
        val labels = mapOf(1 to "Mo", 2 to "Di", 3 to "Mi", 4 to "Do", 5 to "Fr", 6 to "Sa", 7 to "So")
        return sorted.mapNotNull { labels[it] }.joinToString(", ")
    }

    /**
     * Computes the post-wakeup "Losgeh-Wecker" trigger time:
     * [minutesBeforeVehicle] before the FIRST transit vehicle departs (or before leave time if walk-only).
     */
    fun computeDepartureReminderMillis(
        itinerary: TransitItinerary?,
        fallbackLeaveMillis: Long?,
        minutesBeforeVehicle: Int,
    ): Long? {
        val firstVehicleStart = itinerary?.transitLegs?.firstOrNull()?.startTimeIso?.let {
            parseIsoInstant(it).toEpochMilli()
        } ?: fallbackLeaveMillis ?: return null
        return firstVehicleStart - minutesBeforeVehicle.coerceAtLeast(1) * 60_000L
    }

    /**
     * Computes a human-readable "Where to go next" step for the Live Companion notification & widget.
     */
    fun describeNextStep(
        itinerary: TransitItinerary?,
        destinationName: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Pair<String, String> {
        if (itinerary == null || itinerary.legs.isEmpty()) {
            return "Unterwegs nach $destinationName" to "Verbindung wird geprüft"
        }
        val upcomingOrCurrent = itinerary.legs.firstOrNull { leg ->
            parseIsoInstant(leg.endTimeIso).toEpochMilli() > nowMillis
        } ?: return "Ziel erreicht: $destinationName" to "Ankunft ${formatIsoTime(itinerary.endTimeIso)}"

        val startMs = parseIsoInstant(upcomingOrCurrent.startTimeIso).toEpochMilli()
        val endMs = parseIsoInstant(upcomingOrCurrent.endTimeIso).toEpochMilli()

        return if (upcomingOrCurrent.isWalk) {
            val nextTransit = itinerary.legs.dropWhile { it != upcomingOrCurrent }.drop(1).firstOrNull { !it.isWalk }
            val title = if (nextTransit != null) {
                "Zu Fuß zu ${nextTransit.fromName} (${upcomingOrCurrent.durationMinutes} min)"
            } else {
                "Zu Fuß nach $destinationName (${upcomingOrCurrent.durationMinutes} min)"
            }
            val sub = if (nextTransit != null) {
                val trackPart = nextTransit.track?.let { " · Steig $it" }.orEmpty()
                "Danach ${nextTransit.lineName} um ${formatIsoTime(nextTransit.startTimeIso)}$trackPart"
            } else {
                "Ankunft ${formatTime(endMs)}"
            }
            title to sub
        } else {
            val trackPart = upcomingOrCurrent.track?.let { " · Steig $it" }.orEmpty()
            val delayPart = if (upcomingOrCurrent.delayMinutes > 0) " (+${upcomingOrCurrent.delayMinutes} min)" else ""
            if (startMs > nowMillis) {
                val inMin = formatCountdown(startMs, nowMillis)
                "${upcomingOrCurrent.lineName} ab ${upcomingOrCurrent.fromName} in $inMin" to
                    "Richtung ${upcomingOrCurrent.headsign ?: upcomingOrCurrent.toName}$trackPart$delayPart"
            } else {
                "In ${upcomingOrCurrent.lineName} → aussteigen bei ${upcomingOrCurrent.toName}" to
                    "Ankunft Halt ${formatTime(endMs)}$delayPart"
            }
        }
    }

    /**
     * Returns authentic DACH transit line badge colors (backgroundHex, textHex).
     * Prefers official GTFS routeColor from Transitous (works for BVG, MVV, HVV, Wiener Linien, ÖBB, SBB),
     * with crisp fallbacks for well-known lines & modes.
     */
    fun viennaLineColors(mode: String, lineName: String?, apiColorHex: String?): Pair<String, String> {
        val upper = lineName?.trim()?.uppercase().orEmpty()
        if (!apiColorHex.isNullOrBlank()) {
            val clean = if (apiColorHex.startsWith("#")) apiColorHex.uppercase() else "#${apiColorHex.uppercase()}"
            if (clean.length == 7 && clean != "#000000" && clean != "#FFFFFF") {
                val textCol = if (isLightHexColor(clean)) "#1B1000" else "#FFFFFF"
                return clean to textCol
            }
        }
        return when {
            upper == "U1" -> "#E20613" to "#FFFFFF"
            upper == "U2" -> "#A762A3" to "#FFFFFF"
            upper == "U3" -> "#EF7C00" to "#1B1000"
            upper == "U4" -> "#00963F" to "#FFFFFF"
            upper == "U5" -> "#00A19A" to "#FFFFFF"
            upper == "U6" -> "#8A5A1C" to "#FFFFFF"
            upper == "U7" -> "#528DBA" to "#FFFFFF"
            upper == "U8" -> "#224F86" to "#FFFFFF"
            upper == "U9" -> "#F3791D" to "#1B1000"
            upper.startsWith("S") && upper.drop(1).all { it.isDigit() } -> "#007CC3" to "#FFFFFF"
            upper.startsWith("REX") || upper.startsWith("RJ") || upper.startsWith("ICE") ||
                upper.startsWith("IC") || upper.startsWith("EC") || upper.startsWith("RE") ||
                upper.startsWith("RB") || upper.startsWith("CJX") -> "#C4121A" to "#FFFFFF"
            mode.equals("TRAM", ignoreCase = true) -> "#B5121B" to "#FFFFFF"
            mode.equals("BUS", ignoreCase = true) -> "#7A1C79" to "#FFFFFF"
            mode.equals("RAIL", ignoreCase = true) || mode.equals("REGIONAL_RAIL", ignoreCase = true) -> "#007CC3" to "#FFFFFF"
            else -> "#B5121B" to "#FFFFFF"
        }
    }

    private fun isLightHexColor(hex: String): Boolean {
        return runCatching {
            val r = hex.substring(1, 3).toInt(16)
            val g = hex.substring(3, 5).toInt(16)
            val b = hex.substring(5, 7).toInt(16)
            val luma = 0.299 * r + 0.587 * g + 0.114 * b
            luma > 165.0
        }.getOrDefault(false)
    }
}
