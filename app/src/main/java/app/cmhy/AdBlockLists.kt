package app.cmhy

import android.content.Context
import android.util.Log
import app.cmhy.core.AdBlocker
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import android.os.Handler
import android.os.Looper

/** Downloads the filter lists, keeps them on the device, and refreshes them every four days. */
object AdBlockLists {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val sources = mapOf(
        "easylist.txt" to "https://easylist.to/easylist/easylist.txt",
        "easyprivacy.txt" to "https://easylist.to/easylist/easyprivacy.txt",
        // uBlock Origin's own lists are quicker to pick up the pop-ups on streaming and download sites.
        "ublock.txt" to "https://ublockorigin.github.io/uAssets/filters/filters.txt",
        "badware.txt" to "https://ublockorigin.github.io/uAssets/filters/badware.txt",
    )
    private const val MAX_AGE = 4 * 86400_000L

    @Volatile var blocker: AdBlocker? = null
        private set
    private var loading = false
    private val waiting = ArrayList<() -> Unit>()

    /** Runs [then] on the main thread once the lists are in, or after a while without them. */
    fun whenReady(context: Context, then: () -> Unit) {
        if (blocker != null) return then()
        var done = false
        val once = { if (!done) { done = true; then() } }
        waiting += once
        main.postDelayed(once, 12_000)
        prepare(context)
    }

    fun prepare(context: Context) {
        if (loading) return
        loading = true
        val dir = File(context.applicationContext.filesDir, "adblock")
        worker.execute {
            dir.mkdirs()
            parse(dir)
            if (blocker != null) release()
            val old = sources.filterKeys { System.currentTimeMillis() - File(dir, it).lastModified() > MAX_AGE }
            if (old.count { fetch(it.value, File(dir, it.key)) } > 0) parse(dir)
            release()
            main.post { loading = false }
        }
    }

    private fun release() = main.post {
        val w = waiting.toList()
        waiting.clear()
        w.forEach { it() }
    }

    private fun parse(dir: File) {
        val files = sources.keys.map { File(dir, it) }.filter { it.exists() }
        if (files.isEmpty()) return
        val b = AdBlocker(files.asSequence().flatMap { it.readLines() })
        if (b.size > 0) blocker = b
        Log.i("CMHY", "${b.size} ad rules")
    }

    private fun fetch(url: String, to: File): Boolean = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        val text = try {
            if (c.responseCode == 200) c.inputStream.use { it.readBytes() } else ByteArray(0)
        } finally {
            c.disconnect()
        }
        // A sign-in page on public Wi-Fi also answers 200, so check that this really is a filter list.
        val good = text.size > 20_000 && text.copyOf(300).decodeToString().let { "[Adblock" in it || "! Title:" in it }
        if (good) {
            val part = File(to.path + ".part")
            part.writeBytes(text)
            to.delete()
            part.renameTo(to)
        }
        good
    } catch (e: IOException) {
        false
    }
}
