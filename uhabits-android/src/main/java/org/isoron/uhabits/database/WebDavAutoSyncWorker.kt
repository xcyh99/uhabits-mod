package org.isoron.uhabits.database

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.preference.PreferenceManager
import org.isoron.uhabits.core.sync.ThreeWaySyncPlanner
import org.isoron.uhabits.core.sync.TwoWaySyncResolution
import org.isoron.uhabits.utils.WebDavCredentialsStore
import org.isoron.uhabits.utils.DatabaseUtils
import java.io.File
import java.util.UUID
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/**
 * Full-snapshot, device-to-device WebDAV synchronization.
 *
 * Each device keeps one replaceable full database snapshot. A pair-specific
 * full common-base snapshot enables three-way comparison, so an absent row
 * can be recognized as a deletion rather than mistaken for "not synced yet".
 * No incremental operation journal or database trigger is used.
 */
class WebDavAutoSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return Result.success()
        if (!SYNC_LOCK.tryLock()) return Result.retry()

        return try {
            val credentials = WebDavCredentialsStore(applicationContext).load()
            require(credentials.server.startsWith("https://") &&
                credentials.username.isNotBlank() && credentials.password.isNotBlank()
            ) { "请先配置 WebDAV 服务器账号和密码" }

            val config = WebDavSync.Config(
                credentials.server,
                credentials.username,
                credentials.password
            )
            val transport = WebDavSync(applicationContext)
            val reader = DatabaseSyncSnapshotReader()
            val writer = DatabaseSyncMergeWriter()
            val deviceTag = syncDeviceTag(prefs)
            val mode = prefs.getString(KEY_CONFLICT_MODE, MODE_SMART) ?: MODE_SMART
            val allRemoteFiles = transport.listBackupFiles(config)
            val deviceSnapshots = allRemoteFiles.filter {
                it.name.startsWith("AUTO_SYNC_") && it.name.endsWith(".db")
            }.distinctBy { it.name }
            val otherDevices = deviceSnapshots.filter { it.name != "AUTO_$deviceTag.db" }

            if (otherDevices.isEmpty()) {
                // Publish the first snapshot, then skip uploads while the local database is unchanged.
                val ownSnapshot = DatabaseSyncSafetyBackup(applicationContext).create()
                try {
                    val fingerprint = sha256(ownSnapshot)
                    val previous = prefs.getString(KEY_LAST_LOCAL_FINGERPRINT, null)
                    val remoteOwnExists = deviceSnapshots.any { it.name == "AUTO_$deviceTag.db" }
                    if (!remoteOwnExists || fingerprint != previous) {
                        transport.uploadAutoSnapshotFile(config, "AUTO_$deviceTag.db", ownSnapshot)
                        prefs.edit().putString(KEY_LAST_LOCAL_FINGERPRINT, fingerprint).apply()
                        saveStatus("本机数据有变化，完整快照已上传；当前没有其他设备需要同步", null)
                    } else {
                        saveStatus("检查完成：本机数据没有变化，无需上传", null)
                    }
                } finally {
                    ownSnapshot.delete()
                }
                return Result.success()
            }

            var habitsInserted = 0
            var habitsUpdated = 0
            var habitsDeleted = 0
            var entriesInserted = 0
            var entriesUpdated = 0
            var entriesDeleted = 0
            var pairsCompleted = 0

            for (remote in otherDevices) {
                val remoteTag = remote.name.removePrefix("AUTO_").removeSuffix(".db")
                require(remoteTag.matches(Regex("SYNC_[A-Za-z0-9_-]{16,64}"))) {
                    "云端设备快照名称无效，已停止同步"
                }
                val pairTag = listOf(deviceTag, remoteTag).sorted().joinToString("_")
                val baselineName = "AUTO_BASE_$pairTag.db"
                val baselineFileInfo = allRemoteFiles.firstOrNull { it.name == baselineName }

                if (baselineFileInfo == null) {
                    // First contact for this device pair: use a conservative
                    // two-way union. There is no common ancestor yet, so
                    // deletions cannot safely be inferred.
                    val session = TwoWaySyncPreview(transport).createSession(config, remote)
                    val plan = session.plan
                    if (plan.possibleLegacyMatches.isNotEmpty()) {
                        saveStatus(
                            "设备 $remoteTag 有旧习惯需要人工配对（${plan.possibleLegacyMatches.size} 项），原数据已保留",
                            null
                        )
                        return Result.success()
                    }
                    if (plan.hasConflicts) {
                        saveStatus(
                            "设备 $remoteTag 存在真实冲突（打卡 ${plan.conflictingEntries.size} 条，习惯设置 ${plan.conflictingHabitSettings.size} 项），已暂停并保留双方快照",
                            null
                        )
                        return Result.success()
                    }
                    if (mode == MODE_MANUAL &&
                        (plan.totalLocalAdditions > 0 || plan.totalRemoteAdditions > 0)
                    ) {
                        saveStatus("全部手动确认模式：设备 $remoteTag 存在数据差异，自动合并已暂停", null)
                        return Result.success()
                    }
                    if (mode == MODE_CONSERVATIVE &&
                        (plan.totalLocalAdditions > 0 || plan.totalRemoteAdditions > 0)
                    ) {
                        saveStatus("保守保护模式：首次连接尚无共同基准快照，无法安全判断修改与删除，已暂停合并", null)
                        return Result.success()
                    }

                    DatabaseSyncSafetyBackup(applicationContext).create()
                    val merged = writer.apply(
                        remote = session.remote,
                        expectedPlan = plan,
                        resolution = TwoWaySyncResolution.validate(
                            plan, emptyList(), emptyList(), emptyList()
                        )
                    )
                    habitsInserted += merged.habitsInserted
                    habitsUpdated += merged.habitSettingsUpdated
                    entriesInserted += merged.entriesInserted
                    entriesUpdated += merged.entriesUpdated

                    val mergedSnapshotFile = createTemporarySnapshot()
                    try {
                        // Each device may publish only its own device slot.
                        // Replacing the remote slot would falsely claim that
                        // the other device has applied these changes locally.
                        transport.uploadAutoSnapshotFile(
                            config, "AUTO_$deviceTag.db", mergedSnapshotFile
                        )

                        // Establish the pair's common base only after the
                        // remote device's actual uploaded snapshot already
                        // equals this merged local snapshot.
                        val mergedSnapshot = reader.readRemote(mergedSnapshotFile)
                        val mergedProjection =
                            org.isoron.uhabits.core.sync.TwoWaySyncMergeProjection.Snapshot(
                                mergedSnapshot.habits, mergedSnapshot.entries
                            )
                        val remoteProjection =
                            org.isoron.uhabits.core.sync.TwoWaySyncMergeProjection.Snapshot(
                                session.remote.habits, session.remote.entries
                            )
                        if (mergedProjection == remoteProjection) {
                            transport.uploadAutoSnapshotFile(
                                config, baselineName, mergedSnapshotFile
                            )
                        }
                    } finally {
                        mergedSnapshotFile.delete()
                    }
                    pairsCompleted++
                    continue
                }

                val baselineTemp = transport.downloadToTemporaryFile(config, baselineFileInfo)
                val remoteTemp = transport.downloadToTemporaryFile(config, remote)
                try {
                    val base = reader.readRemote(baselineTemp)
                    val local = reader.readLocal()
                    val remoteSnapshot = reader.readRemote(remoteTemp)
                    val baseProjection = org.isoron.uhabits.core.sync.TwoWaySyncMergeProjection.Snapshot(
                        base.habits, base.entries
                    )
                    val localProjection = org.isoron.uhabits.core.sync.TwoWaySyncMergeProjection.Snapshot(
                        local.habits, local.entries
                    )
                    val remoteProjection = org.isoron.uhabits.core.sync.TwoWaySyncMergeProjection.Snapshot(
                        remoteSnapshot.habits, remoteSnapshot.entries
                    )

                    if (mode == MODE_MANUAL && localProjection != remoteProjection) {
                        saveStatus("全部手动确认模式：设备 $remoteTag 与本机存在数据差异，自动合并已暂停", null)
                        return Result.success()
                    }
                    if (mode == MODE_CONSERVATIVE &&
                        (hasExistingRecordChanges(baseProjection, localProjection) ||
                            hasExistingRecordChanges(baseProjection, remoteProjection))
                    ) {
                        saveStatus("保守保护模式：设备 $remoteTag 存在既有数据修改或删除，已暂停自动合并", null)
                        return Result.success()
                    }

                    val pairwisePlan = org.isoron.uhabits.core.sync.TwoWaySyncPlanner.build(
                        local.habits, remoteSnapshot.habits, local.entries, remoteSnapshot.entries
                    )
                    if (pairwisePlan.possibleLegacyMatches.isNotEmpty()) {
                        saveStatus(
                            "设备 $remoteTag 有旧习惯需要人工配对（${pairwisePlan.possibleLegacyMatches.size} 项），原数据已保留",
                            null
                        )
                        return Result.success()
                    }
                    val plan = ThreeWaySyncPlanner.build(
                        base = baseProjection,
                        local = localProjection,
                        remote = remoteProjection
                    )
                    if (plan.conflicts.isNotEmpty()) {
                        val first = plan.conflicts.first()
                        saveStatus(
                            "设备 $remoteTag 有 ${plan.conflicts.size} 项真实冲突：${first.reason}；双方原始快照均保留，等待处理",
                            null
                        )
                        return Result.success()
                    }

                    val target = plan.automaticallyMerged
                    if (target != localProjection) {
                        DatabaseSyncSafetyBackup(applicationContext).create()
                        val merged = writer.applySnapshot(
                            target = target,
                            expectedLocal = local,
                            remote = remoteSnapshot
                        )
                        habitsInserted += merged.habitsInserted
                        habitsUpdated += merged.habitSettingsUpdated
                        entriesInserted += merged.entriesInserted
                        entriesUpdated += merged.entriesUpdated
                        habitsDeleted += (local.habits.size + merged.habitsInserted -
                            target.habits.size).coerceAtLeast(0)
                        entriesDeleted += (local.entries.size + merged.entriesInserted -
                            target.entries.size).coerceAtLeast(0)
                    }

                    // Publish this device's actual post-merge database only.
                    // Never overwrite the other device's slot: its snapshot is
                    // the only evidence of what that device has really applied.
                    val mergedSnapshotFile = createTemporarySnapshot()
                    try {
                        transport.uploadAutoSnapshotFile(
                            config, "AUTO_$deviceTag.db", mergedSnapshotFile
                        )
                        prefs.edit()
                            .putString(KEY_LAST_LOCAL_FINGERPRINT, sha256(mergedSnapshotFile))
                            .apply()

                        // The common base may advance only when the remote
                        // device's own uploaded snapshot already matches the
                        // merged result. Otherwise keep the old base so the
                        // remote device can merge against the same ancestor.
                        if (target == remoteProjection) {
                            transport.uploadAutoSnapshotFile(
                                config, baselineName, mergedSnapshotFile
                            )
                        }
                    } finally {
                        mergedSnapshotFile.delete()
                    }
                    pairsCompleted++
                } finally {
                    baselineTemp.delete()
                    remoteTemp.delete()
                }
            }

            saveStatus(
                "完整快照同步完成：设备对 $pairsCompleted 组；习惯新增 $habitsInserted、修改 $habitsUpdated、删除 $habitsDeleted；打卡新增 $entriesInserted、修改 $entriesUpdated、删除 $entriesDeleted",
                null
            )
            Result.success()
        } catch (error: IllegalArgumentException) {
            saveStatus(error.message ?: "自动同步配置或数据不符合要求", null)
            Result.failure()
        } catch (error: Exception) {
            saveStatus(error.message ?: "自动同步失败，将稍后重试", null)
            Result.retry()
        } finally {
            SYNC_LOCK.unlock()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun createTemporarySnapshot(): File {
        val directory = File(
            applicationContext.cacheDir,
            "webdav-backup/snapshot-${UUID.randomUUID()}"
        ).apply {
            if (!mkdirs()) error("无法创建自动同步临时目录")
        }
        return File(DatabaseUtils.saveDatabaseCopy(applicationContext, directory))
    }

    private fun hasExistingRecordChanges(
        base: org.isoron.uhabits.core.sync.TwoWaySyncMergeProjection.Snapshot,
        current: org.isoron.uhabits.core.sync.TwoWaySyncMergeProjection.Snapshot
    ): Boolean {
        val currentHabits = current.habits.associateBy { it.uuid }
        val currentEntries = current.entries.associateBy { it.habitUuid to it.dayKey }
        if (base.habits.any { currentHabits[it.uuid] != it }) return true
        if (base.entries.any { currentEntries[it.habitUuid to it.dayKey] != it }) return true
        return false
    }

    private fun syncDeviceTag(prefs: android.content.SharedPreferences): String {
        val existing = prefs.getString(KEY_DEVICE_TAG, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "SYNC_" + UUID.randomUUID().toString().replace("-", "")
        check(prefs.edit().putString(KEY_DEVICE_TAG, created).commit()) {
            "无法保存本设备的云同步标识"
        }
        return created
    }

    private fun saveStatus(message: String, ignored: String?) {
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
        const val MODE_SMART = "smart"
        const val MODE_MANUAL = "manual"
        const val MODE_CONSERVATIVE = "conservative"
        const val KEY_FOREGROUND_SPEED = "webdav_foreground_sync_speed"
        const val SPEED_FAST = "fast"
        const val SPEED_BALANCED = "balanced"
        const val SPEED_ECO = "eco"

        fun foregroundIntervalMillis(context: Context): Long {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            return when (prefs.getString(KEY_FOREGROUND_SPEED, SPEED_BALANCED)) {
                SPEED_FAST -> TimeUnit.SECONDS.toMillis(5)
                SPEED_ECO -> TimeUnit.MINUTES.toMillis(5)
                else -> TimeUnit.MINUTES.toMillis(1)
            }
        }
        private const val KEY_DEVICE_TAG = "webdav_auto_sync_device_tag"
        private const val KEY_LAST_LOCAL_FINGERPRINT = "webdav_auto_sync_last_local_fingerprint"
        private val SYNC_LOCK = ReentrantLock()
        private const val PERIODIC_NAME = "shizi_webdav_auto_sync"
        private const val IMMEDIATE_NAME = "shizi_webdav_auto_sync_now"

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
