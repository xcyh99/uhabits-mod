package org.isoron.uhabits.database

import android.content.Context
import android.os.Build
import androidx.preference.PreferenceManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.isoron.uhabits.core.sync.SyncConflictMode
import org.isoron.uhabits.utils.WebDavCredentialsStore
import java.util.concurrent.TimeUnit

/**
 * Multi-device, append-only incremental synchronization.
 *
 * Every device publishes only its own immutable operation batches. Other
 * devices maintain independent receive cursors and publish causal receipt
 * vectors. No device uploads or overwrites a shared database snapshot.
 */
class WebDavAutoSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return Result.success()
        val credentials = WebDavCredentialsStore(applicationContext).load()
        if (!credentials.server.startsWith("https://") ||
            credentials.username.isBlank() || credentials.password.isBlank()
        ) {
            saveStatus("请先配置 WebDAV 服务器账号和密码")
            return Result.failure()
        }

        return try {

            val config = WebDavSync.Config(
                credentials.server,
                credentials.username,
                credentials.password
            )
            val transport = WebDavSync(applicationContext)
            transport.test(config)

            val journal = IncrementalSyncJournal(applicationContext)
            val localDeviceId = journal.deviceId()
            val remoteBatches = transport.listSyncBatchFiles(config)

            // Publish this device's append-only stream. The remote high-water
            // mark makes retries safe if a PUT succeeded but its response was lost.
            val ownFiles = remoteBatches.filter { it.deviceId == localDeviceId }
            var uploadedThrough = ownFiles.maxOfOrNull { it.lastOperationId } ?: 0L
            ensureBatchCoverage(ownFiles, 0L, uploadedThrough)
            val localHighWater = journal.latestOperationId()
            require(uploadedThrough <= localHighWater) {
                "云端本设备操作序号超出本机记录，请检查设备标识是否重复"
            }
            while (true) {
                val next = journal.readOperations(uploadedThrough, BATCH_SIZE)
                if (next.isEmpty()) break
                require(next.first().operationId == uploadedThrough + 1L) {
                    "本机操作日志存在序号缺口，已暂停上传以保护数据"
                }
                transport.uploadSyncBatch(config, next)
                uploadedThrough = next.last().operationId
            }

            val peers = (remoteBatches.map { it.deviceId } +
                transport.listSyncAckDeviceIds(config))
                .filter { it != localDeviceId }
                .distinct()
                .sorted()

            val conflictMode = SyncConflictMode.fromStoredValue(
                prefs.getString(KEY_CONFLICT_MODE, SyncConflictMode.SMART_AUTO.storedValue)
            )
            var receivedCount = 0
            var safetyBackupCreated = false

            for (peerId in peers) {
                // A peer's receipt vector tells us which local edits it had
                // already observed. Later local edits may be concurrent.
                val peerAck = transport.downloadSyncAck(config, peerId)
                val acknowledgedLocal = peerAck?.received?.get(localDeviceId) ?: 0L
                require(acknowledgedLocal <= journal.latestOperationId()) {
                    "设备 $peerId 确认了本机不存在的操作序号，已暂停同步"
                }
                journal.updatePeerAcknowledgement(peerId, acknowledgedLocal)

                var cursor = journal.peerCursor(peerId)
                val allPeerBatches = remoteBatches
                    .filter { it.deviceId == peerId }
                    .sortedBy { it.firstOperationId }
                val peerHighWater = peerAck?.latestOperationId
                    ?: (allPeerBatches.maxOfOrNull { it.lastOperationId } ?: cursor)
                ensureBatchCoverage(allPeerBatches, cursor, peerHighWater)
                val batches = allPeerBatches.filter { it.lastOperationId > cursor }

                for (file in batches) {
                    val operations = transport.downloadSyncBatch(config, file)
                        .filter { it.operationId > cursor }
                    if (operations.isEmpty()) continue
                    receivedCount += operations.size
                    if (!safetyBackupCreated) {
                        DatabaseSyncSafetyBackup(applicationContext).create()
                        safetyBackupCreated = true
                    }
                    journal.applyRemoteBatch(peerId, operations, conflictMode)
                    cursor = journal.peerCursor(peerId)
                }
                require(cursor >= peerHighWater) {
                    "设备 $peerId 的操作日志不完整，等待云端补齐后重试"
                }
            }

            val conflictCount = journal.pendingConflicts().size

            // Publish receipts only after all downloaded batches were committed.
            val receipts = peers.associateWith { journal.peerCursor(it) }
            transport.uploadSyncAck(
                config = config,
                deviceId = localDeviceId,
                received = receipts,
                latestOperationId = journal.latestOperationId(),
                deviceName = listOf(Build.MANUFACTURER, Build.MODEL)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" ")
            )

            val status = when {
                conflictCount > 0 ->
                    "增量同步完成：接收操作 $receivedCount 条，另有 $conflictCount 项冲突等待处理"
                receivedCount > 0 ->
                    "增量同步完成：接收操作 $receivedCount 条"
                else -> "增量同步完成：本机操作已上传，当前没有新的远端变化"
            }
            saveStatus(status)
            Result.success()
        } catch (error: Exception) {
            saveStatus(error.message ?: "自动同步失败，将在网络恢复后重试")
            Result.retry()
        }
    }

    private fun ensureBatchCoverage(
        batches: List<WebDavSync.SyncBatchFile>,
        afterOperationId: Long,
        throughOperationId: Long
    ) {
        if (throughOperationId <= afterOperationId) return
        var expected = afterOperationId + 1L
        for (batch in batches.sortedBy { it.firstOperationId }) {
            if (batch.lastOperationId < expected) continue
            require(batch.firstOperationId <= expected) {
                "云端操作批次缺失：预期序号 $expected，实际从 ${batch.firstOperationId} 开始"
            }
            expected = maxOf(expected, batch.lastOperationId + 1L)
            if (expected > throughOperationId) return
        }
        require(expected > throughOperationId) {
            "云端操作日志不完整：缺少序号 $expected"
        }
    }

    private fun saveStatus(message: String) {
        PreferenceManager.getDefaultSharedPreferences(applicationContext).edit()
            .putString(KEY_STATUS, message)
            .putLong(KEY_STATUS_TIME, System.currentTimeMillis())
            .apply()
    }

    companion object {
        const val KEY_ENABLED = "webdav_auto_sync_enabled"
        const val KEY_STATUS = "webdav_auto_sync_status"
        const val KEY_STATUS_TIME = "webdav_auto_sync_status_time"
        const val KEY_CONFLICT_MODE = "webdav_sync_conflict_mode"
        private const val PERIODIC_NAME = "shizi_webdav_auto_sync"
        private const val IMMEDIATE_NAME = "shizi_webdav_auto_sync_now"
        private const val BATCH_SIZE = 200

        private val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        fun setEnabled(context: Context, enabled: Boolean) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
            val manager = WorkManager.getInstance(context)
            if (!enabled) {
                manager.cancelUniqueWork(IMMEDIATE_NAME)
                manager.cancelUniqueWork(PERIODIC_NAME)
                prefs.edit().putString(KEY_STATUS, "自动同步已关闭").apply()
                return
            }
            val request = PeriodicWorkRequestBuilder<WebDavAutoSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            manager.enqueueUniquePeriodicWork(
                PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
            syncNow(context)
        }

        fun syncNow(context: Context) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            if (!prefs.getBoolean(KEY_ENABLED, false)) {
                prefs.edit().putString(KEY_STATUS, "请先开启自动同步").apply()
                return
            }
            val request = OneTimeWorkRequestBuilder<WebDavAutoSyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
