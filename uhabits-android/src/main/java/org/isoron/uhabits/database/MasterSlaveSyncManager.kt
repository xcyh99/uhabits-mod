package org.isoron.uhabits.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import org.isoron.uhabits.core.DATABASE_VERSION
import org.isoron.uhabits.utils.BackupFileName
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * One-way, manually published master/slave synchronization.
 *
 * The immutable database snapshot is uploaded first. The small manifest is
 * updated last, so a failed upload never replaces the previously published
 * version. Every slave restore is staged for the next cold application start.
 */
class MasterSlaveSyncManager(private val context: Context) {

    data class Manifest(
        val masterDeviceId: String,
        val generation: Long,
        val revision: Long,
        val snapshotName: String,
        val updatedAt: Long
    ) {
        fun toJson(): String = JSONObject()
            .put("format", FORMAT_VERSION)
            .put("master_device_id", masterDeviceId)
            .put("generation", generation)
            .put("revision", revision)
            .put("snapshot_name", snapshotName)
            .put("updated_at", updatedAt)
            .toString()

        companion object {
            fun fromJson(value: String): Manifest {
                val json = JSONObject(value)
                require(json.getInt("format") == FORMAT_VERSION) {
                    "服务器主副机索引版本不兼容"
                }
                val name = json.getString("snapshot_name")
                require(name.matches(Regex("SHIZI_MS_[A-Za-z0-9_-]+_G[0-9]+_R[0-9]+_[0-9_]+\\.db"))) {
                    "服务器主机快照名称无效"
                }
                return Manifest(
                    masterDeviceId = json.getString("master_device_id"),
                    generation = json.getLong("generation"),
                    revision = json.getLong("revision"),
                    snapshotName = name,
                    updatedAt = json.getLong("updated_at")
                )
            }
        }
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val webDav = WebDavSync(context)

    fun deviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun isMasterCached(): Boolean = prefs.getBoolean(KEY_IS_MASTER, false)

    fun readManifest(config: WebDavSync.Config): Manifest? {
        val raw = webDav.downloadTextFile(config, MANIFEST_FILE)
        if (raw.isNullOrBlank()) {
            prefs.edit().putBoolean(KEY_IS_MASTER, false).apply()
            return null
        }
        val manifest = Manifest.fromJson(raw)
        cacheRole(manifest)
        return manifest
    }

    fun becomeMaster(config: WebDavSync.Config): Manifest {
        val current = readManifest(config)
        require(current?.masterDeviceId != deviceId()) {
            "本设备已经是主机，请使用“发布数据”更新主机版本"
        }
        val generation = (current?.generation ?: 0L) + 1L
        val snapshot = DatabaseSyncSafetyBackup(context).create()
        val name = snapshotName(generation, 1L)
        try {
            webDav.uploadSnapshotFile(config, snapshot, name)
            val next = Manifest(deviceId(), generation, 1L, name, System.currentTimeMillis())
            webDav.uploadTextFile(config, MANIFEST_FILE, next.toJson())
            verifyPublishedManifest(config, next)
            cacheRole(next)
            markApplied(next)
            return next
        } finally {
            // Keep the private safety snapshot as a recoverable local backup.
        }
    }

    fun publish(config: WebDavSync.Config): Manifest {
        val current = readManifest(config)
            ?: throw IllegalStateException("服务器尚未设置主机，请先设为主机")
        require(current.masterDeviceId == deviceId()) {
            "本设备已不是主机，服务器上的新主机拥有数据发布权"
        }
        val snapshot = DatabaseSyncSafetyBackup(context).create()
        val nextRevision = current.revision + 1L
        val name = snapshotName(current.generation, nextRevision)
        webDav.uploadSnapshotFile(config, snapshot, name)
        val next = current.copy(
            revision = nextRevision,
            snapshotName = name,
            updatedAt = System.currentTimeMillis()
        )
        webDav.uploadTextFile(config, MANIFEST_FILE, next.toJson())
        verifyPublishedManifest(config, next)
        cacheRole(next)
        markApplied(next)
        return next
    }

    fun syncFromMaster(config: WebDavSync.Config): Manifest {
        val manifest = readManifest(config)
            ?: throw IllegalStateException("服务器还没有主机数据")
        require(manifest.masterDeviceId != deviceId()) {
            "当前设备是主机，无需从自己同步"
        }
        val remote = findSnapshot(config, manifest.snapshotName)
        val downloaded = webDav.downloadToTemporaryFile(config, remote)
        try {
            validateSnapshot(downloaded)
            // Keep an independent local copy before scheduling the replacement.
            DatabaseSyncSafetyBackup(context).create()
            FullBackupManager(context).prepareDatabaseRestore(downloaded)
            cacheRole(manifest)
            markPendingRestore(manifest)
            return manifest
        } finally {
            downloaded.delete()
        }
    }

    fun listHistory(config: WebDavSync.Config): List<WebDavSync.RemoteFile> =
        webDav.listBackupFiles(config)
            .filter { it.name.startsWith(SNAPSHOT_PREFIX) }
            .take(MAX_HISTORY_ITEMS)

    fun restoreHistory(config: WebDavSync.Config, selected: WebDavSync.RemoteFile): Manifest {
        val current = readManifest(config)
            ?: throw IllegalStateException("服务器尚未设置主机")
        require(current.masterDeviceId == deviceId()) {
            "只有当前主机可以把历史版本恢复为新的主机版本"
        }
        require(selected.name.startsWith(SNAPSHOT_PREFIX)) {
            "所选文件不是主副机历史快照"
        }
        val downloaded = webDav.downloadToTemporaryFile(config, selected)
        try {
            validateSnapshot(downloaded)
            val nextRevision = current.revision + 1L
            val newName = snapshotName(current.generation, nextRevision)
            webDav.uploadSnapshotFile(config, downloaded, newName)
            val restored = current.copy(
                revision = nextRevision,
                snapshotName = newName,
                updatedAt = System.currentTimeMillis()
            )
            webDav.uploadTextFile(config, MANIFEST_FILE, restored.toJson())
            try {
                DatabaseSyncSafetyBackup(context).create()
                FullBackupManager(context).prepareDatabaseRestore(downloaded)
                verifyPublishedManifest(config, restored)
                cacheRole(restored)
                markPendingRestore(restored)
                return restored
            } catch (error: Exception) {
                // Roll the cloud pointer back if local restore staging fails.
                runCatching { webDav.uploadTextFile(config, MANIFEST_FILE, current.toJson()) }
                throw error
            }
        } finally {
            downloaded.delete()
        }
    }

    private fun findSnapshot(
        config: WebDavSync.Config,
        name: String
    ): WebDavSync.RemoteFile =
        listHistory(config).firstOrNull { it.name == name }
            ?: throw IOException("服务器找不到主机当前版本的数据库快照")

    private fun verifyPublishedManifest(config: WebDavSync.Config, expected: Manifest) {
        val actual = readManifest(config)
            ?: throw IOException("主机索引发布后无法读取")
        if (actual != expected) {
            throw IOException("服务器主机索引与刚发布的版本不一致，请检查网络后再操作")
        }
    }

    fun needsSync(manifest: Manifest): Boolean {
        if (manifest.masterDeviceId == deviceId()) return false
        val appliedGeneration = prefs.getLong(KEY_APPLIED_GENERATION, 0L)
        val appliedRevision = prefs.getLong(KEY_APPLIED_REVISION, 0L)
        return manifest.generation > appliedGeneration ||
            (manifest.generation == appliedGeneration && manifest.revision > appliedRevision)
    }

    /** Called by HabitsApplication only after the staged database was applied successfully. */
    fun markPendingRestoreApplied() {
        val generation = prefs.getLong(KEY_PENDING_GENERATION, -1L)
        val revision = prefs.getLong(KEY_PENDING_REVISION, -1L)
        if (generation < 0L || revision < 0L) return
        prefs.edit()
            .putLong(KEY_APPLIED_GENERATION, generation)
            .putLong(KEY_APPLIED_REVISION, revision)
            .remove(KEY_PENDING_GENERATION)
            .remove(KEY_PENDING_REVISION)
            .apply()
    }

    private fun markApplied(manifest: Manifest) {
        prefs.edit()
            .putLong(KEY_APPLIED_GENERATION, manifest.generation)
            .putLong(KEY_APPLIED_REVISION, manifest.revision)
            .apply()
    }

    private fun markPendingRestore(manifest: Manifest) {
        prefs.edit()
            .putLong(KEY_PENDING_GENERATION, manifest.generation)
            .putLong(KEY_PENDING_REVISION, manifest.revision)
            .apply()
    }

    private fun cacheRole(manifest: Manifest) {
        prefs.edit()
            .putBoolean(KEY_IS_MASTER, manifest.masterDeviceId == deviceId())
            .putLong(KEY_GENERATION, manifest.generation)
            .putLong(KEY_REVISION, manifest.revision)
            .apply()
    }

    private fun snapshotName(generation: Long, revision: Long): String =
        "${SNAPSHOT_PREFIX}${deviceId()}_G${generation}_R${revision}_${BackupFileName.timestamp()}.db"

    private fun validateSnapshot(file: File) {
        if (!file.isFile || file.length() <= 0L) throw IOException("下载的主机数据库为空")
        SQLiteDatabase.openDatabase(
            file.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            if (db.version > DATABASE_VERSION) {
                throw IOException("主机数据库版本高于当前 APP，不能安全同步")
            }
            val integrity = db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else ""
            }
            if (!integrity.equals("ok", ignoreCase = true)) {
                throw IOException("主机数据库完整性检查失败：$integrity")
            }
        }
    }

    companion object {
        const val PREFS_NAME = "master_slave_sync"
        const val KEY_IS_MASTER = "is_master"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_GENERATION = "generation"
        private const val KEY_REVISION = "revision"
        private const val KEY_APPLIED_GENERATION = "applied_generation"
        private const val KEY_APPLIED_REVISION = "applied_revision"
        private const val KEY_PENDING_GENERATION = "pending_generation"
        private const val KEY_PENDING_REVISION = "pending_revision"
        private const val MANIFEST_FILE = "SHIZI_MASTER_SLAVE_MANIFEST.json"
        private const val SNAPSHOT_PREFIX = "SHIZI_MS_"
        private const val FORMAT_VERSION = 1
        private const val MAX_HISTORY_ITEMS = 30
    }
}
