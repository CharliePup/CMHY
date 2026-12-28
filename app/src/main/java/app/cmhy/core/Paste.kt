package app.cmhy.core

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.math.BigInteger
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : IOException("That password doesn't open this paste")

/** Reads an encrypted PrivateBin paste. The server only ever sees the id: the key after the # and the password stay on the phone. */
class Paste private constructor(private val address: String, private val key: ByteArray) {

    fun read(password: String): String = decrypt(Net.get(address, mapOf("X-Requested-With" to "JSONHttpRequest", "Accept" to "application/json")), password)

    fun decrypt(json: String, password: String): String {
        val o = try { JsonParser.parseString(json) as? JsonObject } catch (e: RuntimeException) { null }
            ?: throw IOException("The paste site sent something unexpected. Open the link in your browser to see if it still works.")
        if ((o.long("status") ?: 0L) != 0L) throw IOException("The paste site says: " + (o.str("message") ?: "this paste can't be read"))
        try {
            val adata = o.get("adata") as JsonArray
            val spec = adata[0] as JsonArray
            val iv = decode(spec[0].asString)
            val derived = derive(key + password.toByteArray(), decode(spec[1].asString), spec[2].asInt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(derived.copyOf(spec[3].asInt / 8), "AES"), GCMParameterSpec(spec[4].asInt, iv))
            // The settings are signed along with the text, in exactly the form JavaScript writes them.
            cipher.updateAAD(gson.toJson(adata).toByteArray())
            val packed = cipher.doFinal(decode(o.str("ct").orEmpty()))
            val text = (if (spec[7].asString == "none") packed else inflate(packed)).decodeToString()
            return (JsonParser.parseString(text) as JsonObject).str("paste") ?: throw IOException("This paste has no text in it")
        } catch (e: AEADBadTagException) {
            throw WrongPasswordException()
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("This paste is in a format CMHY can't read")
        }
    }

    companion object {
        private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
        private val gson = GsonBuilder().disableHtmlEscaping().create()

        /** Null when the text isn't a full paste link, with both the id and the key. */
        fun link(text: String): Paste? {
            val url = text.trim()
            if (!url.startsWith("https://")) return null
            val id = url.substringBefore('#').substringAfter('?', "").substringBefore('&')
            val secret = url.substringAfter('#', "").removePrefix("-").substringBefore('&')
            if (id.length != 16 || id.any { it !in "0123456789abcdef" } || secret.isEmpty() || secret.any { it !in ALPHABET }) return null
            val base = url.substringBefore('?')
            val path = base.removePrefix("https://").substringAfter('/', "").trim('/')
            val host = base.removePrefix("https://").substringBefore('/')
            return Paste("https://$host/" + (if (path.isEmpty()) "" else "$path/") + "?" + id, base58(secret))
        }

        private fun base58(s: String): ByteArray {
            var n = BigInteger.ZERO
            for (c in s) n = n.multiply(BigInteger.valueOf(58)).add(BigInteger.valueOf(ALPHABET.indexOf(c).toLong()))
            val bytes = n.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
            return if (bytes.size >= 32) bytes else ByteArray(32 - bytes.size) + bytes
        }

        private fun decode(s: String): ByteArray = Base64.getDecoder().decode(s)

        /** PBKDF2 with SHA-256. Written out because Android's own version only takes text as the password. One block is all a key needs. */
        private fun derive(password: ByteArray, salt: ByteArray, rounds: Int): ByteArray {
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password, "HmacSHA256")) }
            var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
            val out = u.copyOf()
            repeat(rounds - 1) {
                u = mac.doFinal(u)
                for (i in out.indices) out[i] = (out[i].toInt() xor u[i].toInt()).toByte()
            }
            return out
        }

        private fun inflate(data: ByteArray): ByteArray {
            val inflater = Inflater(true)
            try {
                // Raw deflate needs one spare byte at the end.
                inflater.setInput(data + 0)
                val out = java.io.ByteArrayOutputStream(data.size * 4)
                val buf = ByteArray(16_384)
                while (!inflater.finished()) {
                    val n = inflater.inflate(buf)
                    if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) throw DataFormatException()
                    out.write(buf, 0, n)
                }
                return out.toByteArray()
            } finally {
                inflater.end()
            }
        }
    }
}
