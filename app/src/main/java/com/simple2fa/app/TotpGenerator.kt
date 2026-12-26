package com.simple2fa.app

import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

/**
 * Pure-JVM RFC 6238 TOTP generator and otpauth:// URI parser compatible with Google Authenticator.
 */
object TotpGenerator {

    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun decodeBase32(input: String): ByteArray {
        val cleaned = input.trim()
            .replace("\\s+".toRegex(), "")
            .replace("-", "")
            .trimEnd('=')
            .uppercase()

        if (cleaned.isEmpty()) {
            throw IllegalArgumentException("Secret is empty")
        }

        val out = ByteArray(cleaned.length * 5 / 8)
        var buffer = 0
        var bitsLeft = 0
        var index = 0

        for (ch in cleaned) {
            val val5 = BASE32_ALPHABET.indexOf(ch)
            if (val5 < 0) {
                throw IllegalArgumentException("Invalid Base32 character: $ch")
            }
            buffer = (buffer shl 5) or val5
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out[index++] = ((buffer shr bitsLeft) and 0xFF).toByte()
            }
        }
        return if (index == out.size) out else out.copyOf(index)
    }

    fun isValidSecret(secret: String): Boolean {
        return try {
            decodeBase32(secret).isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    fun generateCode(
        secret: String,
        timeMillis: Long = System.currentTimeMillis(),
        period: Int = 30,
        digits: Int = 6,
        algorithm: String = "SHA1"
    ): String {
        val keyBytes = decodeBase32(secret)
        val safePeriod = if (period > 0) period else 30
        val safeDigits = if (digits in 6..8) digits else 6
        val counter = (timeMillis / 1000L) / safePeriod

        val data = ByteBuffer.allocate(8).putLong(counter).array()
        val macAlgo = when (algorithm.uppercase()) {
            "SHA256" -> "HmacSHA256"
            "SHA512" -> "HmacSHA512"
            else -> "HmacSHA1"
        }

        val mac = Mac.getInstance(macAlgo)
        mac.init(SecretKeySpec(keyBytes, macAlgo))
        val hash = mac.doFinal(data)

        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)

        val mod = 10.0.pow(safeDigits).toInt()
        val otp = binary % mod
        return otp.toString().padStart(safeDigits, '0')
    }

    fun remainingSeconds(
        timeMillis: Long = System.currentTimeMillis(),
        period: Int = 30
    ): Int {
        val safePeriod = if (period > 0) period else 30
        val elapsed = ((timeMillis / 1000L) % safePeriod).toInt()
        return safePeriod - elapsed
    }

    /**
     * Parses a Google Authenticator otpauth://totp/... URI into an AccountEntry.
     * Returns null if the URI is not a valid TOTP URI with a valid secret.
     */
    fun parseOtpAuthUri(uriString: String): AccountEntry? {
        val trimmed = uriString.trim()
        if (!trimmed.startsWith("otpauth://", ignoreCase = true)) {
            return null
        }

        return try {
            val uri = URI(trimmed)
            if (!uri.host.equals("totp", ignoreCase = true)) {
                return null
            }

            val queryParams = parseQuery(uri.rawQuery.orEmpty())
            val secret = queryParams["secret"]
                ?.replace("\\s+".toRegex(), "")
                ?.uppercase()
                ?.takeIf { isValidSecret(it) }
                ?: return null

            val rawLabel = uri.rawPath.orEmpty().removePrefix("/")
            val decodedLabel = urlDecode(rawLabel)

            var labelIssuer = ""
            var accountName = decodedLabel
            val colonIdx = decodedLabel.indexOf(':')
            if (colonIdx >= 0) {
                labelIssuer = decodedLabel.substring(0, colonIdx).trim()
                accountName = decodedLabel.substring(colonIdx + 1).trim()
            }

            val paramIssuer = queryParams["issuer"]?.trim().orEmpty()
            val issuer = paramIssuer.ifEmpty { labelIssuer }
            val digits = queryParams["digits"]?.toIntOrNull()?.takeIf { it in 6..8 } ?: 6
            val period = queryParams["period"]?.toIntOrNull()?.takeIf { it > 0 } ?: 30
            val algorithm = queryParams["algorithm"]?.uppercase()?.ifBlank { "SHA1" } ?: "SHA1"

            AccountEntry(
                email = accountName,
                secret = secret,
                password = "",
                issuer = issuer,
                digits = digits,
                period = period,
                algorithm = algorithm
            ).normalized()
        } catch (_: Exception) {
            null
        }
    }

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = urlDecode(pair.substring(0, idx)).lowercase()
                val value = urlDecode(pair.substring(idx + 1))
                result[key] = value
            }
        }
        return result
    }

    private fun urlDecode(value: String): String {
        return URLDecoder.decode(value, Charsets.UTF_8.name())
    }
}
