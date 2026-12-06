package io.github.jensvh.mailpilot.glance.support

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * The app's log: the last lines on screen (Settings), all of it in a file that can be shared. It holds
 * what the app did and the words it heard; never a mail's text, a key or an address with a token.
 */
object Log {
    val lines = mutableStateListOf<String>()
    var file: File? = null
        private set

    private val stamp = DateFormatter.time
    private val main = Handler(Looper.getMainLooper())

    private object DateFormatter {
        val time: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    }

    /** Once, at launch: the file lives in the app's own files ("logs" is shared through the FileProvider). */
    fun start(folder: File) {
        folder.mkdirs()
        val log = File(folder, "mailpilot-glance.log")
        // A new file once the old one passed 1 MB.
        if (log.exists() && log.length() > 1_000_000) log.delete()
        if (!log.exists()) log.createNewFile()
        file = log
    }

    private fun add(text: String, at: LocalTime) {
        val line = "${stamp.format(at)} $text"
        lines.add(line)
        if (lines.size > 400) lines.removeRange(0, lines.size - 400)
        runCatching { file?.appendText(line + "\n") }
    }

    fun clear() = lines.clear()

    /** Logs from any thread. */
    fun say(text: String) {
        val at = LocalTime.now()
        android.util.Log.i("Glance", text)
        if (Looper.myLooper() == Looper.getMainLooper()) add(text, at) else main.post { add(text, at) }
    }
}
