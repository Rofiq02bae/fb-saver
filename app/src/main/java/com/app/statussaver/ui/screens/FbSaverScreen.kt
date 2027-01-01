package com.app.statussaver.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.ui.components.FbPreviewCard
import com.app.statussaver.ui.viewmodel.FbStatus
import com.app.statussaver.ui.viewmodel.FbUiState
import com.app.statussaver.ui.viewmodel.FbViewModel
import com.app.statussaver.utils.FbUrlUtils
import com.app.statussaver.utils.Formatters
import com.app.statussaver.utils.MediaActions
import com.app.statussaver.utils.PlatformUrlUtils
import com.app.statussaver.utils.SupportedPlatform

@Composable
fun FbSaverScreen(
    viewModel: FbViewModel,
    sharedUrl: String?,
    onSharedUrlConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val clipboard = remember {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    LaunchedEffect(sharedUrl) {
        if (!sharedUrl.isNullOrBlank()) {
            val extracted = FbUrlUtils.extractUrlFromText(sharedUrl)
            if (extracted.isNotBlank()) {
                viewModel.updateUrl(extracted)
                viewModel.fetchPreview(extracted)
                Toast.makeText(
                    context,
                    "Tautan dari aplikasi lain berhasil dimuat",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            onSharedUrlConsumed()
        }
    }

    val isBusy = state.status == FbStatus.FETCHING_PREVIEW ||
        state.status == FbStatus.DOWNLOADING

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "FB Saver",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Unduh foto, video, dan Reel publik dari Facebook, Threads, Instagram, dan X",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))

        OwnedNotice()
        Spacer(Modifier.height(20.dp))

        OutlinedTextField(
            value = state.url,
            onValueChange = viewModel::updateUrl,
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(
                onSearch = {
                    focusManager.clearFocus()
                    viewModel.fetchPreview()
                },
            ),
            placeholder = { Text("Tempel tautan post Facebook, Threads, Instagram, atau X di sini...") },
            shape = RoundedCornerShape(16.dp),
        )
        val detectedPlatform = PlatformUrlUtils.detectPlatform(state.url)
        if (detectedPlatform != SupportedPlatform.UNKNOWN && state.url.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "Platform terdeteksi: ${detectedPlatform.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = {
                    val raw = clipboard.primaryClip
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.coerceToText(context)
                        ?.toString()
                        ?.trim()
                        .orEmpty()
                    if (raw.isEmpty()) {
                        Toast.makeText(context, "Papan klip kosong", Toast.LENGTH_SHORT).show()
                    } else {
                        val extracted = FbUrlUtils.extractUrlFromText(raw)
                        viewModel.updateUrl(extracted)
                        viewModel.fetchPreview(extracted)
                    }
                },
                enabled = !isBusy,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Tempel")
            }
            OutlinedButton(
                onClick = {
                    focusManager.clearFocus()
                    viewModel.clear()
                },
                enabled = state.status != FbStatus.DOWNLOADING,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Clear,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Hapus")
            }
        }
        Spacer(Modifier.height(14.dp))

        Button(
            onClick = {
                focusManager.clearFocus()
                viewModel.startDownload()
            },
            enabled = !isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            if (state.status == FbStatus.FETCHING_PREVIEW) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = if (state.mediaInfo?.mediaType == MediaType.ALBUM) {
                    "Unduh Semua"
                } else {
                    "Unduh"
                },
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Spacer(Modifier.height(20.dp))

        if (state.status == FbStatus.FETCHING_PREVIEW) {
            LoadingCard()
        }

        state.mediaInfo?.let { media ->
            FbPreviewCard(
                media = media,
                selectedQuality = state.selectedQuality,
                onQualityChanged = viewModel::selectQuality,
                isDownloading = state.status == FbStatus.DOWNLOADING,
            )
            Spacer(Modifier.height(16.dp))
        }

        if (state.status == FbStatus.DOWNLOADING) {
            ProgressCard(state = state, onCancel = viewModel::cancelDownload)
            Spacer(Modifier.height(12.dp))
        }

        if (state.status == FbStatus.SUCCESS) {
            SuccessCard(
                savedCount = state.savedCount,
                onOpenGallery = { MediaActions.openGallery(context) },
            )
            Spacer(Modifier.height(12.dp))
        }

        if (state.status == FbStatus.ERROR && !state.errorMessage.isNullOrBlank()) {
            ErrorCard(message = state.errorMessage.orEmpty(), onRetry = viewModel::retry)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun OwnedNotice() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "Only download content you own or have permission to download.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Hanya unduh konten yang Anda miliki atau yang Anda memiliki izin untuk mengunduhnya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LoadingCard() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
            )
            Spacer(Modifier.width(14.dp))
            Text("Mengambil informasi media...", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ProgressCard(state: FbUiState, onCancel: () -> Unit) {
    val percent = (state.progress * 100).toInt().coerceIn(0, 100)
    val isAlbum = state.totalItems > 1
    val hasKnownTotal = state.totalBytes > 0
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.2.dp,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (isAlbum) {
                        "Mengunduh... (${state.currentItemIndex}/${state.totalItems})"
                    } else {
                        "Mengunduh..."
                    },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { state.progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (hasKnownTotal) {
                        "${Formatters.fileSize(state.receivedBytes)} / ${Formatters.fileSize(state.totalBytes)}"
                    } else {
                        Formatters.fileSize(state.receivedBytes)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = Formatters.speed(state.speedBytesPerSec),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = onCancel) {
                    Text("Batal")
                }
            }
        }
    }
}

@Composable
private fun SuccessCard(savedCount: Int, onOpenGallery: () -> Unit) {
    val isAlbum = savedCount > 1
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = if (isAlbum) {
                    "Semua item berhasil disimpan ke Galeri! ($savedCount)"
                } else {
                    "Berhasil disimpan ke Galeri!"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenGallery) {
                Text("Buka Galeri")
            }
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                FilledTonalButton(onClick = onRetry) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Coba Lagi")
                }
            }
        }
    }
}
