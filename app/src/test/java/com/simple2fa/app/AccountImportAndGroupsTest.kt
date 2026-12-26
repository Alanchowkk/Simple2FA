package com.simple2fa.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AccountImportAndGroupsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val secret = "JBSWY3DPEHPK3PXP"

    @Test
    fun importsDashRecordWithEmptySecretAndPhoneFields() {
        val url = "http://example.com/api/record?token=test----token&format=json"
        val result = AccountImport.parse("a@example.com----test-password------------+85290000000----$url")
        val account = result.accounts.single()

        assertEquals(0, result.rejected)
        assertEquals("a@example.com", account.email)
        assertEquals("test-password", account.password)
        assertEquals("", account.secret)
        assertEquals("+85290000000", account.phone)
        assertEquals(url, account.smsUrl)
    }

    @Test
    fun importsLabelledAndPositionalRecordsWithLineBreaks() {
        val result = AccountImport.parse(
            """
            邮箱：a@example.com ||
            密码：one
            || 2fa密钥：$secret
            b@example.com
            ||
            two ||
            $secret
            c@example.com
            three
            $secret
            """.trimIndent().replace("\n", "\r\n")
        )

        assertEquals(0, result.rejected)
        assertEquals(listOf("one", "two", "three"), result.accounts.map { it.password })
        assertEquals(listOf(secret, secret, secret), result.accounts.map { it.secret })
    }

    @Test
    fun roundTripsExportAndReportsInvalidRecords() {
        val accounts = listOf(
            AccountEntry(email = "a@example.com", password = "one", secret = secret),
            AccountEntry(email = "b@example.com", phone = "+85290000000", smsUrl = "https://example.com/?a=1&b=2"),
            AccountEntry(secret = secret)
        )
        val text = AccountRepository.formatExportAll(accounts)
        val result = AccountImport.parse("$text\n邮箱：c@example.com || 2fa密钥：invalid!\n")
        assertEquals(1, result.rejected)
        assertEquals(accounts, result.accounts.zip(accounts).map { (parsed, original) -> parsed.copy(id = original.id) })
    }

    @Test
    fun discoversFileGroupsAndKeepsWritesSeparate() {
        val folder = tempFolder.root
        File(folder, "accounts.json").writeText("""[{"email":"old@example.com","secret":"$secret"}]""")
        File(folder, "export.txt").writeText("export")
        val defaultGroup = AccountRepository(folder)
        assertEquals("默认分组.json", defaultGroup.accountsFile.name)
        assertEquals("默认分组.json", defaultGroup.createGroup("默认分组"))
        assertTrue(defaultGroup.loadAccounts().isEmpty())
        val legacyGroup = AccountRepository(folder, "accounts.json")
        val legacy = legacyGroup.loadAccounts().single()
        assertEquals("", legacy.phone)
        assertEquals("", legacy.smsUrl)

        assertEquals("工作.json", defaultGroup.createGroup("工作"))
        assertNull(defaultGroup.createGroup("工作"))
        assertNull(defaultGroup.createGroup("../escape"))
        assertEquals(listOf("accounts.json", "工作.json", "默认分组.json"), defaultGroup.listGroups())

        val workGroup = AccountRepository(folder, "工作.json")
        assertTrue(workGroup.loadAccounts().isEmpty())
        val account = AccountEntry(email = "work@example.com", phone = "1234567", smsUrl = "https://example.com")
        assertTrue(workGroup.saveAccounts(listOf(account)))
        assertEquals(account, workGroup.loadAccounts().single())
        assertEquals("old@example.com", legacyGroup.loadAccounts().single().email)
    }
}
