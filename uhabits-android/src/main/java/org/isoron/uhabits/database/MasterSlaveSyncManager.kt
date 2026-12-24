package org.isoron.uhabits.database

import android.content.Context
import android.provider.Settings
import org.json.JSONObject
import org.isoron.uhabits.utils.BackupFileName
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * One-way, manually published master/slave synchronization.
 *
 * The immutable database snapshot is uploaded first. The small manifest is
 * updated last, so a failed upload never replaces the previously published
 * version. Slaves replace only habits and check-ins in a database transaction.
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
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ).orEmpty().trim()
        if (androidId.isNotBlank() && androidId != "9774d56d682e549c") {
            return "A$androidId"
        }

        // Keep the fallback identity outside Android Auto Backup so a restored
        // installation cannot accidentally impersonate the original device.
        val idFile = File(context.noBackupFilesDir, "master-slave-device-id")
        if (idFile.isFile) {
            idFile.readText().trim().takeIf { it.isNotBlank() }?.let { return it }
        }
        val created = "U${UUID.randomUUID()}"
        idFile.parentFile?.mkdirs()
        idFile.writeText(created)
        return created
    }

    fun isMasterCached(): Boolean = prefs.getBoolean(KEY_IS_MASTER, false)

    fun readManifest(config: WebDavSync.Config): Manifest? {
        val raw = webDav.downloadTextFile(config, MANIFEST_FILE)
        if (raw == null) {
            prefs.edit().putBoolean(KEY_IS_MASTER, false).apply()
            return null
        }
        require(raw.isNotBlank()) { "服务器主副机索引为空，历史快照仍保留，请勿直接重新设主机" }
        val manifest = Manifest.fromJson(raw)
        cacheRole(manifest)
        return manifest
    }

    fun becomeMaster(config: WebDavSync.Config): Manifest {
        val current = readManifest(config)
        if (current != null) findSnapshot(config, current.snapshotName)
        require(current?.masterDeviceId != deviceId()) {
            "本设备已经是主机，请使用“发布数据”更新主机版本"
        }
        val generation = (current?.generation ?: 0L) + 1L
        val snapshot = createTransferSnapshot()
        val name = snapshotName(generation, 1L)
        try {
            webDav.uploadSnapshotFile(config, snapshot, name)
            val next = Manifest(deviceId(), generation, 1L, name, System.currentTimeMillis())
            try {
                webDav.uploadTextFile(config, MANIFEST_FILE, next.toJson())
                verifyPublishedManifest(config, next)
            } catch (error: Exception) {
                if (current != null) {
                    runCatching { webDav.uploadTextFile(config, MANIFEST_FILE, current.toJson()) }
                } else {
                    runCatching { webDav.deleteRemoteFile(config, MANIFEST_FILE) }
                }
                throw error
            }
            cacheRole(next)
            markApplied(next)
            return next
        } finally {
            snapshot.delete()
        }
    }

    fun publish(config: WebDavSync.Config): Manifest {
        val current = readManifest(config)
            ?: throw IllegalStateException("服务器尚未设置主机，请先设为主机")
        require(current.masterDeviceId == deviceId()) {
            "本设备已不是主机，服务器上的新主机拥有数据发布权"
        }
        // Do not advance the cloud pointer unless the previous immutable
        // snapshot is still present and can be restored later.
        findSnapshot(config, current.snapshotName)
        val snapshot = createTransferSnapshot()
        val nextRevision = current.revision + 1L
        val name = snapshotName(current.generation, nextRevision)
        try {
            webDav.uploadSnapshotFile(config, snapshot, name)
            val next = current.copy(
                revision = nextRevision,
                snapshotName = name,
                updatedAt = System.currentTimeMillis()
            )
            try {
                webDav.uploadTextFile(config, MANIFEST_FILE, next.toJson())
                verifyPublishedManifest(config, next)
            } catch (error: Exception) {
                runCatching { webDav.uploadTextFile(config, MANIFEST_FILE, current.toJson()) }
                throw error
            }
            cacheRole(next)
            markApplied(next)
            return next
        } finally {
            snapshot.delete()
        }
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
            // Preserve the entire local database, but replace only habits and check-ins.
            DatabaseSyncSafetyBackup(context).create()
            MasterSlaveDatabaseWriter().apply(downloaded)
            cacheRole(manifest)
            markApplied(manifest)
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
            try {
                // Upload the immutable restored snapshot first, but keep the old
                // manifest authoritative until the local database replacement succeeds.
                DatabaseSyncSafetyBackup(context).create()
                MasterSlaveDatabaseWriter().apply(downloaded)
                webDav.uploadTextFile(config, MANIFEST_FILE, restored.toJson())
                verifyPublishedManifest(config, restored)
                cacheRole(restored)
                markApplied(restored)
                return restored
            } catch (error: Exception) {
                // If publishing the restored pointer failed, keep the prior cloud
                // authority. The local transaction is atomic and the safety copy remains.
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

    private fun markApplied(manifest: Manifest) {
        prefs.edit()
            .putLong(KEY_APPLIED_GENERATION, manifest.generation)
            .putLong(KEY_APPLIED_REVISION, manifest.revision)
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
        try {
            DatabaseSyncSnapshotReader().readRemote(file)
        } catch (error: Exception) {
            throw IOException(error.message ?: "主机数据快照校验失败", error)
        }
    }

    private fun createTransferSnapshot(): File {
        val safetyCopy = DatabaseSyncSafetyBackup(context).create()
        return MasterSlaveDatabaseSnapshot(context).createFrom(safetyCopy)
    }

    companion object {
        const val PREFS_NAME = "master_slave_sync"
        const val KEY_IS_MASTER = "is_master"
        private const val KEY_GENERATION = "generation"
        private const val KEY_REVISION = "revision"
        private const val KEY_APPLIED_GENERATION = "applied_generation"
        private const val KEY_APPLIED_REVISION = "applied_revision"
        private const val MANIFEST_FILE = "SHIZI_MASTER_SLAVE_MANIFEST.json"
        private const val SNAPSHOT_PREFIX = "SHIZI_MS_"
        private const val FORMAT_VERSION = 1
        private const val MAX_HISTORY_ITEMS = 30
    }
}
