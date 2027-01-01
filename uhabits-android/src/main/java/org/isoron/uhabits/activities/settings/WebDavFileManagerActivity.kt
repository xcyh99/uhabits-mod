package org.isoron.uhabits.activities.settings

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.AndroidThemeSwitcher
import org.isoron.uhabits.database.WebDavFileManager
import org.isoron.uhabits.database.WebDavSync
import org.isoron.uhabits.utils.StyledResources
import org.isoron.uhabits.utils.WebDavCredentialsStore

/**
 * User-facing WebDAV browser. The configured server URL is the app's default
 * directory; navigation never changes the configured URL or existing files.
 */
class WebDavFileManagerActivity : AppCompatActivity() {
    private lateinit var manager: WebDavFileManager
    private lateinit var root: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var pathLabel: TextView
    private lateinit var statusLabel: TextView
    private lateinit var selectAllCheckBox: CheckBox
    private var updatingSelectAll = false
    private val rowCheckBoxes = linkedMapOf<String, CheckBox>()
    private val rowViews = linkedMapOf<String, View>()
    private val pathStack = mutableListOf<String>()
    private val selected = linkedMapOf<String, WebDavFileManager.Entry>()
    private var entries: List<WebDavFileManager.Entry> = emptyList()
    private var dark = false
    private var primary = Color.BLACK
    private var secondary = Color.DKGRAY
    private var rowColor = Color.WHITE
    private var alternateRowColor = Color.LTGRAY
    private var selectedRowColor = Color.LTGRAY
    private var dividerColor = Color.GRAY
    private var pendingDownload: WebDavFileManager.Entry? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as HabitsApplication).component.preferences.let { AndroidThemeSwitcher(this, it).apply() }
        super.onCreate(savedInstanceState)
        title = "网盘文件管理"
        val credentials = WebDavCredentialsStore(this).load()
        if (credentials.server.isBlank() || credentials.username.isBlank() || credentials.password.isBlank()) {
            Toast.makeText(this, "请先在 WebDAV 设置中填写服务器和账号", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        manager = WebDavFileManager(WebDavSync.Config(credentials.server, credentials.username, credentials.password))
        pathStack.add(manager.rootHref())
        val styled = StyledResources(this)
        val background = styled.getColor(org.isoron.uhabits.R.attr.contrast0)
        rowColor = styled.getColor(org.isoron.uhabits.R.attr.contrast0)
        alternateRowColor = styled.getColor(org.isoron.uhabits.R.attr.contrast20)
        selectedRowColor = styled.getColor(org.isoron.uhabits.R.attr.highlightedBackgroundColor)
        primary = styled.getColor(org.isoron.uhabits.R.attr.contrast100)
        secondary = styled.getColor(org.isoron.uhabits.R.attr.contrast80)
        dividerColor = styled.getColor(org.isoron.uhabits.R.attr.contrast40)
        dark = androidx.core.graphics.ColorUtils.calculateLuminance(background) < .5
        buildUi(background)
        refresh()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun buildUi(background: Int) {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(14))
            setBackgroundColor(background)
        }
        pathLabel = TextView(this).apply {
            textSize = 13f
            setTextColor(secondary)
            setPadding(dp(3), dp(4), dp(3), dp(8))
        }
        root.addView(pathLabel)
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        nav.addView(actionButton("上一级", "#546E7A") { goUp() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(4) })
        nav.addView(actionButton("刷新", "#546E7A") { refresh() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
        nav.addView(actionButton("新建文件夹", "#6D4C41") { createFolder() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(4) })
        root.addView(nav)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("上传文件", "#2E7D32") { chooseUpload() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(4) })
        actions.addView(actionButton("删除所选", "#C62828") { deleteSelected() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(4) })
        root.addView(actions, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(7) })
        statusLabel = TextView(this).apply {
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(3), dp(8), dp(3), dp(5))
        }
        root.addView(statusLabel)
        selectAllCheckBox = CheckBox(this).apply {
            text = "全选当前目录"
            textSize = 13f
            setTextColor(primary)
            buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(190, 145, 45))
            setPadding(dp(2), dp(2), dp(2), dp(4))
            setOnCheckedChangeListener { _, checked ->
                if (updatingSelectAll) return@setOnCheckedChangeListener
                selected.clear()
                if (checked) entries.forEach { selected[it.href] = it }
                updateSelectionUi()
                statusLabel.text = "当前选择 ${selected.size} 项"
            }
        }
        root.addView(selectAllCheckBox)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(list)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun actionButton(label: String, color: String, action: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor(color))
            minHeight = dp(42)
            setPadding(dp(4), dp(5), dp(4), dp(5))
            setOnClickListener { action() }
        }

    private fun currentHref() = pathStack.last()

    private fun refresh() {
        statusLabel.text = "正在读取服务器目录……"
        setBusy(true)
        val href = currentHref()
        Thread {
            val result = runCatching { manager.list(href) }
            runOnUiThread {
                setBusy(false)
                result.fold(
                    { rows ->
                        entries = rows
                        selected.clear()
                        render()
                        statusLabel.text = "共 ${rows.size} 项；列表来自服务器实时读取"
                    },
                    { error ->
                        statusLabel.text = "读取失败：${error.message ?: "网络错误"}"
                        Toast.makeText(this, error.message ?: "读取网盘目录失败", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }.start()
    }

    private fun setBusy(busy: Boolean) {
        root.isEnabled = !busy
        list.isEnabled = !busy
    }

    private fun updateSelectionUi() {
        // Keep the master checkbox and every visible row checkbox in sync.
        // The guard prevents programmatic updates from re-entering listeners.
        updatingSelectAll = true
        try {
            selectAllCheckBox.isEnabled = entries.isNotEmpty()
            selectAllCheckBox.isChecked = entries.isNotEmpty() &&
                entries.all { selected.containsKey(it.href) }
            rowCheckBoxes.forEach { (href, checkBox) ->
                checkBox.isChecked = selected.containsKey(href)
                rowViews[href]?.setBackgroundColor(
                    if (selected.containsKey(href)) selectedRowColor
                    else if ((entries.indexOfFirst { it.href == href } % 2) == 0) rowColor
                    else alternateRowColor
                )
            }
        } finally {
            updatingSelectAll = false
        }
    }

    private fun render() {
        pathLabel.text = "当前位置：${manager.displayPath(currentHref())}"
        updateSelectionUi()
        list.removeAllViews()
        rowCheckBoxes.clear()
        rowViews.clear()
        if (entries.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "此目录为空"
                textSize = 14f
                setTextColor(secondary)
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(30), dp(10), dp(30))
            })
        }
        entries.forEach { entry ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setBackgroundColor(
                    if (selected.containsKey(entry.href)) selectedRowColor
                    else if (entries.indexOf(entry) % 2 == 0) rowColor else alternateRowColor
                )
            }
            val check = CheckBox(this).apply {
                isChecked = selected.containsKey(entry.href)
                buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(190, 145, 45))
                setOnCheckedChangeListener { _, checked ->
                    if (updatingSelectAll) return@setOnCheckedChangeListener
                    if (checked) selected[entry.href] = entry else selected.remove(entry.href)
                    statusLabel.text = "当前选择 ${selected.size} 项"
                    updateSelectionUi()
                }
            }
            rowCheckBoxes[entry.href] = check
            rowViews[entry.href] = row
            row.addView(check, LinearLayout.LayoutParams(dp(32), dp(32)))
            val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            details.addView(TextView(this).apply {
                text = (if (entry.isDirectory) "📁 " else "📄 ") + entry.name
                textSize = 13f
                setTextColor(primary)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 2
            })
            val localModified = manager.formatModifiedTime(entry.modified) ?: "修改时间未知"
            val sizeOrType = if (entry.isDirectory) "文件夹" else formatSize(entry.size)
            details.addView(TextView(this).apply {
                text = "渠道：WebDAV  ·  $localModified  ·  $sizeOrType"
                textSize = 10f
                setTextColor(secondary)
                maxLines = 1
            })
            row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply {
                text = "操作"
                textSize = 12f
                setTextColor(if (dark) Color.rgb(238, 193, 89) else Color.rgb(145, 103, 18))
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(12), dp(8), dp(12))
                setOnClickListener { showEntryActions(entry) }
            })
            row.setOnClickListener {
                if (entry.isDirectory) {
                    pathStack.add(if (entry.href.endsWith("/")) entry.href else entry.href + "/")
                    refresh()
                } else showEntryActions(entry)
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2))
            list.addView(View(this).apply { setBackgroundColor(dividerColor) },
                LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    private fun formatSize(size: Long?): String {
        if (size == null) return "大小未知"
        if (size < 1024) return "$size B"
        if (size < 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.1f KB", size / 1024.0)
        return String.format(java.util.Locale.ROOT, "%.1f MB", size / (1024.0 * 1024.0))
    }

    private fun goUp() {
        if (pathStack.size <= 1) {
            Toast.makeText(this, "已经是 WebDAV 起始目录", Toast.LENGTH_SHORT).show()
            return
        }
        pathStack.removeAt(pathStack.lastIndex)
        selected.clear()
        refresh()
    }

    private fun createFolder() {
        val input = EditText(this).apply { hint = "文件夹名称"; setSingleLine(true) }
        AlertDialog.Builder(this).setTitle("新建文件夹").setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("创建") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) return@setPositiveButton
                runOperation("正在创建文件夹……") { manager.createDirectory(currentHref(), name) }
            }.show()
    }

    private fun showEntryActions(entry: WebDavFileManager.Entry) {
        val actions = if (entry.isDirectory) arrayOf("进入文件夹", "重命名", "删除") else arrayOf("下载", "重命名", "删除", "查看信息")
        AlertDialog.Builder(this).setTitle(entry.name).setItems(actions) { _, which ->
            when (actions[which]) {
                "进入文件夹" -> {
                    pathStack.add(if (entry.href.endsWith("/")) entry.href else entry.href + "/")
                    refresh()
                }
                "下载" -> chooseDownload(entry)
                "重命名" -> rename(entry)
                "删除" -> confirmDelete(listOf(entry))
                "查看信息" -> AlertDialog.Builder(this).setTitle("文件信息")
                    .setMessage("名称：${entry.name}\n路径：${manager.displayPath(entry.href)}\n大小：${formatSize(entry.size)}\n修改时间：${manager.formatModifiedTime(entry.modified) ?: "未知"}")
                    .setPositiveButton("关闭", null).show()
            }
        }.show()
    }

    private fun rename(entry: WebDavFileManager.Entry) {
        val input = EditText(this).apply { setSingleLine(true); setText(entry.name); setSelection(text.length) }
        AlertDialog.Builder(this).setTitle("重命名").setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotBlank() && name != entry.name) {
                    AlertDialog.Builder(this).setTitle("确认重命名")
                        .setMessage("原路径：${manager.displayPath(entry.href)}\n新名称：$name")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认") { _, _ -> runOperation("正在重命名……") { manager.rename(entry, name) } }
                        .show()
                }
            }.show()
    }

    private fun deleteSelected() {
        if (selected.isEmpty()) {
            Toast.makeText(this, "请先勾选要删除的文件或文件夹", Toast.LENGTH_SHORT).show()
            return
        }
        confirmDelete(selected.values.toList())
    }

    private fun confirmDelete(items: List<WebDavFileManager.Entry>) {
        val paths = items.joinToString("\n") { manager.displayPath(it.href) }
        val directories = items.filter { it.isDirectory }.size
        val message = buildString {
            append("即将删除 ${items.size} 项：\n$paths")
            if (directories > 0) append("\n\n其中包含 $directories 个文件夹。删除文件夹时会递归删除其全部子文件和子文件夹。")
            append("\n\n此操作无法撤销，请确认完整路径和数量无误。")
        }
        AlertDialog.Builder(this).setTitle("确认删除 ${items.size} 项")
            .setMessage(message)
            .setNegativeButton("取消", null)
            .setPositiveButton("确认删除") { _, _ ->
                runOperation("正在删除，请勿关闭页面……") {
                    // Delete explicitly selected descendants before their selected parent folders.
                    items.sortedByDescending { it.href.length }.forEach { manager.delete(it) }
                }
            }.show()
    }

    private fun chooseUpload() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQUEST_UPLOAD)
    }

    private fun chooseDownload(entry: WebDavFileManager.Entry) {
        pendingDownload = entry
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, entry.name)
        }
        startActivityForResult(intent, REQUEST_DOWNLOAD)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQUEST_UPLOAD -> upload(uri)
            REQUEST_DOWNLOAD -> {
                val entry = pendingDownload ?: return
                pendingDownload = null
                runOperation("正在下载文件……") {
                    contentResolver.openOutputStream(uri)?.use { manager.download(entry, it) }
                        ?: throw IllegalStateException("无法写入所选位置")
                }
            }
        }
    }

    private fun upload(uri: Uri) {
        val name = queryDisplayName(uri) ?: "upload_${System.currentTimeMillis()}"
        runOperation("正在上传 $name……") {
            val input = contentResolver.openInputStream(uri) ?: throw IllegalStateException("无法读取所选文件")
            input.use { manager.upload(currentHref(), name, it) }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    private fun runOperation(message: String, operation: () -> Any?) {
        statusLabel.text = message
        setBusy(true)
        Thread {
            val result = runCatching { operation() }
            runOnUiThread {
                setBusy(false)
                result.fold(
                    { value ->
                        Toast.makeText(this, value?.toString()?.let { "操作完成：$it" } ?: "操作成功", Toast.LENGTH_LONG).show()
                        refresh()
                    },
                    { error ->
                        statusLabel.text = "操作失败：${error.message ?: "网络错误"}"
                        Toast.makeText(this, error.message ?: "WebDAV 操作失败", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }.start()
    }

    companion object {
        private const val REQUEST_UPLOAD = 761
        private const val REQUEST_DOWNLOAD = 762
    }
}
