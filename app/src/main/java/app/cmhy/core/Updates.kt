package app.cmhy.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A published build. Its tag is "build-N", and N is also the APK's version code. */
data class Release(val build: Int, val notes: String, val assetUrl: String, val size: Long, val sha256: String?)

/** GitHub answers 404 for a private repository that the key can't read, exactly as if it didn't exist. */
class NoAccessException : IOException("GitHub didn't accept the update key")

class GitHubReleases(private val repo: String, private val api: String = "https://api.github.com", private val key: () -> String?) {

    /** The newest build, or null when nothing usable is published. */
    fun latest(): Release? {
        val c = open("$api/repos/$repo/releases/latest", "application/vnd.github+json")
        try {
            val status = c.responseCode
            if (status == 401 || status == 404) throw NoAccessException()
            if (status != 200) throw IOException("GitHub couldn't be checked (HTTP $status)")
            return parse(c.inputStream.use { it.readBytes().decodeToString() })
        } finally {
            c.disconnect()
        }
    }

    fun parse(text: String): Release? {
        val o = try {
            JsonParser.parseString(text) as? JsonObject
        } catch (e: RuntimeException) {
            null
        } ?: throw IOException("Unexpected answer from GitHub")
        val build = o.str("tag_name")?.removePrefix("build-")?.toIntOrNull() ?: return null
        val asset = o.arr("assets").mapNotNull { it as? JsonObject }
            .firstOrNull { it.str("name").orEmpty().endsWith(".apk") } ?: return null
        return Release(
            build, o.str("body").orEmpty().trim(), asset.str("url") ?: return null, asset.long("size") ?: 0L,
            asset.str("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
        )
    }

    /** Saves the APK to [to] and checks it against the size and checksum GitHub lists. */
    fun download(release: Release, to: File, progress: (Float) -> Unit) {
        val digest = MessageDigest.getInstance("SHA-256")
        val part = File(to.path + ".part")
        openAsset(release.assetUrl) { input ->
            part.outputStream().use { out ->
                val buf = ByteArray(65_536)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    digest.update(buf, 0, n)
                    done += n
                    if (release.size > 0) progress((done.toFloat() / release.size).coerceAtMost(1f))
                }
            }
        }
        val sum = digest.digest().joinToString("") { "%02x".format(it) }
        if (part.length() != release.size || (release.sha256 != null && !release.sha256.equals(sum, true))) {
            part.delete()
            throw IOException("The update didn't download correctly. Try again.")
        }
        to.delete()
        if (!part.renameTo(to)) throw IOException("Couldn't save the update")
    }

    private fun openAsset(url: String, read: (InputStream) -> Unit) {
        var c = open(url, "application/octet-stream")
        // GitHub redirects to a storage server on another host. The key must not be sent there.
        for (hop in 1..5) {
            val status = c.responseCode
            if (status in 300..399) {
                val next = URL(c.url, c.getHeaderField("Location") ?: throw IOException("GitHub sent a broken download link"))
                c.disconnect()
                c = (next.openConnection() as HttpURLConnection).apply { timeouts() }
                continue
            }
            try {
                if (status == 401 || status == 404) throw NoAccessException()
                if (status != 200) throw IOException("The update couldn't be downloaded (HTTP $status)")
                c.inputStream.use(read)
                return
            } finally {
                c.disconnect()
            }
        }
        throw IOException("The update couldn't be downloaded")
    }

    private fun open(url: String, accept: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        timeouts()
        setRequestProperty("Accept", accept)
        key()?.let { setRequestProperty("Authorization", "Bearer $it") }
    }

    private fun HttpURLConnection.timeouts() {
        instanceFollowRedirects = false
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "CMHY")
    }
}
