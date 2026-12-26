package com.simple2fa.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TotpAndExportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testRfc6238VectorSha1() {
        // RFC 6238 test vector: secret "12345678901234567890" -> Base32 "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        // T = 59s -> 8 digits in RFC is 94287082, 6 digits is 287082
        val code = TotpGenerator.generateCode(
            secret = secret,
            timeMillis = 59_000L,
            period = 30,
            digits = 6,
            algorithm = "SHA1"
        )
        assertEquals("287082", code)
    }

    @Test
    fun testSampleSecretGenerates6Digits() {
        val secret = "JBSWY3DPEHPK3PXP"
        assertTrue(TotpGenerator.isValidSecret(secret))
        val code = TotpGenerator.generateCode(secret, timeMillis = 1_700_000_000_000L)
        assertEquals(6, code.length)
        assertTrue(code.all { it.isDigit() })
    }

    @Test
    fun testParseOtpAuthUri() {
        val uri = "otpauth://totp/Google:sample%40example.com?secret=JBSWY3DPEHPK3PXP&issuer=Google"
        val entry = TotpGenerator.parseOtpAuthUri(uri)
        assertNotNull(entry)
        assertEquals("sample@example.com", entry!!.email)
        assertEquals("JBSWY3DPEHPK3PXP", entry.secret)
        assertEquals("Google", entry.issuer)
        assertEquals("", entry.password)
    }

    @Test
    fun testExportFormatMatchesExpectedChineseTemplate() {
        val entry = AccountEntry(
            email = "sample@example.com",
            password = "sample-password",
            secret = "JBSWY3DPEHPK3PXP"
        )
        val line = AccountRepository.formatExportLine(entry)
        assertEquals(
            "邮箱：sample@example.com        ||       密码： sample-password       ||      2fa密钥：JBSWY3DPEHPK3PXP",
            line
        )
    }

    @Test
    fun testJsonRoundTripInCustomFolder() {
        val repo = AccountRepository(tempFolder.newFolder("Simple2FA"))
        val original = listOf(
            AccountEntry(
                email = "sample@example.com",
                secret = "JBSWY3DPEHPK3PXP",
                password = "sample-password",
                issuer = "Google"
            )
        )
        assertTrue(repo.saveAccounts(original))
        val loaded = repo.loadAccounts()
        assertEquals(1, loaded.size)
        assertEquals("sample@example.com", loaded[0].email)
        assertEquals("sample-password", loaded[0].password)
        assertEquals("JBSWY3DPEHPK3PXP", loaded[0].secret)

        val exportedFile = repo.exportToTxtFile(loaded)
        assertNotNull(exportedFile)
        assertTrue(exportedFile!!.exists())
        assertEquals(AccountRepository.formatExportAll(loaded), exportedFile.readText(Charsets.UTF_8))
    }
}
