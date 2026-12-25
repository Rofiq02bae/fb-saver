import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:gal/gal.dart';
import 'package:receive_sharing_intent/receive_sharing_intent.dart';

import '../core/constants/app_strings.dart';
import '../core/utils/fb_url_utils.dart';
import '../core/utils/formatters.dart';
import '../models/fb_media.dart';
import '../providers/saver_provider.dart';
import '../widgets/media_preview_card.dart';

class HomeScreen extends ConsumerStatefulWidget {
  const HomeScreen({super.key});

  @override
  ConsumerState<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends ConsumerState<HomeScreen> {
  final TextEditingController _urlController = TextEditingController();
  StreamSubscription<List<SharedMediaFile>>? _intentSubscription;

  @override
  void initState() {
    super.initState();
    _initShareIntentListener();
  }

  void _initShareIntentListener() {
    // Handle links shared while the app is already running
    _intentSubscription = ReceiveSharingIntent.instance.getMediaStream().listen(
      _handleSharedMedia,
      onError: (_) {},
    );

    // Handle links shared when opening the app from a cold start
    ReceiveSharingIntent.instance.getInitialMedia().then((items) {
      if (items.isNotEmpty) {
        _handleSharedMedia(items);
        ReceiveSharingIntent.instance.reset();
      }
    }).catchError((_) {});
  }

  void _handleSharedMedia(List<SharedMediaFile> files) {
    for (final item in files) {
      if (item.type == SharedMediaType.text ||
          item.type == SharedMediaType.url) {
        final extracted = FbUrlUtils.extractUrlFromText(item.path);
        if (extracted.isNotEmpty) {
          _applyUrlAndFetch(extracted, showSharedToast: true);
          break;
        }
      }
    }
  }

  void _applyUrlAndFetch(String url, {bool showSharedToast = false}) {
    _urlController.text = url;
    _urlController.selection = TextSelection.fromPosition(
      TextPosition(offset: url.length),
    );
    ref.read(saverProvider.notifier).fetchPreview(url);

    if (showSharedToast && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(AppStrings.sharedLinkReceived),
          behavior: SnackBarBehavior.floating,
        ),
      );
    }
  }

  Future<void> _pasteFromClipboard() async {
    final data = await Clipboard.getData(Clipboard.kTextPlain);
    final raw = data?.text?.trim() ?? '';
    if (raw.isEmpty) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(AppStrings.clipboardEmpty),
          behavior: SnackBarBehavior.floating,
        ),
      );
      return;
    }
    final extracted = FbUrlUtils.extractUrlFromText(raw);
    _applyUrlAndFetch(extracted);
  }

  void _clearInput() {
    _urlController.clear();
    ref.read(saverProvider.notifier).clear();
  }

  Future<void> _openGallery() async {
    try {
      await Gal.open();
    } catch (_) {
      // Ignore if platform cannot launch gallery directly
    }
  }

  @override
  void dispose() {
    _intentSubscription?.cancel();
    _urlController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(saverProvider);
    final notifier = ref.read(saverProvider.notifier);
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final isBusy = state.status == SaverStatus.fetchingPreview ||
        state.status == SaverStatus.downloading;

    return Scaffold(
      appBar: AppBar(
        title: const Row(
          children: [
            Icon(Icons.download_for_offline_rounded, color: Color(0xFF1877F2)),
            SizedBox(width: 8),
            Text(AppStrings.appName),
          ],
        ),
      ),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 28),
          children: [
            Text(
              AppStrings.homeSubtitle,
              style: theme.textTheme.bodyMedium?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
            const SizedBox(height: 12),

            // Legal / ethical ownership notice
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
              decoration: BoxDecoration(
                color: colorScheme.primaryContainer.withValues(alpha: 0.45),
                borderRadius: BorderRadius.circular(14),
                border: Border.all(
                  color: colorScheme.primary.withValues(alpha: 0.25),
                ),
              ),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Icon(
                    Icons.info_outline_rounded,
                    size: 18,
                    color: colorScheme.primary,
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          AppStrings.ownershipNotice,
                          style: theme.textTheme.bodySmall?.copyWith(
                            fontWeight: FontWeight.w600,
                            color: colorScheme.onSurface,
                          ),
                        ),
                        const SizedBox(height: 2),
                        Text(
                          AppStrings.ownershipNoticeId,
                          style: theme.textTheme.bodySmall?.copyWith(
                            color: colorScheme.onSurfaceVariant,
                            fontSize: 11.5,
                          ),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 20),

            // Single URL input field
            TextField(
              controller: _urlController,
              enabled: !isBusy,
              keyboardType: TextInputType.url,
              textInputAction: TextInputAction.search,
              onChanged: notifier.updateUrl,
              onSubmitted: (_) => notifier.fetchPreview(_urlController.text),
              decoration: const InputDecoration(
                hintText: AppStrings.urlHint,
                prefixIcon: Icon(Icons.link_rounded),
              ),
            ),
            const SizedBox(height: 12),

            // Paste & Clear buttons
            Row(
              children: [
                Expanded(
                  child: OutlinedButton.icon(
                    onPressed: isBusy ? null : _pasteFromClipboard,
                    icon: const Icon(Icons.content_paste_rounded, size: 18),
                    label: const Text(AppStrings.pasteButton),
                    style: OutlinedButton.styleFrom(
                      padding: const EdgeInsets.symmetric(vertical: 12),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(14),
                      ),
                    ),
                  ),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: OutlinedButton.icon(
                    onPressed: state.status == SaverStatus.downloading
                        ? null
                        : _clearInput,
                    icon: const Icon(Icons.clear_rounded, size: 18),
                    label: const Text(AppStrings.clearButton),
                    style: OutlinedButton.styleFrom(
                      padding: const EdgeInsets.symmetric(vertical: 12),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(14),
                      ),
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 14),

            // Big Download button
            SizedBox(
              width: double.infinity,
              height: 54,
              child: FilledButton.icon(
                onPressed: isBusy
                    ? null
                    : () {
                        FocusScope.of(context).unfocus();
                        if (_urlController.text.trim() != state.url.trim()) {
                          notifier.updateUrl(_urlController.text.trim());
                        }
                        notifier.startDownload();
                      },
                icon: state.status == SaverStatus.fetchingPreview
                    ? const SizedBox(
                        width: 20,
                        height: 20,
                        child: CircularProgressIndicator(
                          strokeWidth: 2.2,
                          color: Colors.white,
                        ),
                      )
                    : const Icon(Icons.download_rounded),
                label: Text(
                  state.mediaInfo?.mediaType == MediaType.album
                      ? AppStrings.downloadAllButton
                      : AppStrings.downloadButton,
                ),
              ),
            ),

            const SizedBox(height: 20),

            // Status / Preview / Progress / Error sections
            if (state.status == SaverStatus.fetchingPreview)
              _buildLoadingCard(theme),

            if (state.mediaInfo != null) ...[
              MediaPreviewCard(
                media: state.mediaInfo!,
                selectedQuality: state.selectedQuality,
                onQualityChanged: notifier.selectQuality,
                isDownloading: state.status == SaverStatus.downloading,
              ),
              const SizedBox(height: 16),
            ],

            if (state.status == SaverStatus.downloading)
              _buildProgressCard(theme, state, notifier),

            if (state.status == SaverStatus.success)
              _buildSuccessCard(theme, state),

            if (state.status == SaverStatus.error &&
                state.errorMessage != null)
              _buildErrorCard(theme, state, notifier),
          ],
        ),
      ),
    );
  }

  Widget _buildLoadingCard(ThemeData theme) {
    return Card(
      child: Padding(
        padding: const EdgeInsets.all(24),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            const SizedBox(
              width: 22,
              height: 22,
              child: CircularProgressIndicator(strokeWidth: 2.5),
            ),
            const SizedBox(width: 14),
            Text(
              AppStrings.fetchingPreview,
              style: theme.textTheme.bodyMedium,
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildProgressCard(
    ThemeData theme,
    SaverState state,
    SaverNotifier notifier,
  ) {
    final percent = (state.progress * 100).clamp(0, 100).toInt();
    final isAlbum = state.totalItems > 1;
    final hasKnownTotal = state.totalBytes > 0;

    return Card(
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                const SizedBox(
                  width: 18,
                  height: 18,
                  child: CircularProgressIndicator(strokeWidth: 2.2),
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    isAlbum
                        ? '${AppStrings.downloading} (${state.currentItemIndex}/${state.totalItems})'
                        : AppStrings.downloading,
                    style: theme.textTheme.titleSmall?.copyWith(
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
                Text(
                  '$percent%',
                  style: theme.textTheme.titleSmall?.copyWith(
                    fontWeight: FontWeight.w700,
                    color: theme.colorScheme.primary,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 12),
            ClipRRect(
              borderRadius: BorderRadius.circular(8),
              child: LinearProgressIndicator(
                value: state.progress > 0 ? state.progress : null,
                minHeight: 8,
              ),
            ),
            const SizedBox(height: 10),
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(
                  hasKnownTotal
                      ? '${Formatters.fileSize(state.receivedBytes)} / ${Formatters.fileSize(state.totalBytes)}'
                      : Formatters.fileSize(state.receivedBytes),
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: theme.colorScheme.onSurfaceVariant,
                  ),
                ),
                Text(
                  Formatters.speed(state.speedBytesPerSec),
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: theme.colorScheme.onSurfaceVariant,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ],
            ),
            const SizedBox(height: 8),
            Align(
              alignment: Alignment.centerRight,
              child: TextButton(
                onPressed: notifier.cancelDownload,
                child: const Text(AppStrings.cancelButton),
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildSuccessCard(ThemeData theme, SaverState state) {
    final isAlbum = state.savedCount > 1;
    return Card(
      color: theme.colorScheme.primaryContainer.withValues(alpha: 0.4),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Row(
          children: [
            Icon(
              Icons.check_circle_rounded,
              color: theme.colorScheme.primary,
              size: 28,
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Text(
                isAlbum
                    ? '${AppStrings.downloadSuccessAlbum} (${state.savedCount})'
                    : AppStrings.downloadSuccess,
                style: theme.textTheme.bodyMedium?.copyWith(
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
            TextButton(
              onPressed: _openGallery,
              child: const Text(AppStrings.openGalleryButton),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildErrorCard(
    ThemeData theme,
    SaverState state,
    SaverNotifier notifier,
  ) {
    return Card(
      color: theme.colorScheme.errorContainer.withValues(alpha: 0.55),
      child: Padding(
        padding: const EdgeInsets.all(16),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Icon(
                  Icons.error_outline_rounded,
                  color: theme.colorScheme.error,
                ),
                const SizedBox(width: 10),
                Expanded(
                  child: Text(
                    state.errorMessage!,
                    style: theme.textTheme.bodyMedium?.copyWith(
                      color: theme.colorScheme.onErrorContainer,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 10),
            Align(
              alignment: Alignment.centerRight,
              child: FilledButton.tonalIcon(
                onPressed: notifier.retry,
                icon: const Icon(Icons.refresh_rounded, size: 18),
                label: const Text(AppStrings.retryButton),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
