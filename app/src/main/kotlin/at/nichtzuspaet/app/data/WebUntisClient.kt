package at.nichtzuspaet.app.data

import at.nichtzuspaet.app.model.UntisConfig
import at.nichtzuspaet.app.model.UntisDayResolution
import at.nichtzuspaet.app.model.UntisLesson
import at.nichtzuspaet.app.model.UntisSchool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class UntisAuthSession(
    val sessionId: String,
    val personId: Int,
    val personType: Int,
)

data class ParsedUntisUri(
    val server: String,
    val schoolLoginName: String,
    val username: String,
    val loginKey: String,
)

class WebUntisClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val dateFmt = DateTimeFormatter.ofPattern("yyyyMMdd")

    /**
     * Searches schools via official WebUntis school directory (same endpoint as UntisPlus).
     */
    suspend fun searchSchools(query: String): List<UntisSchool> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 3) return@withContext emptyList()

        val payload = buildJsonObject {
            put("id", "1")
            put("method", "searchSchool")
            put("params", buildJsonArray {
                add(buildJsonObject { put("search", trimmed) })
            })
            put("jsonrpc", "2.0")
        }.toString()

        val req = Request.Builder()
            .url("https://mobile.webuntis.com/ms/schoolquery2")
            .post(payload.toRequestBody(jsonMedia))
            .header("User-Agent", "OeffiWeckerAndroid/1.0")
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@withContext emptyList()
            val root = json.parseToJsonElement(res.body?.string().orEmpty()).jsonObject
            val schools = root["result"]?.jsonObject?.get("schools")?.jsonArray ?: return@withContext emptyList()
            schools.mapNotNull { el ->
                val obj = el.jsonObject
                val login = obj["loginName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val server = obj["server"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (login.isBlank() || server.isBlank()) return@mapNotNull null
                UntisSchool(
                    displayName = obj["displayName"]?.jsonPrimitive?.contentOrNull ?: login,
                    loginName = login,
                    server = server,
                    address = obj["address"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            }
        }
    }

    /**
     * Authenticates with WebUntis JSON-RPC and returns sessionId + personId + personType.
     */
    suspend fun authenticate(
        server: String,
        schoolLoginName: String,
        username: String,
        password: String,
    ): Result<UntisAuthSession> = withContext(Dispatchers.IO) {
        runCatching {
            val url = rpcUrl(server, schoolLoginName)
            val payload = buildJsonObject {
                put("id", "auth")
                put("method", "authenticate")
                put("params", buildJsonObject {
                    put("user", username.trim())
                    put("password", password)
                    put("client", "OeffiWecker")
                })
                put("jsonrpc", "2.0")
            }.toString()

            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody(jsonMedia))
                .header("User-Agent", "OeffiWeckerAndroid/1.0")
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("WebUntis HTTP ${res.code}")
                val body = res.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                val err = root["error"]
                if (err != null) {
                    val msg = (err as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: err.toString()
                    error(msg)
                }
                val result = root["result"]?.jsonObject ?: error("Ungültige WebUntis-Antwort")
                val sessionId = result["sessionId"]?.jsonPrimitive?.contentOrNull
                    ?: error("Keine Session-ID erhalten")
                val personId = result["personId"]?.jsonPrimitive?.intOrNull ?: 0
                val personType = result["personType"]?.jsonPrimitive?.intOrNull ?: 5
                UntisAuthSession(sessionId, personId, personType)
            }
        }
    }

    /**
     * Authenticates via WebUntis Login-Key (App-Key / TOTP, same as UntisPlus getUserData2017).
     */
    suspend fun authenticateWithLoginKey(
        server: String,
        schoolLoginName: String,
        username: String,
        loginKey: String,
    ): Result<UntisAuthSession> = withContext(Dispatchers.IO) {
        runCatching {
            val otp = generateWebUntisOtp(loginKey)
            val url = rpcUrl(server, schoolLoginName, internal = true)
            val payload = buildJsonObject {
                put("id", "auth_key")
                put("method", "getUserData2017")
                put("params", buildJsonArray {
                    add(buildJsonObject {
                        put("auth", buildJsonObject {
                            put("clientTime", System.currentTimeMillis())
                            put("user", username.trim())
                            put("otp", otp)
                        })
                    })
                })
                put("jsonrpc", "2.0")
            }.toString()

            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody(jsonMedia))
                .header("User-Agent", "OeffiWeckerAndroid/1.0")
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("WebUntis HTTP ${res.code}")
                val body = res.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                val err = root["error"]
                if (err != null) {
                    val msg = (err as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: err.toString()
                    error(msg)
                }
                val cookies = res.headers("Set-Cookie")
                val sessionId = cookies.firstNotNullOfOrNull { c ->
                    Regex("JSESSIONID=([^;]+)").find(c)?.groupValues?.getOrNull(1)
                } ?: error("Keine Session-ID (Schlüssel/Benutzername prüfen)")

                val userData = root["result"]?.jsonObject?.get("userData")?.jsonObject
                val elemId = userData?.get("elemId")?.jsonPrimitive?.intOrNull ?: 0
                val elemTypeRaw = userData?.get("elemType")?.jsonPrimitive?.contentOrNull?.uppercase().orEmpty()
                val elemType = when (elemTypeRaw) {
                    "CLASS" -> 1
                    "TEACHER" -> 2
                    "SUBJECT" -> 3
                    "ROOM" -> 4
                    "STUDENT" -> 5
                    else -> elemTypeRaw.toIntOrNull() ?: 5
                }
                UntisAuthSession(sessionId, elemId, elemType)
            }
        }
    }

    /**
     * Fetches the user's timetable for [date] and resolves the first non-cancelled lesson.
     */
    suspend fun fetchDayResolution(
        config: UntisConfig,
        date: LocalDate,
    ): Result<UntisDayResolution> = withContext(Dispatchers.IO) {
        runCatching {
            if (!config.connected || config.serverUrl.isBlank() || config.schoolLoginName.isBlank()) {
                error("WebUntis nicht verbunden")
            }
            val auth = if (config.useLoginKey) {
                authenticateWithLoginKey(
                    server = config.serverUrl,
                    schoolLoginName = config.schoolLoginName,
                    username = config.username,
                    loginKey = config.password,
                ).getOrThrow()
            } else {
                authenticate(
                    server = config.serverUrl,
                    schoolLoginName = config.schoolLoginName,
                    username = config.username,
                    password = config.password,
                ).getOrThrow()
            }

            val dateInt = date.format(dateFmt).toInt()
            val url = rpcUrl(config.serverUrl, config.schoolLoginName)
            val payload = buildJsonObject {
                put("id", "tt_$dateInt")
                put("method", "getTimetable")
                put("params", buildJsonObject {
                    put("options", buildJsonObject {
                        put("element", buildJsonObject {
                            put("id", auth.personId.takeIf { it > 0 } ?: config.personId)
                            put("type", auth.personType)
                        })
                        put("startDate", dateInt)
                        put("endDate", dateInt)
                        put("showInfo", true)
                        put("showSubstText", true)
                        put("showLsText", true)
                    })
                })
                put("jsonrpc", "2.0")
            }.toString()

            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody(jsonMedia))
                .header("Cookie", "JSESSIONID=${auth.sessionId}")
                .header("User-Agent", "OeffiWeckerAndroid/1.0")
                .build()

            val lessons = httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("Stundenplan HTTP ${res.code}")
                val body = res.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                if (root["error"] != null) {
                    val errMsg = (root["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
                        ?: root["error"].toString()
                    error(errMsg)
                }
                val resultEl = root["result"]
                val arr = when (resultEl) {
                    is JsonArray -> resultEl
                    is JsonObject -> resultEl["timetable"] as? JsonArray ?: JsonArray(emptyList())
                    else -> JsonArray(emptyList())
                }
                arr.mapNotNull { parseLesson(it.jsonObject) }
            }
            AppLogger.log("Untis", "Stundenplan für $date geladen: ${lessons.size} Einträge")

            // Best-effort logout
            runCatching {
                val logoutPayload = """{"id":"out","method":"logout","params":{},"jsonrpc":"2.0"}"""
                httpClient.newCall(
                    Request.Builder()
                        .url(url)
                        .post(logoutPayload.toRequestBody(jsonMedia))
                        .header("Cookie", "JSESSIONID=${auth.sessionId}")
                        .build()
                ).execute().close()
            }

            resolveDayLessons(lessons)
        }
    }

    private fun parseLesson(obj: JsonObject): UntisLesson? {
        val startHhmm = obj["startTime"]?.jsonPrimitive?.intOrNull ?: return null
        val endHhmm = obj["endTime"]?.jsonPrimitive?.intOrNull ?: startHhmm
        val code = obj["code"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val isSubst = code == "irregular" || code == "substitution"
        val isCancelled = code == "cancelled" && !isSubst
        return UntisLesson(
            id = obj["id"]?.jsonPrimitive?.longOrNull ?: 0L,
            dateInt = obj["date"]?.jsonPrimitive?.intOrNull ?: 0,
            startMinutes = (startHhmm / 100) * 60 + (startHhmm % 100),
            endMinutes = (endHhmm / 100) * 60 + (endHhmm % 100),
            cancelled = isCancelled,
            irregular = isSubst,
            substText = obj["substText"]?.jsonPrimitive?.contentOrNull,
        )
    }

    private fun rpcUrl(server: String, schoolLoginName: String, internal: Boolean = false): String {
        val cleanHost = validateUntisHost(server)
        val encodedSchool = URLEncoder.encode(schoolLoginName.trim(), "UTF-8")
        val endpoint = if (internal) "jsonrpc_intern.do" else "jsonrpc.do"
        return "https://$cleanHost/WebUntis/$endpoint?school=$encodedSchool"
    }

    companion object {
        private val HOST_REGEX = Regex("^[a-z0-9][a-z0-9.-]{1,120}[a-z0-9]$")

        /**
         * Prevents SSRF / credential phishing via crafted untis:// links by strictly enforcing
         * official *.webuntis.com HTTPS hosts (no userinfo, no IPs, no arbitrary third-party domains).
         */
        fun validateUntisHost(rawServer: String): String {
            val clean = rawServer.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore("/")
                .substringBefore("?")
                .substringBefore("#")
                .lowercase()
            require(!clean.contains("@") && !clean.contains(":")) {
                "Ungültiger WebUntis-Server"
            }
            require(HOST_REGEX.matches(clean) && (clean == "webuntis.com" || clean.endsWith(".webuntis.com"))) {
                "Aus Sicherheitsgründen sind nur offizielle *.webuntis.com Server erlaubt"
            }
            return clean
        }
        /**
         * Parses an untis://setschool?url=...&school=...&user=...&key=... URI (from WebUntis QR code).
         */
        fun parseUntisUri(raw: String): ParsedUntisUri? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("untis://", ignoreCase = true)) return null
            return runCatching {
                val uri = URI(trimmed)
                val query = uri.rawQuery.orEmpty()
                val params = query.split("&").mapNotNull { part ->
                    val idx = part.indexOf('=')
                    if (idx <= 0) null
                    else URLDecoder.decode(part.substring(0, idx), "UTF-8") to
                        URLDecoder.decode(part.substring(idx + 1), "UTF-8")
                }.toMap()
                val server = params["url"].orEmpty().trim()
                val school = params["school"].orEmpty().trim()
                val user = params["user"].orEmpty().trim()
                val key = (params["key"] ?: params["secret"]).orEmpty().trim()
                if (server.isBlank() || school.isBlank() || key.isBlank()) null
                else ParsedUntisUri(server, school, user, normalizeSecret(key))
            }.getOrNull()
        }

        fun normalizeSecret(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.startsWith("untis://", ignoreCase = true)) {
                parseUntisUri(trimmed)?.let { return it.loginKey }
            }
            if (trimmed.startsWith("otpauth://", ignoreCase = true)) {
                val match = Regex("secret=([^&]+)", RegexOption.IGNORE_CASE).find(trimmed)
                if (match != null) return match.groupValues[1].replace(" ", "").uppercase()
            }
            return trimmed.replace(" ", "").replace("-", "").uppercase()
        }

        /**
         * Generates the 6-digit RFC 6238 HMAC-SHA1 TOTP code (30s period) for WebUntis Login-Keys.
         */
        fun generateWebUntisOtp(rawSecret: String, epochMillis: Long = System.currentTimeMillis()): String {
            val secret = normalizeSecret(rawSecret)
            require(secret.isNotEmpty()) { "WebUntis-Schlüssel darf nicht leer sein" }
            val keyBytes = decodeBase32(secret)
            val counter = epochMillis / 1000L / 30L
            val data = ByteBuffer.allocate(8).putLong(counter).array()
            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
            val hash = mac.doFinal(data)
            val offset = hash[hash.size - 1].toInt() and 0x0F
            val binary =
                ((hash[offset].toInt() and 0x7F) shl 24) or
                    ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                    ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                    (hash[offset + 3].toInt() and 0xFF)
            val otp = binary % 1_000_000
            return "%06d".format(otp)
        }

        private fun decodeBase32(input: String): ByteArray {
            val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
            val clean = input.uppercase().filter { it in alphabet }
            require(clean.isNotEmpty()) { "Ungültiger Base32-Schlüssel" }
            val out = ArrayList<Byte>((clean.length * 5) / 8)
            var buffer = 0
            var bitsLeft = 0
            for (ch in clean) {
                val v = alphabet.indexOf(ch)
                buffer = (buffer shl 5) or v
                bitsLeft += 5
                if (bitsLeft >= 8) {
                    bitsLeft -= 8
                    out.add(((buffer shr bitsLeft) and 0xFF).toByte())
                }
            }
            return out.toByteArray()
        }
        /**
         * Pure function: given all WebUntis lessons of a single day, finds the first non-cancelled
         * lesson and counts how many earlier lessons were cancelled.
         */
        fun resolveDayLessons(lessons: List<UntisLesson>): UntisDayResolution {
            if (lessons.isEmpty()) {
                return UntisDayResolution(
                    hasLessons = false,
                    allCancelled = false,
                    note = "Kein Unterricht laut WebUntis",
                )
            }
            val active = lessons.filter { !it.cancelled }.sortedBy { it.startMinutes }
            if (active.isEmpty()) {
                return UntisDayResolution(
                    hasLessons = true,
                    allCancelled = true,
                    cancelledBeforeStartCount = lessons.size,
                    note = "Alle Stunden entfallen (WebUntis)",
                )
            }
            val first = active.first()
            val cancelledBefore = lessons.count { it.cancelled && it.startMinutes < first.startMinutes }
            val h = first.startMinutes / 60
            val m = first.startMinutes % 60
            val timeStr = "%02d:%02d".format(h, m)
            val note = when {
                cancelledBefore == 1 -> "1. Stunde entfällt → Start $timeStr"
                cancelledBefore > 1 -> "$cancelledBefore Stunden entfallen → Start $timeStr"
                else -> "WebUntis: Start $timeStr (regulär)"
            }
            return UntisDayResolution(
                hasLessons = true,
                allCancelled = false,
                firstActiveHour = h,
                firstActiveMinute = m,
                cancelledBeforeStartCount = cancelledBefore,
                note = note,
            )
        }
    }
}
