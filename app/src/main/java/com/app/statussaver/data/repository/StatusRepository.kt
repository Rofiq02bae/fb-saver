package com.app.statussaver.data.repository

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.app.statussaver.data.model.StatusItem
import com.app.statussaver.data.model.WhatsAppSource
import com.app.statussaver.utils.GallerySaver
import com.app.statussaver.worker.StatusTempScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class StatusRepository(private val context: Context) {

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp")
    private val videoExtensions = setOf("mp4")

    fun listStatuses(treeUri: Uri?, source: WhatsAppSource): List<StatusItem> {
        // Utamakan sumber SAF (.Statuses aktif) lalu gabungkan cache temp_statuses.
        val byName = LinkedHashMap<String, StatusItem>()

        if (treeUri != null) {
            val tree = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
            if (tree != null) {
                val root = if (tree.name == ".Statuses") {
                    tree
                } else {
                    tree.findFile(".Statuses") ?: tree
                }
                val files = runCatching { root.listFiles() }.getOrDefault(emptyArray())
                for (file in files) {
                    if (!file.isFile) continue
                    val name = file.name ?: continue
                    if (name == ".nomedia") continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val isImage = ext in imageExtensions
                    val isVideo = ext in videoExtensions
                    if (!isImage && !isVideo) continue
                    byName[name] = StatusItem(
                        uri = file.uri,
                        name = name,
                        isVideo = isVideo,
                        sizeBytes = file.length(),
                        lastModified = file.lastModified(),
                        source = source,
                    )
                }
            }
        }

        val now = System.currentTimeMillis()
        val tempDir = StatusTempScheduler.tempDir(context)
        val tempFiles = runCatching { tempDir.listFiles() }.getOrNull().orEmpty()
        for (file in tempFiles) {
            if (!file.isFile) continue
            val name = file.name
            if (name.endsWith(".tmp")) {
                runCatching { file.delete() }
                continue
            }
            if (name == ".nomedia") continue
            val ext = name.substringAfterLast('.', "").lowercase()
            val isImage = ext in imageExtensions
            val isVideo = ext in videoExtensions
            if (!isImage && !isVideo) continue

            val lastModified = file.lastModified()
            val expiresAt = lastModified + StatusTempScheduler.EXPIRY_MS
            if (now >= expiresAt) {
                runCatching { file.delete() }
                continue
            }
            // Deduplikasi berdasarkan nama file: SAF yang sudah ada tidak ditimpa temp.
            if (byName.containsKey(name)) continue

            val contentUri = runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
            }.getOrNull() ?: Uri.fromFile(file)
            byName[name] = StatusItem(
                uri = contentUri,
                name = name,
                isVideo = isVideo,
                sizeBytes = file.length(),
                lastModified = lastModified,
                source = source,
                isTemporary = true,
                expiresAtMillis = expiresAt,
            )
        }

        return byName.values.sortedByDescending { it.lastModified }
    }

    suspend fun saveToGallery(item: StatusItem): Uri = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(item.uri)
            ?: throw IOException("Tidak dapat membuka file status")
        val relativeDir = GallerySaver.relativeDirFor(isVideo = item.isVideo, isFb = false)
        GallerySaver.saveStream(
            context = context,
            inputStream = input,
            displayName = item.name,
            mimeType = item.mimeType,
            isVideo = item.isVideo,
            relativeDir = relativeDir,
        )
    }

    suspend fun querySavedStatuses(): List<StatusItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<StatusItem>()
        val resolver = context.contentResolver
        val now = System.currentTimeMillis()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val imagesCollection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val videosCollection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.MIME_TYPE,
            )
            queryCollection(
                resolver = resolver,
                collection = imagesCollection,
                projection = projection,
                relativePath = "Pictures/StatusSaver%",
                isVideo = false,
                result = result,
                now = now,
            )
            queryCollection(
                resolver = resolver,
                collection = videosCollection,
                projection = projection,
                relativePath = "Movies/StatusSaver%",
                isVideo = true,
                result = result,
                now = now,
            )
        } else {
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.DATA,
            )
            queryLegacy(
                collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection = projection,
                pathPattern = "%/Pictures/StatusSaver/%",
                isVideo = false,
                result = result,
                now = now,
            )
            queryLegacy(
                collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection = projection,
                pathPattern = "%/Movies/StatusSaver/%",
                isVideo = true,
                result = result,
                now = now,
            )
        }
        result.sortedByDescending { it.lastModified }
    }

    private fun queryCollection(
        resolver: android.content.ContentResolver,
        collection: Uri,
        projection: Array<String>,
        relativePath: String,
        isVideo: Boolean,
        result: MutableList<StatusItem>,
        now: Long,
    ) {
        runCatching {
            resolver.query(
                collection,
                projection,
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                arrayOf(relativePath),
                "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "status"
                    val size = cursor.getLong(sizeCol)
                    val dateAdded = cursor.getLong(dateCol) * 1000L
                    result.add(
                        StatusItem(
                            uri = ContentUris.withAppendedId(collection, id),
                            name = name,
                            isVideo = isVideo,
                            sizeBytes = size,
                            lastModified = if (dateAdded > 0) dateAdded else now,
                            isSaved = true,
                        ),
                    )
                }
            }
        }
    }

    private fun queryLegacy(
        collection: Uri,
        projection: Array<String>,
        pathPattern: String,
        isVideo: Boolean,
        result: MutableList<StatusItem>,
        now: Long,
    ) {
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                "${MediaStore.MediaColumns.DATA} LIKE ?",
                arrayOf(pathPattern),
                "${MediaStore.MediaColumns.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val dateMillis = cursor.getLong(dateCol) * 1000L
                    result.add(
                        StatusItem(
                            uri = ContentUris.withAppendedId(collection, id),
                            name = cursor.getString(nameCol) ?: "status",
                            isVideo = isVideo,
                            sizeBytes = cursor.getLong(sizeCol),
                            lastModified = if (dateMillis > 0L) dateMillis else now,
                            isSaved = true,
                        ),
                    )
                }
            }
        }
    }
}
