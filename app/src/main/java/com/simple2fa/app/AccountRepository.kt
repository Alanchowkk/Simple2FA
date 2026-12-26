package com.simple2fa.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * Reads and writes plaintext JSON 2FA accounts and beginner-friendly TXT exports
 * in /storage/emulated/0/Documents/Simple2FA/.
 */
class AccountRepository(
    private val baseDir: File = defaultStorageDir(),
    private val fileName: String = DEFAULT_GROUP_FILE_NAME
) {

    private val gson = GsonBuilder().setPrettyPrinting().create()

    val accountsFile: File
        get() = File(baseDir, fileName)

    val exportFile: File
        get() = File(baseDir, EXPORT_FILE_NAME)

    private fun ensureDirExists(): Boolean = baseDir.isDirectory || baseDir.mkdirs()

    fun listGroups(): List<String>? {
        if (!ensureDirExists()) return null
        return baseDir.listFiles { file -> file.isFile && file.extension.equals("json", ignoreCase = true) }
            ?.map { it.name }
            ?.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    fun createGroup(name: String): String? {
        val stem = name.trim()
        if (stem.isBlank() || stem == "." || stem == ".." ||
            stem.any { it.isISOControl() || it in "/\\:*?\"<>|" }
        ) return null

        val newFile = File(baseDir, "$stem.json")
        if ((listGroups() ?: return null).any { it.equals(newFile.name, ignoreCase = true) }) return null

        return try {
            if (!newFile.createNewFile()) return null
            try {
                newFile.writeText("[]")
                newFile.name
            } catch (_: Exception) {
                newFile.delete()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun loadAccounts(): List<AccountEntry> = readAccounts().orEmpty()

    fun readAccounts(): List<AccountEntry>? {
        return try {
            val json = accountsFile.readText(Charsets.UTF_8)
            if (json.isBlank()) return emptyList()
            val type = object : TypeToken<List<AccountEntry>>() {}.type
            val parsed: List<AccountEntry>? = gson.fromJson(json, type)
            parsed.orEmpty().map { it.normalized() }
        } catch (_: Exception) {
            null
        }
    }

    fun saveAccounts(accounts: List<AccountEntry>): Boolean {
        return try {
            if (!ensureDirExists()) return false
            val normalized = accounts.map { it.normalized() }
            val temporaryFile = File.createTempFile("accounts-", ".tmp", baseDir)
            try {
                temporaryFile.writeText(gson.toJson(normalized), Charsets.UTF_8)
                temporaryFile.renameTo(accountsFile)
            } finally {
                temporaryFile.delete()
            }
        } catch (_: Exception) {
            false
        }
    }

    fun exportToTxtFile(accounts: List<AccountEntry>): File? {
        return try {
            if (!ensureDirExists()) return null
            val content = formatExportAll(accounts)
            exportFile.writeText(content, Charsets.UTF_8)
            exportFile
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val FOLDER_NAME = "Simple2FA"
        const val DEFAULT_GROUP_FILE_NAME = "默认分组.json"
        const val EXPORT_FILE_NAME = "导出_2FA密钥.txt"

        fun defaultStorageDir(): File {
            val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            return File(docsDir, FOLDER_NAME)
        }

        fun hasStoragePermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                val writeGranted = ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                val readGranted = ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.READ_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                writeGranted && readGranted
            }
        }

        fun formatExportLine(account: AccountEntry): String {
            return buildString {
                append("邮箱：${account.email}        ||       密码： ${account.password}       ||      2fa密钥：${account.secret}")
                if (account.phone.isNotBlank()) append("        ||       电话号码：${account.phone}")
                if (account.smsUrl.isNotBlank()) append("        ||       接码链接：${account.smsUrl}")
            }
        }

        fun formatExportAll(accounts: List<AccountEntry>): String {
            return accounts.joinToString(separator = "\n") { formatExportLine(it) }
        }
    }
}
