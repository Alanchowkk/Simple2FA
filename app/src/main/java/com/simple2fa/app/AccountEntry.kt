package com.simple2fa.app

import java.util.UUID

/**
 * Plaintext 2FA account entry stored in JSON.
 */
data class AccountEntry(
    val id: String = UUID.randomUUID().toString(),
    val email: String = "",
    val secret: String = "",
    val password: String = "",
    val issuer: String = "",
    val digits: Int = 6,
    val period: Int = 30,
    val algorithm: String = "SHA1",
    val phone: String = "",
    val smsUrl: String = ""
) {
    /**
     * Ensures fields are non-null and within valid TOTP bounds even if loaded from hand-edited JSON.
     */
    fun normalized(): AccountEntry {
        @Suppress("USELESS_ELVIS")
        val safeId = (id ?: "").ifBlank { UUID.randomUUID().toString() }
        @Suppress("USELESS_ELVIS")
        val safeEmail = (email ?: "").trim()
        @Suppress("USELESS_ELVIS")
        val safeSecret = (secret ?: "").replace("\\s+".toRegex(), "").uppercase()
        @Suppress("USELESS_ELVIS")
        val safePassword = password ?: ""
        @Suppress("USELESS_ELVIS")
        val safeIssuer = (issuer ?: "").trim()
        val safeDigits = if (digits in 6..8) digits else 6
        val safePeriod = if (period > 0) period else 30
        @Suppress("USELESS_ELVIS")
        val safeAlgo = (algorithm ?: "SHA1").uppercase().ifBlank { "SHA1" }
        @Suppress("USELESS_ELVIS")
        val safePhone = (phone ?: "").trim()
        @Suppress("USELESS_ELVIS")
        val safeSmsUrl = (smsUrl ?: "").trim()
        return AccountEntry(
            id = safeId,
            email = safeEmail,
            secret = safeSecret,
            password = safePassword,
            issuer = safeIssuer,
            digits = safeDigits,
            period = safePeriod,
            algorithm = safeAlgo,
            phone = safePhone,
            smsUrl = safeSmsUrl
        )
    }
}
