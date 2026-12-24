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
import org.isoron.uhabits.core.sync.SyncConflictMode
import org.isoron.uhabits.core.sync.SyncConflictPolicy
import org.isoron.uhabits.core.sync.TwoWaySyncResolution
import org.isoron.uhabits.utils.WebDavCredentialsStore
import java.util.concurrent.TimeUnit
import java.util.UUID

/**
 * Conservative automatic WebDAV synchronization.
 *
 * The first automatic-sync milestone synchronizes habits and check-in rows.
 * It only applies conflict-free merges. Conflicting edits and legacy UUID
 * matches are deliberately left untouched for the existing manual resolver.
 */
class WebDavAutoSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return Result.success()
        if (!prefs.getBoolean(KEY_INCREMENTAL_SYNC_READY, false)) {
            saveStatus(
                "增量操作同步引擎尚未接入，本版本暂不执行自动同步，避免误用整库快照方式影响多设备数据。手动 WebDAV 备份与恢复不受影响。",
                null
            )
            return Result.success()
        }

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
            val remoteFiles = transport.listBackupFiles(config)
                .filter { it.name.startsWith("AUTO_SYNC_") && it.name.endsWith(".db") }
            // Automatic snapshots use one stable, replaceable file per device.
            // Manual timestamped WEB_* backups are deliberately excluded.
            val latestPerDevice = remoteFiles
                .groupBy { it.name.removePrefix("AUTO_SYNC_").removeSuffix(".db") }
                .values
                .mapNotNull { it.firstOrNull() }

            if (latestPerDevice.isEmpty()) {
                DatabaseSyncSafetyBackup(applicationContext).create()
                transport.uploadAutoSnapshot(config, syncDeviceTag(prefs))
                saveStatus("云端初始化完成", null)
                return Result.success()
            }

            var habitsInserted = 0
            var entriesInserted = 0
            var changed = false
            for (remote in latestPerDevice) {
                val session = TwoWaySyncPreview(transport).createSession(config, remote)
                val plan = session.plan
                val conflictMode = SyncConflictMode.fromStoredValue(
                    prefs.getString(KEY_CONFLICT_MODE, SyncConflictMode.SMART_AUTO.storedValue)
                )
                val policyDecision = SyncConflictPolicy.evaluate(plan, conflictMode)
                if (policyDecision.additionsRequiringConfirmation > 0) {
                    val reason = when (conflictMode) {
                        SyncConflictMode.MANUAL_CONFIRM -> "当前为全部手动确认模式"
                        SyncConflictMode.CONSERVATIVE -> "保守模式发现新增习惯或关联记录"
                        SyncConflictMode.SMART_AUTO -> "存在无法安全自动合并的数据"
                    }
                    saveStatus(
                        "$reason：${policyDecision.additionsRequiringConfirmation} 项待确认，自动合并已暂停",
                        null
                    )
                    return Result.success()
                }
                if (plan.possibleLegacyMatches.isNotEmpty()) {
                    saveStatus(
                        "需要人工确认旧习惯配对（${plan.possibleLegacyMatches.size} 项），自动同步已暂停",
                        null
                    )
                    return Result.success()
                }
                if (plan.hasConflicts) {
                    saveStatus(
                        "发现数据冲突（打卡 ${plan.conflictingEntries.size} 条，习惯设置 ${plan.conflictingHabitSettings.size} 项），已保护原始云端快照并暂停自动合并",
                        null
                    )
                    return Result.success()
                }
                if (plan.totalLocalAdditions == 0 && plan.totalRemoteAdditions == 0) continue

                DatabaseSyncSafetyBackup(applicationContext).create()
                val resolution = TwoWaySyncResolution.validate(
                    plan = plan,
                    entryChoices = emptyList(),
                    settingsChoices = emptyList(),
                    legacyPairs = emptyList()
                )
                val merged = DatabaseSyncMergeWriter().apply(
                    remote = session.remote,
                    expectedPlan = plan,
                    resolution = resolution
                )
                habitsInserted += merged.habitsInserted
                entriesInserted += merged.entriesInserted
                changed = true
            }

            if (changed) {
                transport.uploadAutoSnapshot(config, syncDeviceTag(prefs))
                saveStatus(
                    "同步完成：新增习惯 ${habitsInserted} 项，新增打卡 ${entriesInserted} 条",
                    null
                )
            } else {
                saveStatus("已同步，数据一致", null)
            }
            Result.success()
        } catch (error: IllegalArgumentException) {
            saveStatus(error.message ?: "自动同步配置或数据不符合要求", null)
            Result.failure()
        } catch (error: Exception) {
            saveStatus(error.message ?: "自动同步失败，将稍后重试", null)
            Result.retry()
        }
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
        private const val KEY_INCREMENTAL_SYNC_READY = "webdav_incremental_sync_ready"
        private const val KEY_DEVICE_TAG = "webdav_auto_sync_device_tag"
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
