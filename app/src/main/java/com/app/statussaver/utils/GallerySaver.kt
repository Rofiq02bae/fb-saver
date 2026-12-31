package com.app.statussaver.utils

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.InputStream

object GallerySaver {
    private const val ALBUM_FB = "FB Saver"
    private const val ALBUM_STATUS = "StatusSaver"

    fun relativeDirFor(isVideo: Boolean, isFb: Boolean): String {
        val base = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        return "$base/${if (isFb) ALBUM_FB else ALBUM_STATUS}"
    }

    fun saveFile(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        isVideo: Boolean,
        relativeDir: String,
    ): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: throw IOException("Gagal membuat entri MediaStore")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IOException("Gagal membuka output MediaStore")
                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
                return uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        }

        // Fallback Android 7-9 (sebelum scoped storage).
        val publicDir = if (isVideo) {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        } else {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        }
        val albumName = relativeDir.substringAfterLast('/')
        val albumDir = File(publicDir, albumName)
        if (!albumDir.exists() && !albumDir.mkdirs()) {
            throw IOException("Tidak dapat membuat folder galeri")
        }
        val destination = File(albumDir, displayName)
        sourceFile.inputStream().use { input ->
            destination.outputStream().use { out -> input.copyTo(out) }
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DATA, destination.absolutePath)
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.DATE_ADDED, System.currentTimeMillis() / 1000)
        }
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        return context.contentResolver.insert(collection, values)
            ?: throw IOException("Gagal mendaftarkan file ke MediaStore")
    }

    fun saveStream(
        context: Context,
        inputStream: InputStream,
        displayName: String,
        mimeType: String,
        isVideo: Boolean,
        relativeDir: String,
    ): Uri {
        val safeName = displayName.replace(Regex("""[\\/:*?"<>|]"""), "_")
            .ifBlank { "status_${System.currentTimeMillis()}" }
        val temp = File(context.cacheDir, "save_${System.currentTimeMillis()}_$safeName")
        try {
            temp.outputStream().use { out -> inputStream.use { it.copyTo(out) } }
            return saveFile(context, temp, safeName, mimeType, isVideo, relativeDir)
        } finally {
            runCatching { temp.delete() }
        }
    }
}
