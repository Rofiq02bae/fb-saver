package com.app.statussaver.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.app.statussaver.data.model.DownloadHistoryItem
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.ui.viewmodel.FbViewModel
import com.app.statussaver.utils.Formatters
import com.app.statussaver.utils.MediaActions
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: FbViewModel,
    onPreview: (PreviewItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history = state.history
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var optionsItem by remember { mutableStateOf<DownloadHistoryItem?>(null) }
    var deleteTarget by remember { mutableStateOf<DownloadHistoryItem?>(null) }
    var showClearAll by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Riwayat Unduhan",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (history.isNotEmpty()) {
                IconButton(onClick = { showClearAll = true }) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Hapus Semua",
                    )
                }
            }
        }

        if (history.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Belum ada unduhan",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Foto dan video yang Anda unduh akan muncul di sini.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Text(
                text = "Ketuk untuk membuka • Tekan lama untuk opsi",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(history, key = { it.id }) { item ->
                    HistoryCard(
                        item = item,
                        onOpen = {
                            val file = File(item.filePath)
                            if (!file.exists()) {
                                Toast.makeText(
                                    context,
                                    "File lokal tidak ditemukan atau telah dipindahkan.",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                val uri = MediaActions.fileProviderUri(context, file)
                                onPreview(
                                    PreviewItem(
                                        uri = uri,
                                        isVideo = item.mediaType.isVideoLike,
                                        title = item.fileName,
                                        mimeType = mimeTypeFor(item),
                                    ),
                                )
                            }
                        },
                        onMore = { optionsItem = item },
                    )
                }
            }
        }
    }

    optionsItem?.let { item ->
        ModalBottomSheet(onDismissRequest = { optionsItem = null }) {
            Column(modifier = Modifier.padding(bottom = 16.dp)) {
                ListItem(
                    leadingContent = { Icon(Icons.Default.MoreVert, contentDescription = null) },
                    headlineContent = { Text("Buka") },
                    modifier = Modifier.clickable {
                        optionsItem = null
                        val file = File(item.filePath)
                        if (file.exists()) {
                            onPreview(
                                PreviewItem(
                                    uri = MediaActions.fileProviderUri(context, file),
                                    isVideo = item.mediaType.isVideoLike,
                                    title = item.fileName,
                                    mimeType = mimeTypeFor(item),
                                ),
                            )
                        } else {
                            Toast.makeText(
                                context,
                                "File lokal tidak ditemukan atau telah dipindahkan.",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
                ListItem(
                    leadingContent = { Icon(Icons.Default.Share, contentDescription = null) },
                    headlineContent = { Text("Bagikan") },
                    modifier = Modifier.clickable {
                        optionsItem = null
                        val file = File(item.filePath)
                        if (!file.exists()) {
                            Toast.makeText(
                                context,
                                "File lokal tidak ditemukan atau telah dipindahkan.",
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            scope.launch {
                                try {
                                    MediaActions.shareMedia(
                                        context = context,
                                        uri = MediaActions.fileProviderUri(context, file),
                                        displayName = item.fileName,
                                        mimeType = mimeTypeFor(item),
                                    )
                                } catch (e: Exception) {
                                    Toast.makeText(
                                        context,
                                        "Gagal membagikan: ${e.message}",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        }
                    },
                )
                ListItem(
                    leadingContent = {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    headlineContent = {
                        Text(
                            "Hapus",
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    modifier = Modifier.clickable {
                        optionsItem = null
                        deleteTarget = item
                    },
                )
            }
        }
    }

    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Hapus dari Riwayat?") },
            text = { Text("File di galeri tidak akan terhapus jika hanya dihapus dari riwayat.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeHistory(item.id)
                        deleteTarget = null
                        Toast.makeText(context, "Dihapus dari riwayat", Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Batal") }
            },
        )
    }

    if (showClearAll) {
        AlertDialog(
            onDismissRequest = { showClearAll = false },
            title = { Text("Hapus Semua") },
            text = { Text("Hapus seluruh daftar riwayat unduhan? File di galeri tetap aman.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearHistory()
                        showClearAll = false
                    },
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAll = false }) { Text("Batal") }
            },
        )
    }
}

@Composable
private fun HistoryCard(
    item: DownloadHistoryItem,
    onOpen: () -> Unit,
    onMore: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val thumbnailModel: Any? = when {
                item.thumbnailPath != null && File(item.thumbnailPath).exists() -> File(item.thumbnailPath)
                !item.thumbnailUrl.isNullOrEmpty() -> item.thumbnailUrl
                else -> File(item.filePath)
            }
            AsyncImage(
                model = thumbnailModel,
                contentDescription = item.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(68.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.fileName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = Formatters.dateIndonesian(item.downloadedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.mediaType.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                    Text(
                        text = Formatters.fileSize(item.fileSizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onMore) {
                Icon(Icons.Default.MoreVert, contentDescription = "Opsi")
            }
        }
    }
}

private fun mimeTypeFor(item: DownloadHistoryItem): String {
    val lower = item.fileName.lowercase()
    return when {
        item.mediaType.isVideoLike || lower.endsWith(".mp4") -> "video/mp4"
        lower.endsWith(".png") -> "image/png"
        lower.endsWith(".webp") -> "image/webp"
        else -> "image/jpeg"
    }
}
