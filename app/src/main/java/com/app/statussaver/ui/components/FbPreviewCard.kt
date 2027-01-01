package com.app.statussaver.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.app.statussaver.data.model.FbMediaInfo
import com.app.statussaver.data.model.MediaType
import com.app.statussaver.data.model.VideoQuality
import com.app.statussaver.utils.Formatters

@Composable
fun FbPreviewCard(
    media: FbMediaInfo,
    selectedQuality: VideoQuality,
    onQualityChanged: (VideoQuality) -> Unit,
    modifier: Modifier = Modifier,
    isDownloading: Boolean = false,
) {
    val thumbUrl = media.thumbnailUrl ?: media.photoUrls.firstOrNull()
    Card(modifier = modifier.fillMaxWidth()) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (!thumbUrl.isNullOrEmpty()) {
                    AsyncImage(
                        model = thumbUrl,
                        contentDescription = media.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = media.mediaType.label,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (media.mediaType.isVideoLike) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Putar",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }
            }
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = media.title ?: "Tanpa keterangan",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetaChip(
                        text = media.fileSizeBytes?.takeIf { it > 0 }?.let { Formatters.fileSize(it) }
                            ?: "Ukuran tidak diketahui",
                    )
                    if (media.mediaType == MediaType.ALBUM) {
                        MetaChip(
                            text = if (media.albumItems.isNotEmpty()) {
                                "${media.albumItems.size} item dalam album"
                            } else {
                                "${media.photoUrls.size} foto dalam album"
                            },
                        )
                    }
                }
                if (media.mediaType.isVideoLike) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Kualitas Video",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilterChip(
                            selected = selectedQuality == VideoQuality.HD && media.hasHd,
                            onClick = {
                                if (media.hasHd && !isDownloading) onQualityChanged(VideoQuality.HD)
                            },
                            enabled = media.hasHd && !isDownloading,
                            label = { Text(VideoQuality.HD.label, modifier = Modifier.fillMaxWidth()) },
                            modifier = Modifier.weight(1f),
                        )
                        FilterChip(
                            selected = selectedQuality == VideoQuality.SD || !media.hasHd,
                            onClick = {
                                if ((media.hasSd || media.hasHd) && !isDownloading) {
                                    onQualityChanged(VideoQuality.SD)
                                }
                            },
                            enabled = (media.hasSd || media.hasHd) && !isDownloading,
                            label = { Text(VideoQuality.SD.label, modifier = Modifier.fillMaxWidth()) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (!media.hasHd) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "HD tidak tersedia",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
    }
}
