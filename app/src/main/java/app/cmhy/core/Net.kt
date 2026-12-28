package app.cmhy.core

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

internal fun JsonObject.arr(k: String): List<JsonElement> = (get(k) as? JsonArray)?.toList().orEmpty()
internal fun JsonObject.str(k: String): String? = get(k)?.takeIf { it.isJsonPrimitive }?.asString
internal fun JsonObject.long(k: String): Long? = get(k)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asLong

object Net {
    fun get(url: String, headers: Map<String, String> = emptyMap()): String = bytes(url, headers).decodeToString()

    fun bytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("User-Agent", "CMHY")
            headers.forEach(c::setRequestProperty)
            val status = c.responseCode
            if (status != 200) throw IOException("${host(url)} answered with an error (HTTP $status)")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }
}

/** FMHY's GitHub repositories. */
object Fmhy {
    private const val RAW = "https://raw.githubusercontent.com"

    /** Every page FMHY has now, as id and fingerprint. */
    fun list(): Map<String, String> = parseList(Net.get("https://api.github.com/repos/fmhy/edit/git/trees/main?recursive=1", mapOf("Accept" to "application/vnd.github+json")))

    fun parseList(json: String): Map<String, String> {
        val o = try { JsonParser.parseString(json) as? JsonObject } catch (e: RuntimeException) { null } ?: throw IOException("Unexpected answer from GitHub")
        val found = o.arr("tree").mapNotNull { it as? JsonObject }.filter { it.str("type") == "blob" }.mapNotNull { f ->
            val path = f.str("path").orEmpty()
            if (!path.startsWith("docs/") || "/." in path) return@mapNotNull null
            (Pages.idOf(path.removePrefix("docs/")) ?: return@mapNotNull null) to f.str("sha").orEmpty()
        }.toMap()
        if (found.size < 10) throw IOException("FMHY's pages have moved, so they couldn't be updated")
        return found
    }

    fun page(id: String): ByteArray = Net.bytes(if (id == Pages.GRADING) "$RAW/wiki/fmhy/FMHY/Stream-Site-Grading.md" else "$RAW/fmhy/edit/main/docs/$id.md")

    /** The fingerprint Git gives a file, to tell which pages changed. */
    fun fingerprint(data: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-1")
        d.update("blob ${data.size}\u0000".toByteArray())
        return d.digest(data).joinToString("") { "%02x".format(it) }
    }
}
