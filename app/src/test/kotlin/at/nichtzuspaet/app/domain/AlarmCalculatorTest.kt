package at.nichtzuspaet.app.domain

import at.nichtzuspaet.app.data.AppUpdater
import at.nichtzuspaet.app.data.TransitApiClient
import at.nichtzuspaet.app.data.WebUntisClient
import at.nichtzuspaet.app.model.AlarmStatus
import at.nichtzuspaet.app.model.TransitItinerary
import at.nichtzuspaet.app.model.TransitLeg
import at.nichtzuspaet.app.model.UntisLesson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class AlarmCalculatorTest {

    @Test
    fun `effectiveArrivalDeadline subtracts arrival buffer`() {
        val target = ZonedDateTime.of(2026, 12, 17, 9, 0, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val deadline = AlarmCalculator.effectiveArrivalDeadline(target, 8)
        assertEquals(8, deadline.hour)
        assertEquals(52, deadline.minute)
    }

    @Test
    fun `initial computeSchedule subtracts 90 min prep lead from departure`() {
        val leave = ZonedDateTime.of(2026, 12, 17, 8, 15, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val arr = ZonedDateTime.of(2026, 12, 17, 8, 52, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val itin = TransitItinerary(
            id = "t1",
            startTimeIso = leave.toInstant().toString(),
            endTimeIso = arr.toInstant().toString(),
            durationMinutes = 37,
            transfers = 1,
            legs = emptyList(),
        )
        val schedule = AlarmCalculator.computeSchedule(
            itinerary = itin,
            prepLeadMinutes = 90,
            maxPullForwardMinutes = 30,
            existingBaselineWakeMillis = null,
            isLiveRefresh = false,
        )
        assertEquals("06:45", AlarmCalculator.formatTime(schedule.scheduledWakeEpochMillis))
        assertEquals(AlarmStatus.ON_TIME, schedule.status)
        assertEquals(0, schedule.pulledForwardMinutes)
    }

    @Test
    fun `live refresh pulls alarm forward on disruption and clamps to maxPullForwardMinutes`() {
        val baselineWake = ZonedDateTime.of(2026, 12, 17, 6, 45, 0, 0, AlarmCalculator.VIENNA_ZONE).toInstant().toEpochMilli()
        val earlierLeave = ZonedDateTime.of(2026, 12, 17, 7, 30, 0, 0, AlarmCalculator.VIENNA_ZONE) // raw wake 06:00 -> 45 min earlier, clamped to 30 min -> 06:15
        val arr = ZonedDateTime.of(2026, 12, 17, 8, 50, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val itin = TransitItinerary(
            id = "t2",
            startTimeIso = earlierLeave.toInstant().toString(),
            endTimeIso = arr.toInstant().toString(),
            durationMinutes = 80,
            transfers = 1,
            legs = listOf(TransitLeg("TRAM", "49", delayMinutes = 12)),
        )
        val schedule = AlarmCalculator.computeSchedule(
            itinerary = itin,
            prepLeadMinutes = 90,
            maxPullForwardMinutes = 30,
            existingBaselineWakeMillis = baselineWake,
            isLiveRefresh = true,
        )
        assertEquals("06:15", AlarmCalculator.formatTime(schedule.scheduledWakeEpochMillis))
        assertEquals(AlarmStatus.PULLED_FORWARD, schedule.status)
        assertEquals(30, schedule.pulledForwardMinutes)
        assertEquals("Verspätung auf der Linie 49", schedule.statusMessage)
    }

    @Test
    fun `live refresh never pushes wake time later during sleep`() {
        val baselineWake = ZonedDateTime.of(2026, 12, 17, 6, 45, 0, 0, AlarmCalculator.VIENNA_ZONE).toInstant().toEpochMilli()
        val laterLeave = ZonedDateTime.of(2026, 12, 17, 8, 25, 0, 0, AlarmCalculator.VIENNA_ZONE) // raw wake 06:55
        val arr = ZonedDateTime.of(2026, 12, 17, 8, 52, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val itin = TransitItinerary(
            id = "t3",
            startTimeIso = laterLeave.toInstant().toString(),
            endTimeIso = arr.toInstant().toString(),
            durationMinutes = 27,
            transfers = 0,
            legs = emptyList(),
        )
        val schedule = AlarmCalculator.computeSchedule(
            itinerary = itin,
            prepLeadMinutes = 90,
            maxPullForwardMinutes = 30,
            existingBaselineWakeMillis = baselineWake,
            isLiveRefresh = true,
        )
        assertEquals("06:45", AlarmCalculator.formatTime(schedule.scheduledWakeEpochMillis))
        assertEquals(AlarmStatus.ON_TIME, schedule.status)
        assertEquals(0, schedule.pulledForwardMinutes)
    }

    @Test
    fun `viennaLineColors maps U3, Tram 49 and S-Bahn accurately`() {
        assertEquals("#EF7C00" to "#1B1000", AlarmCalculator.viennaLineColors("SUBWAY", "U3", null))
        assertEquals("#B5121B" to "#FFFFFF", AlarmCalculator.viennaLineColors("TRAM", "49", null))
        assertEquals("#007CC3" to "#FFFFFF", AlarmCalculator.viennaLineColors("RAIL", "S45", null))
    }

    @Test
    fun `computeDepartureReminderMillis triggers 10 min before first vehicle`() {
        val walkStart = ZonedDateTime.of(2026, 12, 17, 8, 15, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val tramStart = ZonedDateTime.of(2026, 12, 17, 8, 19, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val tramEnd = ZonedDateTime.of(2026, 12, 17, 8, 35, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val itin = TransitItinerary(
            id = "t4",
            startTimeIso = walkStart.toInstant().toString(),
            endTimeIso = tramEnd.toInstant().toString(),
            durationMinutes = 20,
            transfers = 0,
            legs = listOf(
                TransitLeg("WALK", null, startTimeIso = walkStart.toInstant().toString(), endTimeIso = tramStart.toInstant().toString(), durationMinutes = 4),
                TransitLeg("TRAM", "49", startTimeIso = tramStart.toInstant().toString(), endTimeIso = tramEnd.toInstant().toString(), durationMinutes = 16),
            ),
        )
        val reminderMillis = AlarmCalculator.computeDepartureReminderMillis(itin, walkStart.toInstant().toEpochMilli(), 10)!!
        assertEquals("08:09", AlarmCalculator.formatTime(reminderMillis))
    }

    @Test
    fun `webUntis resolveDayLessons shifts start when first lesson is cancelled`() {
        val lessons = listOf(
            UntisLesson(id = 1, startMinutes = 8 * 60, endMinutes = 8 * 60 + 50, cancelled = true),
            UntisLesson(id = 2, startMinutes = 8 * 60 + 55, endMinutes = 9 * 60 + 45, cancelled = false),
            UntisLesson(id = 3, startMinutes = 9 * 60 + 50, endMinutes = 10 * 60 + 40, cancelled = false),
        )
        val res = WebUntisClient.resolveDayLessons(lessons)
        assertEquals(8, res.firstActiveHour)
        assertEquals(55, res.firstActiveMinute)
        assertEquals(1, res.cancelledBeforeStartCount)
        assertEquals("1. Stunde entfällt → Start 08:55", res.note)
    }

    @Test
    fun `webUntis resolveDayLessons detects all lessons cancelled`() {
        val lessons = listOf(
            UntisLesson(id = 1, startMinutes = 8 * 60, endMinutes = 8 * 60 + 50, cancelled = true),
            UntisLesson(id = 2, startMinutes = 8 * 60 + 55, endMinutes = 9 * 60 + 45, cancelled = true),
        )
        val res = WebUntisClient.resolveDayLessons(lessons)
        assertTrue(res.allCancelled)
        assertEquals(null, res.firstActiveHour)
    }

    @Test
    fun `webUntis parseUntisUri and TOTP work accurately`() {
        val parsed = WebUntisClient.parseUntisUri(
            "untis://setschool?url=melete.webuntis.com&school=htl-wien&user=max.muster&key=JBSWY3DPEHPK3PXP"
        )!!
        assertEquals("melete.webuntis.com", parsed.server)
        assertEquals("htl-wien", parsed.schoolLoginName)
        assertEquals("max.muster", parsed.username)
        assertEquals("JBSWY3DPEHPK3PXP", parsed.loginKey)

        // RFC 6238 / standard HMAC-SHA1 TOTP test vector (secret "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", t=59s -> 287082)
        val otp = WebUntisClient.generateWebUntisOtp("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", 59_000L)
        assertEquals("287082", otp)
    }

    @Test
    fun `webUntis validateUntisHost allows official domains and blocks SSRF or phishing hosts`() {
        assertEquals("melete.webuntis.com", WebUntisClient.validateUntisHost("https://melete.webuntis.com/WebUntis"))
        assertEquals("neilo.webuntis.com", WebUntisClient.validateUntisHost("neilo.webuntis.com"))

        val malicious = listOf(
            "evil.com",
            "127.0.0.1",
            "melete.webuntis.com@evil.com",
            "webuntis.com.evil.org",
            "melete.webuntis.com:8443",
        )
        for (bad in malicious) {
            val threw = try {
                WebUntisClient.validateUntisHost(bad)
                false
            } catch (_: IllegalArgumentException) {
                true
            }
            assertTrue("Expected rejection for $bad", threw)
        }
    }

    @Test
    fun `transit plausibility filter rejects 20-hour next-day routes on reroute`() {
        val now = ZonedDateTime.of(2026, 12, 20, 21, 0, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val reasonable = TransitItinerary(
            id = "ok",
            startTimeIso = now.plusMinutes(12).toInstant().toString(),
            endTimeIso = now.plusMinutes(45).toInstant().toString(),
            durationMinutes = 33,
            transfers = 1,
            legs = emptyList(),
        )
        val twentyHoursLater = TransitItinerary(
            id = "bad20h",
            startTimeIso = now.plusHours(19).toInstant().toString(),
            endTimeIso = now.plusHours(20).toInstant().toString(),
            durationMinutes = 60,
            transfers = 0,
            legs = emptyList(),
        )
        assertTrue(TransitApiClient.isReasonableDepartNow(reasonable, now.toInstant()))
        assertFalse(TransitApiClient.isReasonableDepartNow(twentyHoursLater, now.toInstant()))
    }

    @Test
    fun `appUpdater semver comparison and trusted host validation work accurately`() {
        assertTrue(AppUpdater.isNewerVersion("v1.3.0", "1.2.0"))
        assertTrue(AppUpdater.isNewerVersion("v2.0.0", "1.9.9"))
        assertFalse(AppUpdater.isNewerVersion("v1.2.0", "1.2.0"))
        assertFalse(AppUpdater.isNewerVersion("v1.1.0", "1.2.0"))

        assertTrue(AppUpdater.isTrustedGitHubDownloadUrl("https://github.com/DerRealeHier/WeckPlan/releases/download/v1.2.0/WeckPlan-v1.2.apk"))
        assertTrue(AppUpdater.isTrustedGitHubDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset/foo.apk"))
        assertFalse(AppUpdater.isTrustedGitHubDownloadUrl("http://github.com/evil.apk"))
        assertFalse(AppUpdater.isTrustedGitHubDownloadUrl("https://evil.com/WeckPlan.apk"))
    }

    @Test
    fun `nextTargetArrival rolls over to tomorrow after dismissing morning alarm`() {
        // Monday 2026-12-21 at 06:45, alarm is Mon-Fri for 09:00 arrival
        val mondayMorning = ZonedDateTime.of(2026, 12, 21, 6, 45, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val nextAfterWake = AlarmCalculator.nextTargetArrival(
            targetHour = 9,
            targetMinute = 0,
            repeatDays = setOf(1, 2, 3, 4, 5),
            now = mondayMorning,
            minMinutesBeforeArrival = 5L,
            startFromTomorrow = true,
        )
        assertEquals(22, nextAfterWake.dayOfMonth) // Tuesday!
        assertEquals(9, nextAfterWake.hour)

        // Also if it's 07:30 Monday and prep+trip needs 135 min, today's 09:00 is too soon -> rolls to Tuesday!
        val monday0730 = ZonedDateTime.of(2026, 12, 21, 7, 30, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val nextWithLead = AlarmCalculator.nextTargetArrival(
            targetHour = 9,
            targetMinute = 0,
            repeatDays = setOf(1, 2, 3, 4, 5),
            now = monday0730,
            minMinutesBeforeArrival = 135L,
            startFromTomorrow = false,
        )
        assertEquals(22, nextWithLead.dayOfMonth) // Tuesday!
    }

    @Test
    fun `isReasonableArriveBy rejects routes departing in the past`() {
        val now = ZonedDateTime.of(2026, 12, 23, 11, 0, 0, 0, AlarmCalculator.VIENNA_ZONE)
        val deadline = now.plusMinutes(45)
        val pastRoute = TransitItinerary(
            id = "past",
            startTimeIso = now.minusMinutes(15).toInstant().toString(),
            endTimeIso = deadline.toInstant().toString(),
            durationMinutes = 60,
            transfers = 1,
            legs = emptyList(),
        )
        val futureRoute = TransitItinerary(
            id = "future",
            startTimeIso = now.plusMinutes(10).toInstant().toString(),
            endTimeIso = deadline.toInstant().toString(),
            durationMinutes = 35,
            transfers = 1,
            legs = emptyList(),
        )
        assertFalse(TransitApiClient.isReasonableArriveBy(pastRoute, deadline.toInstant(), now.toInstant()))
        assertTrue(TransitApiClient.isReasonableArriveBy(futureRoute, deadline.toInstant(), now.toInstant()))
    }
}
