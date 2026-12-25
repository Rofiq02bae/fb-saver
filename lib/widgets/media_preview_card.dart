import 'package:cached_network_image/cached_network_image.dart';
import 'package:flutter/material.dart';

import '../core/constants/app_strings.dart';
import '../core/utils/formatters.dart';
import '../models/fb_media.dart';

class MediaPreviewCard extends StatelessWidget {
  const MediaPreviewCard({
    super.key,
    required this.media,
    required this.selectedQuality,
    required this.onQualityChanged,
    this.isDownloading = false,
  });

  final FbMediaInfo media;
  final VideoQuality selectedQuality;
  final ValueChanged<VideoQuality> onQualityChanged;
  final bool isDownloading;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Card(
      clipBehavior: Clip.antiAlias,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Stack(
            children: [
              AspectRatio(
                aspectRatio: 16 / 9,
                child: _buildThumbnail(colorScheme),
              ),
              Positioned(
                top: 12,
                left: 12,
                child: _MediaTypeBadge(mediaType: media.mediaType),
              ),
              if (media.mediaType.isVideoLike)
                Positioned.fill(
                  child: Center(
                    child: Container(
                      width: 56,
                      height: 56,
                      decoration: BoxDecoration(
                        color: Colors.black.withValues(alpha: 0.55),
                        shape: BoxShape.circle,
                      ),
                      child: const Icon(
                        Icons.play_arrow_rounded,
                        color: Colors.white,
                        size: 34,
                      ),
                    ),
                  ),
                ),
            ],
          ),
          Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  media.title ?? AppStrings.noCaption,
                  maxLines: 3,
                  overflow: TextOverflow.ellipsis,
                  style: theme.textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.w600,
                    height: 1.35,
                  ),
                ),
                const SizedBox(height: 10),
                Wrap(
                  spacing: 12,
                  runSpacing: 6,
                  children: [
                    _MetaChip(
                      icon: Icons.data_usage_rounded,
                      label: media.fileSizeBytes != null &&
                              media.fileSizeBytes! > 0
                          ? Formatters.fileSize(media.fileSizeBytes)
                          : AppStrings.unknownSize,
                    ),
                    if (media.mediaType == MediaType.album)
                      _MetaChip(
                        icon: Icons.collections_rounded,
                        label:
                            '${media.photoUrls.length} ${AppStrings.albumPhotosCount}',
                      ),
                  ],
                ),
                if (media.mediaType.isVideoLike) ...[
                  const SizedBox(height: 16),
                  Text(
                    AppStrings.qualityLabel,
                    style: theme.textTheme.labelLarge?.copyWith(
                      color: colorScheme.onSurfaceVariant,
                    ),
                  ),
                  const SizedBox(height: 8),
                  Row(
                    children: [
                      Expanded(
                        child: ChoiceChip(
                          label: const Center(
                            child: Text(AppStrings.qualityHd),
                          ),
                          selected: selectedQuality == VideoQuality.hd &&
                              media.hasHd,
                          onSelected: media.hasHd && !isDownloading
                              ? (_) => onQualityChanged(VideoQuality.hd)
                              : null,
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: ChoiceChip(
                          label: const Center(
                            child: Text(AppStrings.qualitySd),
                          ),
                          selected: selectedQuality == VideoQuality.sd ||
                              !media.hasHd,
                          onSelected: (media.hasSd || media.hasHd) &&
                                  !isDownloading
                              ? (_) => onQualityChanged(VideoQuality.sd)
                              : null,
                        ),
                      ),
                    ],
                  ),
                  if (!media.hasHd) ...[
                    const SizedBox(height: 6),
                    Text(
                      AppStrings.hdUnavailable,
                      style: theme.textTheme.bodySmall?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    ),
                  ],
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildThumbnail(ColorScheme colorScheme) {
    final thumbUrl = media.thumbnailUrl ??
        (media.photoUrls.isNotEmpty ? media.photoUrls.first : null);
    if (thumbUrl == null || thumbUrl.isEmpty) {
      return Container(
        color: colorScheme.surfaceContainerHighest,
        child: Icon(
          media.mediaType.isVideoLike
              ? Icons.videocam_rounded
              : Icons.photo_rounded,
          size: 48,
          color: colorScheme.onSurfaceVariant,
        ),
      );
    }

    return CachedNetworkImage(
      imageUrl: thumbUrl,
      fit: BoxFit.cover,
      placeholder: (context, url) => Container(
        color: colorScheme.surfaceContainerHighest,
        child: const Center(child: CircularProgressIndicator(strokeWidth: 2)),
      ),
      errorWidget: (context, url, error) => Container(
        color: colorScheme.surfaceContainerHighest,
        child: Icon(
          Icons.broken_image_rounded,
          size: 42,
          color: colorScheme.onSurfaceVariant,
        ),
      ),
    );
  }
}

class _MediaTypeBadge extends StatelessWidget {
  const _MediaTypeBadge({required this.mediaType});

  final MediaType mediaType;

  @override
  Widget build(BuildContext context) {
    IconData icon;
    switch (mediaType) {
      case MediaType.video:
        icon = Icons.videocam_rounded;
      case MediaType.reel:
        icon = Icons.movie_creation_rounded;
      case MediaType.album:
        icon = Icons.collections_rounded;
      case MediaType.photo:
      case MediaType.unknown:
        icon = Icons.photo_rounded;
    }

    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
      decoration: BoxDecoration(
        color: Colors.black.withValues(alpha: 0.72),
        borderRadius: BorderRadius.circular(20),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, color: Colors.white, size: 15),
          const SizedBox(width: 5),
          Text(
            mediaType.label,
            style: const TextStyle(
              color: Colors.white,
              fontSize: 12,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ),
    );
  }
}

class _MetaChip extends StatelessWidget {
  const _MetaChip({required this.icon, required this.label});

  final IconData icon;
  final String label;

  @override
  Widget build(BuildContext context) {
    final colorScheme = Theme.of(context).colorScheme;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
      decoration: BoxDecoration(
        color: colorScheme.surfaceContainerHighest.withValues(alpha: 0.7),
        borderRadius: BorderRadius.circular(10),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 14, color: colorScheme.onSurfaceVariant),
          const SizedBox(width: 5),
          Text(
            label,
            style: TextStyle(
              fontSize: 12,
              color: colorScheme.onSurfaceVariant,
              fontWeight: FontWeight.w500,
            ),
          ),
        ],
      ),
    );
  }
}
