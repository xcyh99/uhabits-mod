package org.isoron.uhabits.activities.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.R
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.utils.StyledResources
import org.isoron.uhabits.widgets.ComboWidgetTrace
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Device-local diagnostic trace viewer and controls. */
class ComboWidgetTraceActivity : AppCompatActivity() {
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun primary() = StyledResources(this).getColor(R.attr.contrast200)
    private fun secondary() = StyledResources(this).getColor(R.attr.contrast80)

    private lateinit var countLabel: TextView
    private lateinit var logContent: TextView
    private lateinit var recordSwitch: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as HabitsApplication
        AndroidThemeSwitcher(this, app.component.preferences).apply()
        super.onCreate(savedInstanceState)
        title = "整段日志"

        val background = StyledResources(this).getColor(R.attr.contrast0)
        val cardBackground = StyledResources(this).getColor(R.attr.contrast10)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(background)
        }

        root.addView(TextView(this).apply {
            text = "整段日志"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(primary())
            setPadding(dp(2), dp(8), dp(2), dp(6))
        })
        root.addView(TextView(this).apply {
            text = "最多保留最近 300 条事件；达到上限后自动覆盖最旧记录。日志仅保存在本机，不进入完整备份。"
            textSize = 12f
            setTextColor(secondary())
            setPadding(dp(2), 0, dp(2), dp(12))
        })

        recordSwitch = Switch(this).apply {
            text = "开启诊断记录"
            textSize = 14f
            setTextColor(primary())
            isChecked = ComboWidgetTrace.isEnabled(this@ComboWidgetTraceActivity)
        }
        root.addView(recordSwitch, LinearLayout.LayoutParams(-1, dp(52)))
        recordSwitch.setOnCheckedChangeListener { _, enabled ->
            ComboWidgetTrace.setEnabled(this, enabled)
            Toast.makeText(
                this,
                if (enabled) "已开启记录" else "已关闭记录，现有记录保留",
                Toast.LENGTH_SHORT
            ).show()
        }

        countLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(secondary())
            setPadding(dp(2), dp(4), dp(2), dp(8))
        }
        root.addView(countLabel)

        fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            minHeight = dp(46)
            setOnClickListener { action() }
        }

        root.addView(actionButton("刷新日志") { refreshLog() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(6) })
        root.addView(actionButton("分享诊断文件（TXT）") { shareDiagnostics() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(6) })
        root.addView(actionButton("复制诊断内容") { copyDiagnostics() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(6) })
        root.addView(actionButton("清空并重新开始") { confirmClear() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(10) })

        logContent = TextView(this).apply {
            textSize = 11f
            setTextColor(primary())
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackground(android.graphics.drawable.GradientDrawable().apply {
                setColor(cardBackground)
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), secondary())
            })
        }
        root.addView(logContent, LinearLayout.LayoutParams(-1, -2))
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })
        refreshLog()
    }

    private fun refreshLog() {
        val trace = ComboWidgetTrace.read(this)
        val count = trace.lineSequence().count { it.isNotBlank() }
        countLabel.text = "当前记录：$count / 300 条"
        logContent.text = trace.ifBlank { "暂无诊断记录。开启记录并复现需要排查的问题后，点击“刷新日志”查看。" }
    }

    private fun diagnosticReport(): String {
        val trace = ComboWidgetTrace.read(this)
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        return buildString {
            appendLine("十字习惯整段诊断日志")
            appendLine("生成时间：$date")
            appendLine("功能版本：117.29")
            appendLine("设备：${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            appendLine("系统：Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
            appendLine("记录条数：${trace.lineSequence().count { it.isNotBlank() }} / 300")
            appendLine("--------------------------------------------------")
            append(trace)
        }
    }

    private fun copyDiagnostics() {
        if (ComboWidgetTrace.read(this).isBlank()) {
            Toast.makeText(this, "目前没有诊断记录", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("十字习惯整段诊断日志", diagnosticReport()))
        Toast.makeText(this, "诊断内容已复制", Toast.LENGTH_SHORT).show()
    }

    private fun shareDiagnostics() {
        if (ComboWidgetTrace.read(this).isBlank()) {
            Toast.makeText(this, "目前没有诊断记录", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val file = File(cacheDir, "shizi-full-diagnostics.txt")
            file.writeText(diagnosticReport())
            val uri: Uri = FileProvider.getUriForFile(this, packageName, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "十字习惯整段诊断日志")
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(contentResolver, "诊断日志", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "分享诊断日志"))
        }.onFailure {
            Toast.makeText(this, "生成诊断文件失败：${it.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun confirmClear() {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("清空并重新开始")
            .setMessage("确定清空现有全部诊断日志，并立即重新开启记录吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("清空") { _, _ ->
                runCatching {
                    ComboWidgetTrace.clear(this)
                    ComboWidgetTrace.setEnabled(this, true)
                    recordSwitch.isChecked = true
                    refreshLog()
                }.onSuccess {
                    Toast.makeText(this, "日志已清空，已重新开始记录", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(this, "清空失败：${it.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
                }
            }.show()
    }
}
