/*
 * WebDAV backup transport for 十字习惯.
 */
package org.isoron.uhabits.database

import android.content.Context
import android.net.Uri
import android.util.Xml
import androidx.preference.PreferenceManager
import androidx.documentfile.provider.DocumentFile
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.isoron.uhabits.utils.BackupFileName
import org.isoron.uhabits.utils.DatabaseUtils
import org.xmlpull.v1.XmlPullParser
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URL

internal val webDavSharedClient: OkHttpClient by lazy {
    OkHttpClient.Builder().build()
}

class WebDavSync(private val context: Context) {
    enum class UploadKind(val fileLabel: String) {
        LOCAL_BACKUP("LOC"),
        TWO_WAY_MERGED("MRG")
    }

    data class Config(val server: String, val username: String, val password: String)

    data class RemoteFile(
        val name: String,
        val href: String,
        val modified: String?,
        val size: Long?
    )

    private fun serverUrl(config: Config): URL {
        val url = URL(config.server.trimEnd('/') + "/")
        require(url.protocol == "https") { "WebDAV 仅允许使用 HTTPS" }
        return url
    }

    /*
     * Use OkHttp directly. Android's HttpURLConnection rejects WebDAV verbs such
     * as PROPFIND before a request reaches the server.
     */
    private fun request(
        client: OkHttpClient,
        config: Config,
        method: String,
        url: URL,
        depth: String? = null,
        body: RequestBody? = null
    ): Response {
        val base = serverUrl(config)
        require(url.protocol == "https" && url.host.equals(base.host, ignoreCase = true) &&
            url.port == base.port
        ) { "WebDAV 返回了不安全或跨服务器的文件地址" }

        val builder = Request.Builder()
            .url(url)
            .header(
                "Authorization",
                Credentials.basic(config.username, config.password, Charsets.UTF_8)
            )
        if (depth != null) builder.header("Depth", depth)
        return client.newCall(builder.method(method, body).build()).execute()
    }

    private fun withClient(block: (OkHttpClient) -> Unit) {
        // Keep the shared connection pool alive so sequential WebDAV actions
        // can reuse established HTTPS connections instead of repeating TLS setup.
        block(webDavSharedClient)
    }

    private fun propfindBody(includeFileProperties: Boolean): RequestBody {
        val xml = if (includeFileProperties) {
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getlastmodified/><d:getcontentlength/></d:prop></d:propfind>"""
        } else {
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
        }
        return xml.toRequestBody("application/xml; charset=utf-8".toMediaType())
    }

    fun test(config: Config, onProgress: ((String) -> Unit)? = null) = withClient { client ->
        onProgress?.invoke("正在检查服务器地址与 HTTPS 配置")
        val baseUrl = serverUrl(config)
        onProgress?.invoke("正在向 WebDAV 服务器发送目录访问验证请求")
        request(client, config, "PROPFIND", baseUrl, "0", propfindBody(false)).use { response ->
            val code = response.code
            onProgress?.invoke("服务器已响应，HTTP 状态码：$code；正在核对 WebDAV 返回结果")
            if (code != 207 && code != 200) {
                throw IllegalStateException("WebDAV 连接失败，HTTP 状态码：$code")
            }
            onProgress?.invoke("WebDAV 目录访问验证通过")
        }
    }

    fun upload(
        config: Config,
        kind: UploadKind = UploadKind.LOCAL_BACKUP,
        deviceTag: String = BackupFileName.deviceId()
    ) {
        val dir = File(context.cacheDir, "webdav-backup").apply {
            if (!exists() && !mkdirs()) error("无法创建备份临时目录")
        }
        val file = File(DatabaseUtils.saveDatabaseCopy(context, dir))
        val remoteName = "WEB_${deviceTag}_${kind.fileLabel}_${BackupFileName.timestamp()}.db"

        try {
            withClient { client ->
                val body = file.asRequestBody("application/octet-stream".toMediaType())
                request(
                    client, config, "PUT", URL(serverUrl(config), remoteName), body = body
                ).use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("备份上传失败，HTTP 状态码：${response.code}")
                    }
                }
            }
        } finally {
            file.delete()
        }
    }

    /**
     * Uploads the current automatic-sync snapshot to one stable file per device.
     * Repeated PUT requests replace that device's previous snapshot instead of
     * creating an unbounded timestamped backup history. Manual backups continue
     * to use upload() and retain their existing timestamped filenames.
     */
    fun uploadAutoSnapshot(config: Config, deviceTag: String) {
        require(deviceTag.matches(Regex("SYNC_[A-Za-z0-9_-]{16,64}"))) {
            "自动同步设备标识无效"
        }
        val dir = File(context.cacheDir, "webdav-backup").apply {
            if (!exists() && !mkdirs()) error("无法创建备份临时目录")
        }
        val file = File(DatabaseUtils.saveDatabaseCopy(context, dir))
        val remoteName = "AUTO_$deviceTag.db"

        try {
            withClient { client ->
                val body = file.asRequestBody("application/octet-stream".toMediaType())
                request(
                    client, config, "PUT", URL(serverUrl(config), remoteName), body = body
                ).use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("自动同步上传失败，HTTP 状态码：${response.code}")
                    }
                }
            }
        } finally {
            file.delete()
        }
    }

    data class SyncBatchFile(
        val name: String,
        val href: String,
        val deviceId: String,
        val firstOperationId: Long,
        val lastOperationId: Long
    )

    /**
     * Publishes an immutable operation batch. The deterministic filename makes
     * retries idempotent: retrying the same sequence range replaces the same
     * remote object instead of creating duplicate operations.
     */
    fun uploadSyncBatch(config: Config, operations: List<IncrementalSyncJournal.Operation>) {
        require(operations.isNotEmpty()) { "不能上传空的同步批次" }
        val ordered = operations.sortedBy { it.operationId }
        val deviceId = ordered.first().deviceId
        require(deviceId.matches(Regex("[a-f0-9]{32}"))) { "同步设备标识无效" }
        require(ordered.all { it.deviceId == deviceId }) { "一个同步批次只能包含一台设备的操作" }
        for (i in 1 until ordered.size) {
            require(ordered[i].operationId == ordered[i - 1].operationId + 1L) {
                "同步批次操作序号不连续"
            }
        }
        val first = ordered.first().operationId
        val last = ordered.last().operationId
        val batch = JSONObject().apply {
            put("format_version", 1)
            put("device_id", deviceId)
            put("first_operation_id", first)
            put("last_operation_id", last)
            put("operations", JSONArray().apply {
                ordered.forEach { put(it.toJson()) }
            })
        }
        val name = "SYNCLOG_${deviceId}_${first}_${last}.json"
        val body = batch.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        withClient { client ->
            request(client, config, "PUT", URL(serverUrl(config), name), body = body).use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("增量操作上传失败，HTTP 状态码：${response.code}")
                }
            }
        }
    }

    data class SyncAck(
        val deviceId: String,
        val received: Map<String, Long>,
        val latestOperationId: Long,
        val updatedAt: Long,
        val deviceName: String
    )

    /** Publishes this device's causal receipt vector as one atomic WebDAV object. */
    fun uploadSyncAck(
        config: Config,
        deviceId: String,
        received: Map<String, Long>,
        latestOperationId: Long,
        deviceName: String
    ) {
        require(deviceId.matches(Regex("[a-f0-9]{32}")))
        val receipts = JSONObject()
        received.forEach { (peer, operationId) ->
            require(peer.matches(Regex("[a-f0-9]{32}")) && operationId >= 0L)
            receipts.put(peer, operationId)
        }
        val json = JSONObject().apply {
            put("format_version", 1)
            put("device_id", deviceId)
            put("latest_operation_id", latestOperationId)
            put("device_name", deviceName.take(80))
            put("received", receipts)
            put("updated_at", System.currentTimeMillis())
        }
        val body = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        withClient { client ->
            request(
                client, config, "PUT", URL(serverUrl(config), "SYNCACK_${deviceId}.json"),
                body = body
            ).use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("同步确认状态上传失败，HTTP 状态码：${response.code}")
                }
            }
        }
    }

    /** Reads a peer's causal receipt vector, used to distinguish concurrent edits. */
    fun downloadSyncAck(config: Config, deviceId: String): SyncAck? {
        require(deviceId.matches(Regex("[a-f0-9]{32}")))
        val remote = listSyncAckDeviceIds(config).firstOrNull { it == deviceId } ?: return null
        val url = URL(serverUrl(config), "SYNCACK_${remote}.json")
        var source: String? = null
        withClient { client ->
            request(client, config, "GET", url).use { response ->
                if (response.code != 200) {
                    throw IllegalStateException("读取设备同步确认状态失败，HTTP 状态码：${response.code}")
                }
                source = response.body?.string()
                    ?: throw IllegalStateException("设备同步确认状态为空")
            }
        }
        val json = JSONObject(checkNotNull(source))
        require(json.getInt("format_version") == 1)
        require(json.getString("device_id") == deviceId)
        val receivedJson = json.getJSONObject("received")
        val received = mutableMapOf<String, Long>()
        val keys = receivedJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            received[key] = receivedJson.getLong(key)
        }
        return SyncAck(
            deviceId = deviceId,
            received = received,
            latestOperationId = json.getLong("latest_operation_id"),
            updatedAt = json.getLong("updated_at"),
            deviceName = json.optString("device_name", deviceId)
        )
    }

    fun listSyncAckDeviceIds(config: Config): List<String> {
        val result = mutableListOf<String>()
        withClient { client ->
            request(
                client, config, "PROPFIND", serverUrl(config), "1", propfindBody(true)
            ).use { response ->
                if (response.code != 207 && response.code != 200) {
                    throw IllegalStateException("读取设备确认状态列表失败，HTTP 状态码：${response.code}")
                }
                val parser = Xml.newPullParser()
                parser.setInput(ByteArrayInputStream(response.body?.bytes() ?: byteArrayOf()), "UTF-8")
                var event = parser.eventType
                var inResponse = false
                var href: String? = null
                var isCollection = false
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                            "response" -> { inResponse = true; href = null; isCollection = false }
                            "href" -> if (inResponse) href = parser.nextText()
                            "collection" -> if (inResponse) isCollection = true
                        }
                        XmlPullParser.END_TAG -> if (
                            parser.name.substringAfter(':') == "response" && inResponse
                        ) {
                            val rawName = href?.let {
                                Uri.parse(it).lastPathSegment ?: it.substringAfterLast('/')
                            }
                            val name = rawName?.let { Uri.decode(it) }.orEmpty()
                            val match = Regex("^SYNCACK_([a-f0-9]{32})\\.json$").matchEntire(name)
                            if (!isCollection && match != null) result += match.groupValues[1]
                            inResponse = false
                        }
                    }
                    event = parser.next()
                }
            }
        }
        return result.distinct()
    }

    /** Lists append-only operation batches belonging to all participating devices. */
    fun listSyncBatchFiles(config: Config): List<SyncBatchFile> {
        val result = mutableListOf<SyncBatchFile>()
        withClient { client ->
            request(
                client, config, "PROPFIND", serverUrl(config), "1", propfindBody(true)
            ).use { response ->
                val code = response.code
                val xml = response.body?.bytes() ?: byteArrayOf()
                if (code != 207 && code != 200) {
                    throw IllegalStateException("读取增量同步目录失败，HTTP 状态码：$code")
                }
                val parser = Xml.newPullParser()
                parser.setInput(ByteArrayInputStream(xml), "UTF-8")
                var event = parser.eventType
                var inResponse = false
                var href: String? = null
                var isCollection = false
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                            "response" -> {
                                inResponse = true
                                href = null
                                isCollection = false
                            }
                            "href" -> if (inResponse) href = parser.nextText()
                            "collection" -> if (inResponse) isCollection = true
                        }
                        XmlPullParser.END_TAG -> if (
                            parser.name.substringAfter(':') == "response" && inResponse
                        ) {
                            val itemHref = href
                            if (!isCollection && !itemHref.isNullOrBlank()) {
                                val rawName = Uri.parse(itemHref).lastPathSegment
                                    ?: itemHref.substringAfterLast('/').trim()
                                val name = Uri.decode(rawName)
                                val match = Regex(
                                    "^SYNCLOG_([a-f0-9]{32})_([0-9]+)_([0-9]+)\\.json$"
                                ).matchEntire(name)
                                if (match != null) {
                                    result += SyncBatchFile(
                                        name = name,
                                        href = itemHref,
                                        deviceId = match.groupValues[1],
                                        firstOperationId = match.groupValues[2].toLong(),
                                        lastOperationId = match.groupValues[3].toLong()
                                    )
                                }
                            }
                            inResponse = false
                        }
                    }
                    event = parser.next()
                }
            }
        }
        return result.sortedWith(compareBy<SyncBatchFile> { it.deviceId }.thenBy { it.firstOperationId })
    }

    /** Downloads and validates one immutable operation batch before it is applied locally. */
    fun downloadSyncBatch(config: Config, remoteFile: SyncBatchFile): List<IncrementalSyncJournal.Operation> {
        val remoteUrl = URL(serverUrl(config), remoteFile.href)
        var batch: JSONObject? = null
        withClient { client ->
            request(client, config, "GET", remoteUrl).use { response ->
                if (response.code != 200) {
                    throw IllegalStateException("增量同步批次下载失败，HTTP 状态码：${response.code}")
                }
                val source = response.body?.string()
                    ?: throw IllegalStateException("云端返回了空的同步批次")
                batch = JSONObject(source)
            }
        }
        val json = checkNotNull(batch)
        require(json.getInt("format_version") == 1) { "不支持的同步批次格式" }
        require(json.getString("device_id") == remoteFile.deviceId) { "同步批次设备标识不匹配" }
        val operationsJson = json.getJSONArray("operations")
        val operations = (0 until operationsJson.length()).map { index ->
            IncrementalSyncJournal.Operation.fromJson(operationsJson.getJSONObject(index))
        }
        require(operations.isNotEmpty()) { "云端同步批次没有操作记录" }
        require(operations.first().operationId == remoteFile.firstOperationId &&
            operations.last().operationId == remoteFile.lastOperationId
        ) { "同步批次序号与文件名不匹配" }
        require(operations.all { it.deviceId == remoteFile.deviceId }) { "同步批次包含其他设备的数据" }
        return operations
    }

    fun listBackupFiles(config: Config): List<RemoteFile> {
        var result: List<RemoteFile> = emptyList()
        withClient { client ->
            request(
                client, config, "PROPFIND", serverUrl(config), "1", propfindBody(true)
            ).use { response ->
                val code = response.code
                val xml = response.body?.bytes() ?: byteArrayOf()
                if (code != 207 && code != 200) {
                    throw IllegalStateException("读取 WebDAV 备份列表失败，HTTP 状态码：$code")
                }

                val files = mutableListOf<RemoteFile>()
                val parser = Xml.newPullParser()
                parser.setInput(ByteArrayInputStream(xml), "UTF-8")
                var event = parser.eventType
                var inResponse = false
                var href: String? = null
                var modified: String? = null
                var size: Long? = null
                var isCollection = false

                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                            "response" -> {
                                inResponse = true
                                href = null
                                modified = null
                                size = null
                                isCollection = false
                            }
                            "href" -> if (inResponse) href = parser.nextText()
                            "getlastmodified" -> if (inResponse) modified = parser.nextText()
                            "getcontentlength" -> if (inResponse) size = parser.nextText().toLongOrNull()
                            "collection" -> if (inResponse) isCollection = true
                        }
                        XmlPullParser.END_TAG -> if (
                            parser.name.substringAfter(':') == "response" && inResponse
                        ) {
                            val itemHref = href
                            if (!isCollection && !itemHref.isNullOrBlank()) {
                                val rawName = Uri.parse(itemHref).lastPathSegment
                                    ?: itemHref.substringAfterLast('/').trim()
                                val name = Uri.decode(rawName)
                                if (name.isNotBlank() && name.substringAfterLast('.', "").lowercase() in
                                    setOf("db", "sqlite", "backup")
                                ) {
                                    files.add(RemoteFile(name, itemHref, modified, size))
                                }
                            }
                            inResponse = false
                        }
                    }
                    event = parser.next()
                }
                // Parse each timestamp once; sorting comparators otherwise repeat
                // date parsing many times for the same remote file.
                result = files
                    .map { file -> file to BackupFileName.remoteSortTimestamp(file.name, file.modified) }
                    .sortedByDescending { it.second }
                    .map { it.first }
            }
        }
        return result
    }

    /**
     * Downloads a remote database into a private temporary file for read-only
     * sync inspection. It does not touch the user's selected backup folder or
     * replace the active database.
     */
    fun downloadToTemporaryFile(config: Config, remoteFile: RemoteFile): File {
        val tempFile = File.createTempFile("shizi-webdav-sync-", ".db", context.cacheDir)
        try {
            val remoteUrl = URL(serverUrl(config), remoteFile.href)
            withClient { client ->
                request(client, config, "GET", remoteUrl).use { response ->
                    if (response.code != 200) {
                        throw IllegalStateException("同步数据下载失败，HTTP 状态码：${response.code}")
                    }
                    val input = response.body?.byteStream()
                        ?: throw IllegalStateException("服务器返回了空数据库文件")
                    input.use { source ->
                        tempFile.outputStream().use { output -> source.copyTo(output) }
                    }
                }
            }
            if (!tempFile.isFile || tempFile.length() == 0L) {
                throw IllegalStateException("下载的数据库文件为空")
            }
            return tempFile
        } catch (error: Exception) {
            tempFile.delete()
            throw error
        }
    }

    fun download(config: Config, remoteFile: RemoteFile) {
        val folderUri = PreferenceManager.getDefaultSharedPreferences(context)
            .getString("publicBackupFolder", null)
            ?: throw IllegalStateException("请先在设置中选择本地备份文件夹")
        val folder = DocumentFile.fromTreeUri(context, Uri.parse(folderUri))
            ?: throw IllegalStateException("无法打开所选备份文件夹")

        val remoteUrl = URL(serverUrl(config), remoteFile.href)
        withClient { client ->
            request(client, config, "GET", remoteUrl).use { response ->
                if (response.code != 200) {
                    throw IllegalStateException("备份下载失败，HTTP 状态码：${response.code}")
                }

                val outputFile = folder.findFile(remoteFile.name)
                    ?: folder.createFile("application/octet-stream", remoteFile.name)
                    ?: throw IllegalStateException("无法在所选备份文件夹中创建文件")
                context.contentResolver.openOutputStream(outputFile.uri, "wt")?.use { output ->
                    response.body?.byteStream()?.use { input -> input.copyTo(output) }
                        ?: throw IllegalStateException("服务器返回了空备份文件")
                } ?: throw IllegalStateException("无法写入下载的备份文件")
            }
        }
    }
}
