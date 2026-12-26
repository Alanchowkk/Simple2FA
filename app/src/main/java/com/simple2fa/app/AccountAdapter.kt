package com.simple2fa.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.simple2fa.app.databinding.ItemAccountBinding

class AccountAdapter(
    private val onItemClick: (AccountEntry) -> Unit,
    private val onCopyCodeClick: (AccountEntry, String) -> Unit
) : RecyclerView.Adapter<AccountAdapter.ViewHolder>() {

    private var items: List<AccountEntry> = emptyList()

    fun submitList(newItems: List<AccountEntry>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAccountBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(
        private val binding: ItemAccountBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: AccountEntry) {
            val now = System.currentTimeMillis()
            val rawCode = try {
                TotpGenerator.generateCode(
                    secret = entry.secret,
                    timeMillis = now,
                    period = entry.period,
                    digits = entry.digits,
                    algorithm = entry.algorithm
                )
            } catch (_: Exception) {
                "------"
            }

            val formattedCode = if (rawCode.length == 6) {
                "${rawCode.substring(0, 3)} ${rawCode.substring(3, 6)}"
            } else {
                rawCode
            }

            val remaining = TotpGenerator.remainingSeconds(now, entry.period)
            val hasSecret = entry.secret.isNotBlank()

            binding.tvEmail.text = entry.email.ifBlank { "未命名账号" }
            if (entry.issuer.isNotBlank()) {
                binding.tvIssuer.visibility = View.VISIBLE
                binding.tvIssuer.text = entry.issuer
            } else {
                binding.tvIssuer.visibility = View.GONE
            }

            binding.tvPasswordHint.text = if (entry.password.isNotBlank()) {
                "密码：已设置（点击卡片查看/修改）"
            } else {
                "密码：未设置（点击卡片可添加）"
            }

            binding.tvCode.text = if (hasSecret) formattedCode else "未设置 2FA 密钥"
            binding.tvCode.textSize = if (hasSecret) 28f else 15f
            binding.tvRemaining.visibility = if (hasSecret) View.VISIBLE else View.GONE
            binding.progressRemaining.visibility = if (hasSecret) View.VISIBLE else View.GONE
            binding.btnCopyCode.visibility = if (hasSecret) View.VISIBLE else View.GONE
            binding.tvRemaining.text = "${remaining}s"
            binding.progressRemaining.max = entry.period
            binding.progressRemaining.progress = remaining

            binding.root.setOnClickListener { onItemClick(entry) }
            binding.tvCode.setOnClickListener(if (hasSecret) View.OnClickListener {
                onCopyCodeClick(entry, rawCode)
            } else null)
            binding.tvCode.isClickable = hasSecret
            binding.btnCopyCode.setOnClickListener { onCopyCodeClick(entry, rawCode) }
        }
    }
}
