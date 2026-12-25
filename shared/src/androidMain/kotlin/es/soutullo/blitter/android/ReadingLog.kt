package es.soutullo.blitter.android

import android.content.Context
import android.os.SystemClock
import android.util.Log
import es.soutullo.blitter.receipt.Page
import es.soutullo.blitter.receipt.Scan
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** One image read by the camera. Without [scan], it is the sharper one that was taken in the end. */
@Serializable
class LoggedReading(val time: Long, val scan: Scan?, val page: Page?)

/** Keeps what the camera reads, to be able to repeat it in a test. Not in the published version. */
class ReadingLog(private val context: Context) {
    private val folder get() = folder(context).apply { mkdirs() }

    /** Each time the camera opens is a file, with a reading in each line. */
    inner class Session {
        private val file = File(folder, "${System.currentTimeMillis()}.jsonl")

        fun add(page: Page?, scan: Scan?) {
            if (file.length() < MAX_FILE) runCatching { file.appendText(Json.encodeToString(LoggedReading(SystemClock.elapsedRealtime(), scan, page)) + "\n") }
                .onFailure { Log.w("Blitter", "Could not log the reading", it) }
        }
    }

    fun start(): Session {
        folder.listFiles()?.sortedByDescending { it.name }?.drop(MAX_FILES)?.forEach { it.delete() }
        return Session()
    }

    companion object {
        private const val MAX_FILES = 60
        private const val MAX_FILE = 5_000_000
        fun folder(context: Context) = File(context.cacheDir, "readings")
    }
}
