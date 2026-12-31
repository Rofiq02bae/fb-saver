package com.app.statussaver.utils

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object MediaActions {
    suspend fun shareMedia(
        context: Context,
        uri: Uri,
        displayName: String,
        mimeType: String,
    ) {
        val shareUri = withContext(Dispatchers.IO) {
            prepareShareUri(context, uri, displayName)
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_TEXT, displayName)
            clipData = ClipData.newUri(context.contentResolver, displayName, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Bagikan").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    private fun prepareShareUri(context: Context, uri: Uri, displayName: String): Uri {
        val authority = "${context.packageName}.fileprovider"
        if (uri.authority == authority) return uri

        val shareDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val safeName = displayName.replace(Regex("""[\\/:*?"<>|]"""), "_")
            .ifBlank { "media_${System.currentTimeMillis()}" }
        val dest = File(shareDir, "${System.currentTimeMillis()}_$safeName")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { out -> input.copyTo(out) }
        } ?: throw IllegalStateException("Tidak dapat membaca file untuk dibagikan")
        return FileProvider.getUriForFile(context, authority, dest)
    }

    fun openGallery(context: Context) {
        val intents = listOf(
            Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
            Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
        )
        for (intent in intents) {
            try {
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                // Coba alternatif berikutnya.
            }
        }
    }

    fun fileProviderUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
    }
}
