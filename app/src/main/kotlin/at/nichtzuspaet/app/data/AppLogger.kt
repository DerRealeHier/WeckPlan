package at.nichtzuspaet.app.data

import android.content.Context
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Optional, privacy-safe local ring-buffer logger (off by default).
 * Never logs passwords, login keys, or raw GPS coordinates.
 */
object AppLogger {
    private const val FILE_NAME = "weckplan_debug.log"
    private const val MAX_LINES = 250
    private val fmt = DateTimeFormatter.ofPattern("dd.MM HH:mm:ss")

    @Volatile
    var enabled: Boolean = false

    @Volatile
    private var logFile: File? = null

    fun init(context: Context, isEnabled: Boolean) {
        logFile = File(context.applicationContext.filesDir, FILE_NAME)
        enabled = isEnabled
    }

    @Synchronized
    fun log(tag: String, message: String) {
        if (!enabled) return
        val file = logFile ?: return
        val line = "${LocalDateTime.now().format(fmt)} [$tag] $message"
        runCatching {
            val existing = if (file.exists()) file.readLines() else emptyList()
            val updated = (existing + line).takeLast(MAX_LINES)
            file.writeText(updated.joinToString("\n"))
        }
    }

    @Synchronized
    fun readAll(): String {
        val file = logFile ?: return ""
        return runCatching {
            if (file.exists()) file.readText() else ""
        }.getOrDefault("")
    }

    @Synchronized
    fun clear() {
        val file = logFile ?: return
        runCatching {
            if (file.exists()) file.delete()
        }
    }
}
