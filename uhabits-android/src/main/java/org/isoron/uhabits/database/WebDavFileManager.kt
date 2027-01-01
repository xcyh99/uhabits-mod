package org.isoron.uhabits.database

import android.net.Uri
import android.util.Xml
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * WebDAV file operations for the user-visible remote file manager.
 * All paths remain below the configured WebDAV URL and all mutations are explicit.
 */
class WebDavFileManager(private val config: WebDavSync.Config) {
    data class Entry(
        val name: String,
        val href: String,
        val isDirectory: Boolean,
        val size: Long?,
        val modified: String?
    )

    private val baseUrl = URL(config.server.trimEnd('/') + "/").also {
        require(it.protocol == "https") { "WebDAV 仅允许使用 HTTPS" }
    }
    private val client = webDavSharedClient

    private fun safeUrl(href: String): URL {
        val url = URL(baseUrl, href)
        require(url.protocol == "https" &&
            url.host.equals(baseUrl.host, ignoreCase = true) &&
            url.port == baseUrl.port &&
            url.path.startsWith(baseUrl.path)
        ) { "服务器返回了不安全或越界的文件地址" }
        return url
    }

    private fun execute(
        method: String,
        url: URL,
        depth: String? = null,
        body: RequestBody? = null,
        extraHeaders: Map<String, String> = emptyMap()
    ): okhttp3.Response {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", Credentials.basic(config.username, config.password, Charsets.UTF_8))
        if (depth != null) builder.header("Depth", depth)
        extraHeaders.forEach { (key, value) -> builder.header(key, value) }
        return client.newCall(builder.method(method, body).build()).execute()
    }

    private fun propfindBody() =
        """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getlastmodified/><d:getcontentlength/></d:prop></d:propfind>"""
            .toRequestBody("application/xml; charset=utf-8".toMediaType())

    fun list(directoryHref: String): List<Entry> {
        val directoryUrl = safeUrl(directoryHref)
        val entries = mutableListOf<Entry>()
        execute("PROPFIND", directoryUrl, "1", propfindBody()).use { response ->
            if (response.code != 207 && response.code != 200) {
                throw IllegalStateException("读取目录失败，HTTP：${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("服务器返回了空目录")
            val parser = Xml.newPullParser()
            parser.setInput(body.charStream())
            var event = parser.eventType
            var inResponse = false
            var href: String? = null
            var size: Long? = null
            var modified: String? = null
            var collection = false
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name.substringAfter(':')) {
                        "response" -> {
                            inResponse = true
                            href = null
                            size = null
                            modified = null
                            collection = false
                        }
                        "href" -> if (inResponse) href = parser.nextText()
                        "getcontentlength" -> if (inResponse) size = parser.nextText().toLongOrNull()
                        "getlastmodified" -> if (inResponse) modified = parser.nextText()
                        "collection" -> if (inResponse) collection = true
                    }
                    XmlPullParser.END_TAG -> if (parser.name.substringAfter(':') == "response" && inResponse) {
                        val itemHref = href
                        if (!itemHref.isNullOrBlank()) {
                            val itemUrl = safeUrl(itemHref)
                            if (itemUrl.path.trimEnd('/') != directoryUrl.path.trimEnd('/')) {
                                val rawName = itemUrl.path.trimEnd('/').substringAfterLast('/')
                                val name = Uri.decode(rawName)
                                if (name.isNotBlank() && name != "." && name != "..") {
                                    entries.add(Entry(name, itemHref, collection, size, modified))
                                }
                            }
                        }
                        inResponse = false
                    }
                }
                event = parser.next()
            }
        }
        // Sort by the actual instant represented by the server's HTTP-date.
        // Unparseable or missing timestamps remain at the bottom.
        return entries.sortedWith(
            compareByDescending<Entry> { modifiedTimestamp(it.modified) ?: Long.MIN_VALUE }
                .thenByDescending { it.isDirectory }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    /**
     * Formats the server's HTTP-date in the device's current local time zone.
     * The source date includes its own zone (normally GMT), so parsing preserves
     * the instant and formatting converts it for display.
     */
    fun formatModifiedTime(value: String?): String? {
        val timestamp = modifiedTimestamp(value) ?: return null
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            .format(Date(timestamp))
    }

    private fun modifiedTimestamp(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEEE, dd-MMM-yy HH:mm:ss zzz",
            "EEE MMM d HH:mm:ss yyyy"
        )
        for (pattern in formats) {
            val formatter = SimpleDateFormat(pattern, Locale.US).apply {
                isLenient = false
                timeZone = TimeZone.getTimeZone("GMT")
            }
            val position = ParsePosition(0)
            val parsed = formatter.parse(value.trim(), position)
            if (parsed != null && position.index == value.trim().length) return parsed.time
        }
        return null
    }

    fun createDirectory(parentHref: String, name: String) {
        val clean = validateName(name)
        val target = childUrl(parentHref, clean, true)
        execute("MKCOL", target).use { response ->
            if (response.code != 201 && response.code != 200 && response.code != 204) {
                throw IllegalStateException("新建文件夹失败，HTTP：${response.code}")
            }
        }
    }

    fun rename(entry: Entry, newName: String) {
        val clean = validateName(newName)
        val oldUrl = safeUrl(entry.href)
        val oldPath = oldUrl.path.trimEnd('/')
        val parentPath = oldPath.substringBeforeLast('/', "")
        val parent = if (parentPath.endsWith("/")) parentPath else "$parentPath/"
        val destination = URL(baseUrl, parent + Uri.encode(clean) + if (entry.isDirectory) "/" else "")
        require(destination.host.equals(baseUrl.host, true) && destination.path.startsWith(baseUrl.path)) {
            "重命名目标路径无效"
        }
        execute("MOVE", oldUrl, extraHeaders = mapOf("Destination" to destination.toString(), "Overwrite" to "F")).use { response ->
            if (response.code != 201 && response.code != 204) {
                throw IllegalStateException("重命名失败，HTTP：${response.code}（同名文件可能已存在）")
            }
        }
    }

    fun delete(entry: Entry) {
        val target = safeUrl(entry.href)
        if (entry.isDirectory) {
            // WebDAV servers differ on recursive collection DELETE. Explicitly
            // remove descendants deepest-first, and stop immediately on failure.
            val children = list(entry.href)
            children.filter { it.isDirectory }.forEach { delete(it) }
            children.filterNot { it.isDirectory }.forEach { delete(it) }
        }
        execute("DELETE", target).use { response ->
            if (response.code != 200 && response.code != 202 && response.code != 204) {
                throw IllegalStateException("删除失败，HTTP：${response.code}")
            }
        }
    }

    fun upload(parentHref: String, name: String, input: InputStream): String {
        val clean = validateName(name)
        val existing = list(parentHref).map { it.name }.toHashSet()
        val unique = uniqueName(clean) { it in existing }
        val target = childUrl(parentHref, unique, false)
        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun writeTo(sink: okio.BufferedSink) {
                input.use { source ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        sink.write(buffer, 0, count)
                    }
                }
            }
        }
        execute("PUT", target, body = body).use { response ->
            if (!response.isSuccessful) throw IllegalStateException("上传失败，HTTP：${response.code}")
        }
        return unique
    }

    fun download(entry: Entry, output: OutputStream) {
        require(!entry.isDirectory) { "不能下载文件夹" }
        execute("GET", safeUrl(entry.href)).use { response ->
            if (response.code != 200) throw IllegalStateException("下载失败，HTTP：${response.code}")
            val source = response.body?.byteStream() ?: throw IllegalStateException("服务器返回了空文件")
            source.use { it.copyTo(output) }
            output.flush()
        }
    }

    fun displayPath(href: String): String {
        val path = safeUrl(href).path.removePrefix(baseUrl.path).trim('/')
        return if (path.isBlank()) "/" else "/" + path.split('/').joinToString("/") { Uri.decode(it) }
    }

    fun parentHref(href: String): String {
        val url = safeUrl(href)
        val basePath = baseUrl.path.trimEnd('/')
        val path = url.path.trimEnd('/')
        if (path == basePath || path == basePath + "/") return baseUrl.toString()
        val parent = path.substringBeforeLast('/', "")
        return URL(baseUrl, parent.removePrefix(basePath).trim('/') .let { if (it.isEmpty()) "" else Uri.encode(it) + "/" }).toString()
    }

    fun rootHref(): String = baseUrl.toString()

    private fun childUrl(parentHref: String, name: String, directory: Boolean): URL {
        val parent = safeUrl(parentHref)
        val base = parent.toString().let { if (it.endsWith("/")) it else "$it/" }
        return URL(parent, Uri.encode(name) + if (directory) "/" else "")
    }

    private fun validateName(value: String): String {
        val name = value.trim()
        require(name.isNotEmpty() && name != "." && name != ".." &&
            !name.contains('/') && !name.contains('\\') && !name.any { it.code < 32 }
        ) { "名称不能为空，也不能包含路径分隔符" }
        return name
    }

    private fun uniqueName(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (index < 10000) {
            val candidate = "${stem}_${index.toString().padStart(2, '0')}$ext"
            if (!exists(candidate)) return candidate
            index++
        }
        error("无法生成不重名的文件名")
    }
}
