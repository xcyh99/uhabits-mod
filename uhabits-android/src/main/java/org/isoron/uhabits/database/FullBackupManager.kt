package org.isoron.uhabits.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.preference.PreferenceManager
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.runBlocking
import org.isoron.platform.io.migrateTo
import org.isoron.platform.io.setVersion
import org.isoron.platform.utils.StringUtils.Companion.joinLongs
import org.isoron.platform.utils.StringUtils.Companion.splitLongs
import org.json.JSONArray
import org.json.JSONObject
import org.isoron.uhabits.BuildConfig
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.utils.BackupFileName
import org.isoron.uhabits.utils.DatabaseUtils
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Creates and inspects the versioned, portable full-app backup container.
 *
 * The ZIP container is intentionally independent from the legacy database export
 * and from WebDAV's database synchronization format.
 */
class FullBackupManager(private val context: Context) {

    data class BackupInfo(
        val createdAt: String,
        val appVersion: String,
        val databaseVersion: Int,
        val entries: Set<String>
    )

    fun suggestedFileName(): String =
        "Shizi_Full_Backup_${BackupFileName.timestamp()}.uhabitsbackup"

    @Throws(IOException::class)
    fun createBackup(destination: Uri) {
        val output = context.contentResolver.openOutputStream(destination, "wt")
            ?: throw IOException("无法打开备份目标文件")
        output.use { writeBackup(it) }
    }

    @Throws(IOException::class)
    fun createBackup(destination: File) {
        FileOutputStream(destination).use { writeBackup(it) }
    }

    private fun writeBackup(destination: java.io.OutputStream) {
        val databaseFile = DatabaseUtils.getDatabaseFile(context)
        require(databaseFile.isFile && databaseFile.length() > 0L) {
            "主数据库不存在或为空"
        }

        val tempDir = File.createTempFile("full-backup-staging-", "", context.cacheDir).apply {
            if (!delete() || !mkdirs()) throw IOException("无法创建完整备份临时目录")
        }
        try {
        val stagedDatabase = File(tempDir, "uhabits.db")
        copyConsistentDatabaseSnapshot(databaseFile, stagedDatabase)
        if (stagedDatabase.length() == 0L) throw IOException("主数据库备份为空")

        val payloads = linkedMapOf<String, File>()
        payloads["database/uhabits.db"] = stagedDatabase

        val registeredModules = FullBackupModuleRegistry.create()
        registeredModules.forEach { module ->
            module.export(context, tempDir)
            module.entries.forEach { entry ->
                val payload = File(tempDir, entry)
                if (!payload.isFile) throw IOException("备份模块 ${module.id} 未生成文件：$entry")
                if (payloads.put(entry, payload) != null) {
                    throw IOException("多个备份模块使用了相同文件路径：$entry")
                }
            }
            // Do not produce an archive that contains a structurally invalid
            // module payload; validate the exported data before checksumming it.
            module.validate(module.entries.associateWith { File(tempDir, it).readBytes() })
        }

        val checksums = JSONObject()
        payloads.forEach { (name, file) -> checksums.put(name, sha256(file)) }
        val checksumsFile = writeTextFile(tempDir, "checksums.json", checksums.toString(2))

        val dbVersion = readDatabaseVersion(stagedDatabase)
        val manifest = JSONObject()
            .put("format", FORMAT_NAME)
            .put("format_version", FORMAT_VERSION)
            .put("created_at", System.currentTimeMillis())
            .put("app_version", BuildConfig.VERSION_NAME)
            .put("database_version", dbVersion)
            .put("android_sdk", Build.VERSION.SDK_INT)
            .put("device", Build.MANUFACTURER + " " + Build.MODEL)
            .put("modules", JSONArray(listOf("habits_database") + registeredModules.map { it.id }))
            // Version 2 records the expanded module registry. Version-1 marked
            // archives remain restorable when they omit modules introduced later.
            .put("module_manifest_version", 2)
            .put("backup_scope", "portable_app_data")
            .put("excluded_data", JSONArray(listOf(
                "photos_and_other_media_files",
                "image_thumbnails",
                "weather_forecast_cache",
                "temporary_files_and_logs",
                "device_local_permissions_and_secrets"
            )))
            .put("payload_count", payloads.size)
            .put("checksums_sha256", sha256(checksumsFile))

        ZipOutputStream(BufferedOutputStream(destination)).use { zip ->
            payloads.forEach { (name, file) -> addFile(zip, name, file) }
            addFile(zip, "checksums.json", checksumsFile)
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        } finally {
            // Clean up even when ZIP creation or the destination stream fails.
            tempDir.deleteRecursively()
        }
    }

    /**
     * Validates archive structure and every payload digest without modifying app data.
     * Restore orchestration deliberately remains separate from inspection.
     */
    @Throws(IOException::class)
    fun inspectBackup(source: Uri): BackupInfo {
        val input = context.contentResolver.openInputStream(source)
            ?: throw IOException("无法读取所选备份文件")
        val files = linkedMapOf<String, ByteArray>()
        var totalBytes = 0L
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name
                    requireSafeEntryName(name)
                    if (name in files) throw IOException("备份包包含重复文件：$name")
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var entryBytes = 0L
                    while (true) {
                        val count = zip.read(buffer)
                        if (count < 0) break
                        entryBytes += count
                        totalBytes += count
                        if (entryBytes > MAX_ENTRY_BYTES) throw IOException("备份文件过大：$name")
                        if (totalBytes > MAX_TOTAL_BYTES) throw IOException("备份包总大小超过允许范围")
                        output.write(buffer, 0, count)
                    }
                    files[name] = output.toByteArray()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val manifestBytes = files["manifest.json"] ?: throw IOException("缺少备份说明文件")
        val checksumsBytes = files["checksums.json"] ?: throw IOException("缺少完整性校验文件")
        val manifest = JSONObject(String(manifestBytes, Charsets.UTF_8))
        if (manifest.optString("format") != FORMAT_NAME) throw IOException("这不是十字习惯完整备份")
        if (manifest.optInt("format_version", -1) != FORMAT_VERSION) {
            throw IOException("暂不支持此完整备份格式版本")
        }
        if (sha256(checksumsBytes) != manifest.optString("checksums_sha256")) {
            throw IOException("备份校验清单已损坏")
        }
        val checksums = JSONObject(String(checksumsBytes, Charsets.UTF_8))
        val expectedNames = checksums.keys().asSequence().toSet()
        val payloadNames = files.keys - setOf("manifest.json", "checksums.json")
        if (payloadNames != expectedNames) {
            throw IOException("备份文件与完整性校验清单不一致")
        }
        if (manifest.optInt("payload_count", -1) != expectedNames.size) {
            throw IOException("备份说明中的数据文件数量不一致")
        }
        val registeredModules = FullBackupModuleRegistry.create()
        val supportedModuleIds = setOf("habits_database") + registeredModules.map { it.id }
        val supportedPayloads = setOf("database/uhabits.db") + FullBackupModuleRegistry.allEntries
        val unsupportedPayloads = payloadNames - supportedPayloads
        if (unsupportedPayloads.isNotEmpty()) {
            throw IOException("当前版本不支持备份数据项：${unsupportedPayloads.first()}")
        }
        val declaredModules = manifest.optJSONArray("modules")
            ?: throw IOException("备份说明中缺少模块清单")
        val declaredModuleIds = (0 until declaredModules.length())
            .map { declaredModules.optString(it) }
        if (declaredModuleIds.size != declaredModuleIds.toSet().size) {
            throw IOException("备份说明包含重复模块")
        }
        declaredModuleIds.forEach { moduleId ->
            if (moduleId !in supportedModuleIds) {
                throw IOException("当前版本不支持备份模块：$moduleId")
            }
        }
        val presentModuleIds = setOf("habits_database") + registeredModules.filter { module ->
            module.entries.all { it in payloadNames }
        }.map { it.id }
        if (declaredModuleIds.toSet() != presentModuleIds) {
            throw IOException("备份说明中的模块清单与实际数据不一致")
        }
        // New archives promise a complete portable-data snapshot. Enforce every
        // currently registered module for these archives, while retaining the
        // old optional-module behavior for archives created before this marker.
        val moduleManifestVersion = manifest.optInt("module_manifest_version", 0)
        if (moduleManifestVersion >= 1) {
            if (manifest.optString("backup_scope") != "portable_app_data") {
                throw IOException("备份范围标记无效")
            }
            // Version 1 archives were complete for the registry that existed
            // when they were created. Permit newly introduced optional modules
            // to be absent, while still checking their declared/present modules
            // exactly above. Version 2 archives must contain today's full set.
            if (moduleManifestVersion >= 2 &&
                (declaredModuleIds.toSet() != supportedModuleIds ||
                    !payloadNames.containsAll(supportedPayloads))
            ) {
                throw IOException("完整备份缺少当前版本要求的数据模块")
            }
        }
        if (!expectedNames.containsAll(REQUIRED_ENTRIES)) {
            throw IOException("备份包缺少必要的数据模块或校验记录")
        }
        expectedNames.forEach { name ->
            val bytes = files[name] ?: throw IOException("备份缺少文件：$name")
            if (sha256(bytes) != checksums.getString(name)) {
                throw IOException("文件校验失败：$name")
            }
        }
        if (!files.keys.containsAll(REQUIRED_ENTRIES)) {
            throw IOException("备份中缺少主数据库、时间记录或设置数据")
        }
        FullBackupModuleRegistry.create().forEach { module ->
            val presentEntries = module.entries.filter { it in files }
            if (presentEntries.isNotEmpty()) {
                if (!presentEntries.containsAll(module.entries)) {
                    throw IOException("备份模块 ${module.id} 的数据不完整")
                }
                module.validate(presentEntries.associateWith { files.getValue(it) })
            }
        }
        return BackupInfo(
            createdAt = manifest.optString("created_at"),
            appVersion = manifest.optString("app_version"),
            databaseVersion = manifest.optInt("database_version", -1),
            entries = files.keys
        )
    }

    /**
     * Validates the selected archive and stages it for application on the next
     * cold application start. The live database is never replaced while its
     * SQLite connections are open.
     */
    @Throws(IOException::class)
    fun prepareRestore(source: Uri): BackupInfo {
        val info = inspectBackup(source)
        if (info.databaseVersion > DATABASE_VERSION) {
            throw IOException("此备份来自更新版本的数据库，当前版本无法安全恢复")
        }

        val input = context.contentResolver.openInputStream(source)
            ?: throw IOException("无法读取所选备份文件")
        val staging = File(context.filesDir, PENDING_RESTORE_DIR + ".tmp")
        staging.deleteRecursively()
        if (!staging.mkdirs()) throw IOException("无法创建恢复暂存目录")

        try {
            val restorableEntries = setOf("database/uhabits.db") + FullBackupModuleRegistry.allEntries
            var totalBytes = 0L
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name in restorableEntries) {
                        requireSafeEntryName(entry.name)
                        val target = File(staging, entry.name)
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                totalBytes += count
                                if (totalBytes > MAX_TOTAL_BYTES) throw IOException("备份包解压后超过允许大小")
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }

            val database = File(staging, "database/uhabits.db")
            if (!database.isFile || database.length() == 0L) throw IOException("备份中没有有效主数据库")
            validateDatabaseFile(database)
            FullBackupModuleRegistry.create().forEach { module ->
                val presentEntries = module.entries.filter { File(staging, it).isFile }
                if (presentEntries.isNotEmpty()) {
                    if (!presentEntries.containsAll(module.entries)) {
                        throw IOException("备份模块 ${module.id} 的数据不完整")
                    }
                    module.validate(presentEntries.associateWith { File(staging, it).readBytes() })
                }
            }
            if (readDatabaseVersion(database) != info.databaseVersion) {
                throw IOException("备份说明中的数据库版本与实际数据库不一致")
            }

            val pending = File(context.filesDir, PENDING_RESTORE_DIR)
            pending.deleteRecursively()
            if (!staging.renameTo(pending)) throw IOException("无法保存待恢复数据")
            return info
        } catch (error: Exception) {
            staging.deleteRecursively()
            if (error is IOException) throw error
            throw IOException(error.message ?: "备份恢复准备失败", error)
        }
    }

    /**
     * Called by HabitsApplication after opening the live SQLite database. A pre-restore safety
     * copy is retained so a failed restore can be rolled back.
     */
    fun hasPendingRestore(): Boolean =
        File(context.filesDir, PENDING_RESTORE_DIR).isDirectory

    @Throws(IOException::class)
    fun applyPendingRestoreIfPresent(database: SQLiteDatabase): Boolean {
        val pending = File(context.filesDir, PENDING_RESTORE_DIR)
        if (!pending.isDirectory) return false

        val databaseFile = DatabaseUtils.getDatabaseFile(context)
        databaseFile.parentFile?.mkdirs()
        if (!databaseFile.isFile || databaseFile.length() == 0L) {
            throw IOException("当前数据库不存在或为空，无法建立恢复前安全副本")
        }
        if (database.inTransaction()) {
            throw IOException("当前数据库正在执行事务，暂时无法安全恢复完整备份")
        }

        val safetyDir = File(
            context.filesDir,
            "restore-safety/${BackupFileName.timestamp()}"
        )
        if (!safetyDir.mkdirs() && !safetyDir.isDirectory) {
            throw IOException("无法创建恢复前安全备份目录，已取消恢复")
        }
        val safetyDatabase = File(safetyDir, "uhabits.db")
        copyConsistentDatabaseSnapshot(databaseFile, safetyDatabase)

        val registeredModules = FullBackupModuleRegistry.create()
        val modulesToRestore = registeredModules.filter { module ->
            module.entries.any { File(pending, it).isFile }
        }
        val safetyModuleRoot = File(safetyDir, "modules")
        modulesToRestore.forEach { module -> module.snapshot(context, safetyModuleRoot) }

        try {
            val stagedDatabase = File(pending, "database/uhabits.db")
            validateDatabaseFile(stagedDatabase)
            migrateStagedDatabase(stagedDatabase, database)
            validateDatabaseFile(stagedDatabase)
            if (readDatabaseVersion(stagedDatabase) != database.version) {
                throw IOException("完整备份数据库迁移后仍未与当前数据库版本一致")
            }

            // Keep the live SQLite connection open: merge backup rows first,
            // then prune every row that the complete backup does not contain.
            FullBackupDatabaseMerger().apply(database, stagedDatabase)

            modulesToRestore.forEach { module -> module.restore(context, pending) }
            pruneStaleWidgetHabitLinks(database)
            pending.deleteRecursively()
            return true
        } catch (error: Exception) {
            val rollbackErrors = mutableListOf<String>()
            runCatching { FullBackupDatabaseMerger().apply(database, safetyDatabase) }
                .onFailure { rollbackErrors.add("数据库回滚失败：${it.message}") }
            modulesToRestore.forEach { module ->
                runCatching { module.rollback(context, safetyModuleRoot) }
                    .onFailure { rollbackErrors.add("${module.id} 回滚失败：${it.message}") }
            }
            File(context.filesDir, "full-backup-restore-failed.txt")
                .writeText(error.message ?: "未知恢复错误")
            val rollbackMessage = if (rollbackErrors.isEmpty()) {
                "；已回滚到恢复前数据"
            } else {
                "；回滚存在问题：${rollbackErrors.joinToString("；")}"
            }
            // Keep the staged archive so the user can retry; the live database
            // connection remains valid even when restore or rollback fails.
            throw IOException(
                (error.message ?: "完整备份恢复失败") + rollbackMessage,
                error
            )
        }
    }

    /**
     * Widget IDs are device-local and intentionally excluded from portable backups.
     * Keep links whose habits survived by UUID, and remove links to habits that
     * the authoritative backup deleted so widgets cannot retain dangling IDs.
     */
    private fun pruneStaleWidgetHabitLinks(database: SQLiteDatabase) {
        val validHabitIds = database.rawQuery("SELECT id FROM Habits", null).use { cursor ->
            buildSet { while (cursor.moveToNext()) add(cursor.getLong(0)) }
        }
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val widgetHabitKey = Regex("^widget-[0-9]{6}-habit$")
        val editor = preferences.edit()
        var changed = false
        preferences.all.forEach { (key, rawValue) ->
            if (!widgetHabitKey.matches(key)) return@forEach
            val ids = when (rawValue) {
                is String -> runCatching { splitLongs(rawValue) }.getOrDefault(longArrayOf())
                is Long -> longArrayOf(rawValue)
                is Int -> longArrayOf(rawValue.toLong())
                else -> return@forEach
            }
            val retained = ids.filter { it in validHabitIds }.distinct().toLongArray()
            if (rawValue !is String || !ids.contentEquals(retained)) {
                if (retained.isEmpty()) editor.remove(key)
                else editor.putString(key, joinLongs(retained))
                changed = true
            }
        }
        if (changed && !editor.commit()) {
            throw IOException("清理失效桌面组件习惯关联失败")
        }
    }
    private fun migrateStagedDatabase(file: File, liveDatabase: SQLiteDatabase) {
        val db = SQLiteDatabase.openDatabase(
            file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE
        )
        try {
            db.disableWriteAheadLogging()
            if (db.version < 8) throw IOException("完整备份数据库版本过旧，无法安全迁移")
            val wrapped = AndroidDatabase(db)
            // Match HabitsDatabaseOpener exactly before applying migrations.
            wrapped.setVersion(db.version)
            runBlocking {
                wrapped.migrateTo(DATABASE_VERSION) { version ->
                    val filename = "%02d.sql".format(version)
                    context.assets.open("migrations/$filename").bufferedReader().use { it.readText() }
                }
            }
            FullBackupHabitIdRemapper().remap(liveDatabase, db)
        } finally {
            db.close()
        }
        File(file.absolutePath + "-wal").delete()
        File(file.absolutePath + "-shm").delete()
    }

    private fun validateDatabaseFile(file: File) {
        val db = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            if (db.version > DATABASE_VERSION) {
                throw IOException("备份数据库版本高于当前 App 支持的版本")
            }
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getString(0) != "ok") {
                    throw IOException("备份数据库完整性检查未通过")
                }
            }
        } finally {
            db.close()
        }
    }

    private fun copyConsistentDatabaseSnapshot(source: File, destination: File) {
        val db = SQLiteDatabase.openDatabase(
            source.absolutePath,
            null,
            SQLiteDatabase.OPEN_READWRITE
        )
        try {
            db.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { cursor ->
                if (cursor.moveToFirst() && cursor.getInt(0) != 0) {
                    throw IOException("主数据库正在写入，暂时无法生成一致的备份")
                }
            }

            // A write reservation prevents another connection from changing
            // the main database or WAL while both files are copied.
            db.beginTransactionNonExclusive()
            try {
                source.copyTo(destination, overwrite = true)
                val sourceWal = File(source.absolutePath + "-wal")
                val destinationWal = File(destination.absolutePath + "-wal")
                if (sourceWal.isFile && sourceWal.length() > 0L) {
                    sourceWal.copyTo(destinationWal, overwrite = true)
                } else {
                    destinationWal.delete()
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } finally {
            db.close()
        }

        // Replay any frames copied from WAL into the staged database, leaving
        // a single self-contained SQLite file in the archive.
        val staged = SQLiteDatabase.openDatabase(
            destination.absolutePath,
            null,
            SQLiteDatabase.OPEN_READWRITE
        )
        try {
            staged.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
                if (cursor.moveToFirst() && cursor.getInt(0) != 0) {
                    throw IOException("备份暂存数据库的 WAL 无法完成检查点")
                }
            }
            staged.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (!cursor.moveToFirst() || cursor.getString(0) != "ok") {
                    throw IOException("备份数据库完整性检查未通过")
                }
            }
        } finally {
            staged.close()
        }
        File(destination.absolutePath + "-wal").delete()
        File(destination.absolutePath + "-shm").delete()
    }

    private fun readDatabaseVersion(file: File): Int {
        val db = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        return try {
            db.version
        } finally {
            db.close()
        }
    }

    private fun writeTextFile(dir: File, name: String, content: String): File =
        File(dir, name).apply {
            parentFile?.mkdirs()
            writeText(content, Charsets.UTF_8)
        }

    private fun addFile(zip: ZipOutputStream, name: String, file: File) {
        zip.putNextEntry(ZipEntry(name))
        FileInputStream(file).use { it.copyTo(zip) }
        zip.closeEntry()
    }

    private fun sha256(file: File): String = FileInputStream(file).use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun requireSafeEntryName(name: String) {
        if (name.startsWith("/") || name.contains("\\") || name.split('/').any { it == ".." || it.isBlank() }) {
            throw IOException("备份包包含不安全的文件路径")
        }
    }

    private companion object {
        const val FORMAT_NAME = "SHIZI_FULL_BACKUP"
        const val FORMAT_VERSION = 1
        const val MAX_ENTRY_BYTES = 128 * 1024 * 1024
        const val MAX_TOTAL_BYTES = 256L * 1024 * 1024
        const val PENDING_RESTORE_DIR = "full-backup-pending"
        val REQUIRED_ENTRIES = setOf("database/uhabits.db") + FullBackupModuleRegistry.requiredEntries
    }
}
