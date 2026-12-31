package com.app.statussaver.worker

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.app.statussaver.data.model.WhatsAppSource
import com.app.statussaver.utils.PermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

class StatusTempWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!StatusTempScheduler.isEnabled(applicationContext)) {
            return@withContext Result.success()
        }

        try {
            val tempDir = StatusTempScheduler.tempDir(applicationContext)
            val now = System.currentTimeMillis()
            val expiryCutoff = now - StatusTempScheduler.EXPIRY_MS

            // Hapus file cache yang sudah berumur > 48 jam (dan file .tmp yang tertinggal).
            tempDir.listFiles()?.forEach { file ->
                if (file.isFile && (file.name.endsWith(".tmp") || now - file.lastModified() > StatusTempScheduler.EXPIRY_MS)) {
                    runCatching { file.delete() }
                }
            }

            val validExtensions = setOf("jpg", "jpeg", "png", "webp", "mp4")
            for (source in WhatsAppSource.entries) {
                val treeUri = PermissionHelper.getPersistedUri(applicationContext, source) ?: continue
                val tree = runCatching {
                    DocumentFile.fromTreeUri(applicationContext, treeUri)
                }.getOrNull() ?: continue
                val root = if (tree.name == ".Statuses") {
                    tree
                } else {
                    tree.findFile(".Statuses") ?: tree
                }
                val documents = runCatching { root.listFiles() }.getOrDefault(emptyArray())
                for (doc in documents) {
                    if (!doc.isFile) continue
                    val name = doc.name ?: continue
                    if (name == ".nomedia") continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext !in validExtensions) continue

                    // Deduplikasi berdasarkan nama file: file yang sudah ada di cache tidak ditimpa.
                    val destination = File(tempDir, name)
                    if (destination.exists()) continue

                    val sourceModified = doc.lastModified().takeIf { it > 0L } ?: now
                    // Status yang sudah > 48 jam tidak perlu disalin.
                    if (sourceModified <= expiryCutoff) continue

                    val tmpFile = File(tempDir, "$name.tmp")
                    try {
                        val input = applicationContext.contentResolver.openInputStream(doc.uri)
                        if (input != null) {
                            input.use { stream ->
                                tmpFile.outputStream().use { out -> stream.copyTo(out) }
                            }
                            if (!tmpFile.renameTo(destination)) {
                                tmpFile.copyTo(destination, overwrite = true)
                                tmpFile.delete()
                            }
                            // Pertahankan waktu modifikasi asli agar umur 48 jam akurat.
                            destination.setLastModified(sourceModified)
                        }
                    } catch (_: Exception) {
                        runCatching { tmpFile.delete() }
                        runCatching { destination.delete() }
                    }
                }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object StatusTempScheduler {
    const val PREFS_NAME = "status_temp_prefs"
    const val KEY_ENABLED = "save_for_48h_enabled"
    const val WORK_NAME = "status_temp_sync"
    const val ONE_TIME_WORK_NAME = "status_temp_sync_now"
    const val TEMP_DIR_NAME = "temp_statuses"
    const val EXPIRY_MS = 48L * 60 * 60 * 1000L
    const val PERIODIC_INTERVAL_HOURS = 2L

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        val workManager = WorkManager.getInstance(context)
        if (enabled) {
            val periodic = PeriodicWorkRequestBuilder<StatusTempWorker>(
                PERIODIC_INTERVAL_HOURS,
                TimeUnit.HOURS,
            ).build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodic,
            )
            val immediate = OneTimeWorkRequestBuilder<StatusTempWorker>().build()
            workManager.enqueueUniqueWork(
                ONE_TIME_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                immediate,
            )
        } else {
            workManager.cancelUniqueWork(WORK_NAME)
            workManager.cancelUniqueWork(ONE_TIME_WORK_NAME)
        }
    }

    fun tempDir(context: Context): File =
        File(context.filesDir, TEMP_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    fun tempStats(context: Context): Pair<Int, Long> {
        val now = System.currentTimeMillis()
        val files = runCatching { tempDir(context).listFiles() }
            .getOrNull()
            .orEmpty()
            .filter {
                it.isFile &&
                    !it.name.endsWith(".tmp") &&
                    now - it.lastModified() <= EXPIRY_MS
            }
        return files.size to files.sumOf { it.length() }
    }
}
