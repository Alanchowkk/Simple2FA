package com.simple2fa.app

import java.net.URI

object AccountImport {
    private const val LABELS = "邮箱|密码|2fa密钥|密钥|电话号码|手机号|电话|接码链接"
    private val label = Regex("""^($LABELS)\s*[:：]\s*""", RegexOption.IGNORE_CASE)
    private val labelledSeparator = Regex("""\s*(?:\|\||\n)\s*(?=(?:$LABELS)\s*[:：])""", RegexOption.IGNORE_CASE)
    private val email = Regex("""[^\s@|]+@[^\s@|]+\.[^\s@|]+""")
    private val phone = Regex("""\+?[0-9][0-9 ()-]{4,}[0-9]""")
    private val paddedPipe = Regex("""\s*\|\|\s*""")
    private val positionalSeparator = Regex("""----|\|\||\n""")
    private val urlStart = Regex("""(?:^|----|\|\||\n)\s*(https?://)""", RegexOption.IGNORE_CASE)

    data class Result(val accounts: List<AccountEntry>, val rejected: Int)

    fun parse(text: String): Result {
        val records = mutableListOf<String>()
        val record = mutableListOf<String>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val firstField = line.substringBefore("----").substringBefore("||").trim()
            if (record.isNotEmpty() && (email.matches(firstField) || label.find(line)?.groupValues?.get(1) == "邮箱")) {
                records += record.joinToString("\n")
                record.clear()
            }
            record += line
        }
        if (record.isNotEmpty()) records += record.joinToString("\n")

        val accounts = records.mapNotNull { if (label.containsMatchIn(it)) parseLabelled(it) else parsePositional(it) }
        return Result(accounts, records.size - accounts.size)
    }

    private fun parseLabelled(record: String): AccountEntry? {
        val fields = mutableMapOf<String, String>()
        for (part in record.split(labelledSeparator)) {
            val match = label.find(part) ?: return null
            val key = when (val name = match.groupValues[1].lowercase()) {
                "密钥" -> "2fa密钥"
                "手机号", "电话" -> "电话号码"
                else -> name
            }
            if (fields.put(key, part.substring(match.range.last + 1).trim()) != null) return null
        }
        return validated(
            AccountEntry(
                email = fields["邮箱"].orEmpty(),
                password = fields["密码"].orEmpty(),
                secret = fields["2fa密钥"].orEmpty(),
                phone = fields["电话号码"].orEmpty(),
                smsUrl = fields["接码链接"].orEmpty()
            )
        )
    }

    private fun parsePositional(record: String): AccountEntry? {
        val urlIndex = urlStart.find(record)?.groups?.get(1)?.range?.first
        val fields = record.substring(0, urlIndex ?: record.length)
            .replace(paddedPipe, "||")
            .split(positionalSeparator)
            .map { it.trim() }
            .toMutableList()
        if (fields.size < 2 || !email.matches(fields[0])) return null
        val email = fields.removeAt(0)
        val password = fields.removeAt(0)
        val remaining = fields.filter { it.isNotEmpty() }.toMutableList()
        val phone = remaining.lastOrNull()?.takeIf { phone.matches(it) }.orEmpty()
        if (phone.isNotEmpty()) remaining.removeAt(remaining.lastIndex)
        if (remaining.size > 1) return null

        val smsUrl = urlIndex?.let { record.substring(it).trim() }.orEmpty()
        return validated(
            AccountEntry(
                email = email,
                password = password,
                secret = remaining.singleOrNull().orEmpty(),
                phone = phone,
                smsUrl = smsUrl
            )
        )
    }

    private fun validated(entry: AccountEntry): AccountEntry? {
        val normalized = entry.normalized()
        if (normalized.secret.isEmpty() && normalized.email.isEmpty()) return null
        if (normalized.secret.isNotEmpty() && !TotpGenerator.isValidSecret(normalized.secret)) return null
        if (normalized.smsUrl.isNotEmpty() && !isValidSmsUrl(normalized.smsUrl)) return null
        return normalized
    }

    fun isValidSmsUrl(value: String): Boolean {
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        return !uri.host.isNullOrEmpty() && uri.scheme?.lowercase() in listOf("http", "https")
    }
}
