package com.simple2fa.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.appcompat.widget.PopupMenu
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.simple2fa.app.databinding.ActivityMainBinding
import com.simple2fa.app.databinding.DialogAccountEditBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: AccountRepository
    private lateinit var adapter: AccountAdapter
    private var activeGroup: String? = null
    private var groupReadable = false
    private val groupPreferences by lazy { getSharedPreferences("groups", MODE_PRIVATE) }

    private val accounts = mutableListOf<AccountEntry>()
    private val tickerHandler = Handler(Looper.getMainLooper())
    private val tickerRunnable = object : Runnable {
        override fun run() {
            if (accounts.any { it.secret.isNotEmpty() }) {
                adapter.notifyDataSetChanged()
            }
            tickerHandler.postDelayed(this, 1000L)
        }
    }

    private val legacyStoragePermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updatePermissionAndReload()
    }

    private val manageFilesSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updatePermissionAndReload()
    }

    private val qrScanLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (contents.isNullOrBlank()) {
            return@registerForActivityResult
        }
        val scannedGroup = activeGroup
        updatePermissionAndReload()
        if (scannedGroup != null && scannedGroup == activeGroup && canEditGroup()) {
            handleScannedText(contents)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        activeGroup = groupPreferences.getString("selected_group", null)
        repository = AccountRepository()
        setupToolbar()
        setupRecyclerView()
        setupActions()

        if (!AccountRepository.hasStoragePermission(this)) {
            requestStoragePermission()
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionAndReload()
        tickerHandler.removeCallbacks(tickerRunnable)
        tickerHandler.post(tickerRunnable)
    }

    override fun onPause() {
        super.onPause()
        tickerHandler.removeCallbacks(tickerRunnable)
    }

    private fun setupToolbar() {
        binding.btnNewGroup.setOnClickListener { showNewGroupDialog() }
        binding.btnGroups.setOnClickListener { showGroups() }
        binding.toolbar.setOnMenuItemClickListener { item: MenuItem ->
            when (item.itemId) {
                R.id.action_export -> {
                    showExportDialog()
                    true
                }
                R.id.action_refresh -> {
                    updatePermissionAndReload()
                    true
                }
                else -> false
            }
        }
    }

    private fun setupRecyclerView() {
        adapter = AccountAdapter(
            onItemClick = { entry -> showAccountDialog(existing = entry) },
            onCopyCodeClick = { entry, code ->
                if (code.all { it.isDigit() }) {
                    copyToClipboard("2FA 验证码", code)
                    Toast.makeText(this, "已复制验证码：$code", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "密钥无效，无法生成验证码", Toast.LENGTH_SHORT).show()
                }
            }
        )
        binding.recyclerAccounts.layoutManager = LinearLayoutManager(this)
        binding.recyclerAccounts.adapter = adapter
    }

    private fun setupActions() {
        binding.btnGrantPermission.setOnClickListener {
            requestStoragePermission()
        }
        binding.fabImport.setOnClickListener {
            showImportDialog()
        }
        binding.fabScan.setOnClickListener {
            if (canEditGroup()) launchQrScanner()
        }
        binding.fabManual.setOnClickListener {
            if (canEditGroup()) showAccountDialog(existing = null)
        }
    }

    private fun updatePermissionAndReload(): List<String> {
        val granted = AccountRepository.hasStoragePermission(this)
        binding.bannerPermission.visibility = if (granted) View.GONE else View.VISIBLE

        var groups = if (granted) repository.listGroups() else null
        if (groups != null && AccountRepository.DEFAULT_GROUP_FILE_NAME !in groups) {
            repository.createGroup(AccountRepository.DEFAULT_GROUP_FILE_NAME.substringBeforeLast('.'))
            groups = repository.listGroups()
        }
        val availableGroups = groups.orEmpty()
        val selected = activeGroup?.takeIf { it in availableGroups }
            ?: AccountRepository.DEFAULT_GROUP_FILE_NAME.takeIf { it in availableGroups }
            ?: availableGroups.firstOrNull()
        activeGroup = selected
        if (selected != null) groupPreferences.edit().putString("selected_group", selected).apply()

        val loaded = selected?.let {
            repository = AccountRepository(fileName = it)
            repository.readAccounts()
        }
        groupReadable = loaded != null
        accounts.clear()
        accounts.addAll(loaded.orEmpty())
        refreshAccountViews()
        return availableGroups
    }

    private fun refreshAccountViews() {
        val group = activeGroup
        binding.btnGroups.text = group?.let(::groupLabel) ?: "选择分组"
        adapter.submitList(accounts.toList())
        binding.tvEmpty.visibility = if (accounts.isEmpty()) View.VISIBLE else View.GONE
        binding.tvStoragePath.text = when {
            group == null -> "请选择或新建分组"
            !groupReadable -> "无法读取分组 JSON：$group"
            else -> "存储位置：${repository.accountsFile.absolutePath}（共 ${accounts.size} 个）"
        }
    }

    private fun groupLabel(fileName: String): String = fileName.substringBeforeLast('.')

    private fun showGroups() {
        if (!requireStorage()) return
        val groups = updatePermissionAndReload()
        if (groups.isEmpty()) {
            Toast.makeText(this, "无法读取分组目录", Toast.LENGTH_SHORT).show()
            return
        }
        PopupMenu(this, binding.btnGroups).apply {
            groups.forEachIndexed { index, name ->
                menu.add(0, index, index, groupLabel(name)).isChecked = name == activeGroup
            }
            menu.setGroupCheckable(0, true, true)
            setOnMenuItemClickListener {
                activeGroup = groups[it.itemId]
                updatePermissionAndReload()
                true
            }
            show()
        }
    }

    private fun showNewGroupDialog() {
        if (!requireStorage()) return
        val (layout, input) = dialogInput("分组名称", InputType.TYPE_CLASS_TEXT)
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("新建分组")
            .setView(layout)
            .setPositiveButton("新建", null)
            .setNegativeButton("取消", null)
            .show()
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val fileName = repository.createGroup(input.text.toString())
            if (fileName == null) {
                layout.error = "名称无效、分组已存在或无法写入目录"
                return@setOnClickListener
            }
            activeGroup = fileName
            updatePermissionAndReload()
            dialog.dismiss()
        }
    }

    private fun dialogInput(hint: String, type: Int): Pair<TextInputLayout, TextInputEditText> {
        val padding = (20 * resources.displayMetrics.density).toInt()
        val layout = TextInputLayout(this).apply {
            this.hint = hint
            setPadding(padding, padding / 2, padding, 0)
        }
        val input = TextInputEditText(layout.context).apply { inputType = type }
        layout.addView(input)
        return layout to input
    }

    private fun requireStorage(): Boolean {
        if (AccountRepository.hasStoragePermission(this)) return true
        requestStoragePermission()
        return false
    }

    private fun canEditGroup(): Boolean {
        if (!requireStorage()) return false
        if (groupReadable) return true
        Toast.makeText(this, "请先选择可读取的分组", Toast.LENGTH_SHORT).show()
        return false
    }

    private fun requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                manageFilesSettingsLauncher.launch(intent)
            } catch (_: Exception) {
                val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                manageFilesSettingsLauncher.launch(intent)
            }
        } else {
            legacyStoragePermLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    private fun launchQrScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("请扫描 Google Authenticator 二维码")
            setBeepEnabled(false)
            setOrientationLocked(true)
        }
        qrScanLauncher.launch(options)
    }

    private fun handleScannedText(rawText: String) {
        val trimmed = rawText.trim()
        val parsed = TotpGenerator.parseOtpAuthUri(trimmed)
        if (parsed != null) {
            if (persistAndRefresh(listOf(parsed) + accounts)) {
                Toast.makeText(this, "已扫码添加", Toast.LENGTH_SHORT).show()
            }
            return
        }

        val cleanedSecret = trimmed.replace("\\s+".toRegex(), "").uppercase()
        if (TotpGenerator.isValidSecret(cleanedSecret)) {
            showAccountDialog(
                existing = AccountEntry(
                    email = "",
                    secret = cleanedSecret,
                    password = ""
                ),
                isNewFromScan = true
            )
        } else {
            Toast.makeText(this, "无法识别的二维码内容", Toast.LENGTH_LONG).show()
        }
    }

    private fun showAccountDialog(existing: AccountEntry?, isNewFromScan: Boolean = false) {
        val group = activeGroup
        val dialogBinding = DialogAccountEditBinding.inflate(layoutInflater)
        val isEditing = existing != null && !isNewFromScan

        if (existing != null) {
            dialogBinding.etEmail.setText(existing.email)
            dialogBinding.etPassword.setText(existing.password)
            dialogBinding.etSecret.setText(existing.secret)
            dialogBinding.etIssuer.setText(existing.issuer)
            dialogBinding.etPhone.setText(existing.phone)
            dialogBinding.etSmsUrl.setText(existing.smsUrl)
        }

        if (isEditing) {
            dialogBinding.layoutQuickCopy.visibility = View.VISIBLE
            dialogBinding.btnCopyPassword.setOnClickListener {
                val pwd = dialogBinding.etPassword.text?.toString().orEmpty()
                if (pwd.isEmpty()) {
                    Toast.makeText(this, "密码为空", Toast.LENGTH_SHORT).show()
                } else {
                    copyToClipboard("密码", pwd)
                    Toast.makeText(this, "已复制密码", Toast.LENGTH_SHORT).show()
                }
            }
            dialogBinding.btnCopyExportLine.setOnClickListener {
                val previewEntry = AccountEntry(
                    id = existing.id,
                    email = dialogBinding.etEmail.text?.toString().orEmpty().trim(),
                    password = dialogBinding.etPassword.text?.toString().orEmpty(),
                    secret = dialogBinding.etSecret.text?.toString().orEmpty().replace("\\s+".toRegex(), "").uppercase(),
                    phone = dialogBinding.etPhone.text?.toString().orEmpty().trim(),
                    smsUrl = dialogBinding.etSmsUrl.text?.toString().orEmpty().trim()
                )
                val line = AccountRepository.formatExportLine(previewEntry)
                copyToClipboard("2FA导出", line)
                Toast.makeText(this, "已复制该账号导出格式", Toast.LENGTH_SHORT).show()
            }
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(if (isEditing) "查看 / 修改 2FA 账号" else "添加 2FA 账号")
            .setView(dialogBinding.root)
            .setPositiveButton("保存", null)
            .setNegativeButton("取消", null)

        if (isEditing) {
            builder.setNeutralButton("删除") { _, _ ->
                if (group == activeGroup && persistAndRefresh(accounts.filterNot { it.id == existing.id })) {
                    Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val dialog = builder.create()
        dialog.setOnShowListener {
            val saveButton = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
            saveButton.setOnClickListener {
                if (group != activeGroup) {
                    dialog.dismiss()
                    return@setOnClickListener
                }
                val rawSecretInput = dialogBinding.etSecret.text?.toString().orEmpty().trim()
                val emailInput = dialogBinding.etEmail.text?.toString().orEmpty().trim()
                val passwordInput = dialogBinding.etPassword.text?.toString().orEmpty()
                val issuerInput = dialogBinding.etIssuer.text?.toString().orEmpty().trim()

                val phone = dialogBinding.etPhone.text?.toString().orEmpty().trim()
                val smsUrl = dialogBinding.etSmsUrl.text?.toString().orEmpty().trim()

                if (smsUrl.isNotEmpty() && !AccountImport.isValidSmsUrl(smsUrl)) {
                    dialogBinding.etSmsUrl.error = "请输入有效的 HTTP 或 HTTPS 链接"
                    return@setOnClickListener
                }

                val parsedFromUri = TotpGenerator.parseOtpAuthUri(rawSecretInput)
                val finalEntry = if (parsedFromUri != null) {
                    parsedFromUri.copy(
                        id = existing?.takeIf { isEditing }?.id ?: parsedFromUri.id,
                        email = emailInput.ifBlank { parsedFromUri.email },
                        password = passwordInput,
                        issuer = issuerInput.ifBlank { parsedFromUri.issuer },
                        phone = phone,
                        smsUrl = smsUrl
                    )
                } else {
                    val cleanedSecret = rawSecretInput.replace("\\s+".toRegex(), "").uppercase()
                    if (cleanedSecret.isEmpty() && emailInput.isEmpty()) {
                        dialogBinding.etEmail.error = "没有 2FA 密钥时，请输入邮箱或账号名"
                        return@setOnClickListener
                    }
                    if (cleanedSecret.isNotEmpty() && !TotpGenerator.isValidSecret(cleanedSecret)) {
                        dialogBinding.etSecret.error = "请输入有效的 Base32 密钥或 otpauth:// 链接"
                        return@setOnClickListener
                    }
                    AccountEntry(
                        id = existing?.takeIf { isEditing }?.id ?: java.util.UUID.randomUUID().toString(),
                        email = emailInput,
                        secret = cleanedSecret,
                        password = passwordInput,
                        issuer = issuerInput,
                        digits = existing?.digits ?: 6,
                        period = existing?.period ?: 30,
                        algorithm = existing?.algorithm ?: "SHA1",
                        phone = phone,
                        smsUrl = smsUrl
                    ).normalized()
                }

                val index = if (isEditing) accounts.indexOfFirst { it.id == finalEntry.id } else -1
                val updated = accounts.toMutableList()
                if (index >= 0) updated[index] = finalEntry else updated.add(0, finalEntry)
                if (persistAndRefresh(updated)) {
                    Toast.makeText(this, if (isEditing) "已保存修改" else "已添加账号", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun persistAndRefresh(updated: List<AccountEntry>): Boolean {
        if (!canEditGroup()) return false
        if (!repository.accountsFile.isFile || !repository.saveAccounts(updated)) {
            Toast.makeText(this, "写入 JSON 失败，请检查分组文件", Toast.LENGTH_LONG).show()
            return false
        }
        accounts.clear()
        accounts.addAll(updated)
        refreshAccountViews()
        return true
    }

    private fun showImportDialog() {
        if (!canEditGroup()) return
        val group = activeGroup ?: return
        val (layout, input) = dialogInput(
            "粘贴账号文本，可一次导入多条",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        )
        input.minLines = 4
        input.maxLines = 8
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("导入到 ${groupLabel(group)}")
            .setView(layout)
            .setPositiveButton("导入", null)
            .setNeutralButton("粘贴", null)
            .setNegativeButton("取消", null)
            .show()
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val pasted = clipboard.primaryClip?.getItemAt(0)?.text
            if (pasted.isNullOrBlank()) {
                layout.error = "剪贴板里没有文本"
            } else {
                layout.error = null
                input.setText(pasted)
            }
        }
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (activeGroup != group) {
                dialog.dismiss()
                return@setOnClickListener
            }
            val result = AccountImport.parse(input.text.toString())
            if (result.accounts.isEmpty()) {
                layout.error = "未识别到账号，请检查分隔符或字段"
            } else if (result.rejected > 0) {
                MaterialAlertDialogBuilder(this)
                    .setMessage("识别到 ${result.accounts.size} 条账号，另有 ${result.rejected} 条无法识别。")
                    .setPositiveButton("导入已识别账号") { _, _ ->
                        if (activeGroup == group && persistAndRefresh(result.accounts + accounts)) {
                            Toast.makeText(this, "已导入 ${result.accounts.size} 条账号", Toast.LENGTH_SHORT).show()
                            dialog.dismiss()
                        }
                    }
                    .setNegativeButton("返回修改", null)
                    .show()
            } else if (persistAndRefresh(result.accounts + accounts)) {
                Toast.makeText(this, "已导入 ${result.accounts.size} 条账号", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }
    }

    private fun showExportDialog() {
        if (accounts.isEmpty()) {
            Toast.makeText(this, "当前没有可导出的账号", Toast.LENGTH_SHORT).show()
            return
        }

        val exportText = AccountRepository.formatExportAll(accounts)

        MaterialAlertDialogBuilder(this)
            .setTitle("导出明文密钥（共 ${accounts.size} 条）")
            .setMessage(exportText)
            .setPositiveButton("导出TXT并复制") { _, _ ->
                copyToClipboard("2FA导出", exportText)
                val file = repository.exportToTxtFile(accounts)
                if (file != null) {
                    Toast.makeText(
                        this,
                        "已复制并保存到：${file.absolutePath}",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(this, "已复制到剪贴板（写入文件需要权限）", Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton("分享") { _, _ ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, exportText)
                }
                startActivity(Intent.createChooser(shareIntent, "分享 2FA 明文密钥"))
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun copyToClipboard(label: String, text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
