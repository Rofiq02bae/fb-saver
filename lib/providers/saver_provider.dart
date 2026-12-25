import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../models/fb_media.dart';
import '../services/download_service.dart';
import '../services/fb_extractor_service.dart';
import 'history_provider.dart';

enum SaverStatus {
  idle,
  fetchingPreview,
  previewReady,
  downloading,
  success,
  error,
}

class SaverState {
  const SaverState({
    this.status = SaverStatus.idle,
    this.url = '',
    this.mediaInfo,
    this.selectedQuality = VideoQuality.hd,
    this.progress = 0.0,
    this.receivedBytes = 0,
    this.totalBytes = 0,
    this.speedBytesPerSec = 0.0,
    this.currentItemIndex = 0,
    this.totalItems = 0,
    this.errorMessage,
    this.lastFailedDuringDownload = false,
    this.savedCount = 0,
  });

  final SaverStatus status;
  final String url;
  final FbMediaInfo? mediaInfo;
  final VideoQuality selectedQuality;
  final double progress;
  final int receivedBytes;
  final int totalBytes;
  final double speedBytesPerSec;
  final int currentItemIndex;
  final int totalItems;
  final String? errorMessage;
  final bool lastFailedDuringDownload;
  final int savedCount;

  SaverState copyWith({
    SaverStatus? status,
    String? url,
    FbMediaInfo? mediaInfo,
    bool clearMediaInfo = false,
    VideoQuality? selectedQuality,
    double? progress,
    int? receivedBytes,
    int? totalBytes,
    double? speedBytesPerSec,
    int? currentItemIndex,
    int? totalItems,
    String? errorMessage,
    bool clearError = false,
    bool? lastFailedDuringDownload,
    int? savedCount,
  }) {
    return SaverState(
      status: status ?? this.status,
      url: url ?? this.url,
      mediaInfo: clearMediaInfo ? null : (mediaInfo ?? this.mediaInfo),
      selectedQuality: selectedQuality ?? this.selectedQuality,
      progress: progress ?? this.progress,
      receivedBytes: receivedBytes ?? this.receivedBytes,
      totalBytes: totalBytes ?? this.totalBytes,
      speedBytesPerSec: speedBytesPerSec ?? this.speedBytesPerSec,
      currentItemIndex: currentItemIndex ?? this.currentItemIndex,
      totalItems: totalItems ?? this.totalItems,
      errorMessage: clearError ? null : (errorMessage ?? this.errorMessage),
      lastFailedDuringDownload:
          lastFailedDuringDownload ?? this.lastFailedDuringDownload,
      savedCount: savedCount ?? this.savedCount,
    );
  }
}

final fbExtractorServiceProvider = Provider<FbExtractorService>((ref) {
  return FbExtractorService();
});

final downloadServiceProvider = Provider<DownloadService>((ref) {
  return DownloadService();
});

final saverProvider = NotifierProvider<SaverNotifier, SaverState>(
  SaverNotifier.new,
);

class SaverNotifier extends Notifier<SaverState> {
  CancelToken? _cancelToken;

  @override
  SaverState build() => const SaverState();

  void updateUrl(String value) {
    state = state.copyWith(url: value, clearError: true);
  }

  void clear() {
    cancelDownload();
    state = const SaverState();
  }

  void selectQuality(VideoQuality quality) {
    state = state.copyWith(selectedQuality: quality);
  }

  Future<void> fetchPreview([String? overrideUrl]) async {
    final target = (overrideUrl ?? state.url).trim();
    if (target.isEmpty) {
      state = state.copyWith(
        status: SaverStatus.error,
        errorMessage: const FbSaverException(FbErrorType.invalidLink).userMessage,
        lastFailedDuringDownload: false,
      );
      return;
    }

    state = state.copyWith(
      url: target,
      status: SaverStatus.fetchingPreview,
      clearMediaInfo: true,
      clearError: true,
      progress: 0.0,
      savedCount: 0,
      lastFailedDuringDownload: false,
    );

    try {
      final info = await ref.read(fbExtractorServiceProvider).extractMedia(target);
      final defaultQuality =
          info.hasHd ? VideoQuality.hd : VideoQuality.sd;
      state = state.copyWith(
        status: SaverStatus.previewReady,
        mediaInfo: info,
        selectedQuality: defaultQuality,
        clearError: true,
      );
    } on FbSaverException catch (e) {
      state = state.copyWith(
        status: SaverStatus.error,
        errorMessage: e.userMessage,
        lastFailedDuringDownload: false,
      );
    } catch (_) {
      state = state.copyWith(
        status: SaverStatus.error,
        errorMessage: const FbSaverException(FbErrorType.unknown).userMessage,
        lastFailedDuringDownload: false,
      );
    }
  }

  Future<void> startDownload() async {
    // If preview hasn't been fetched yet, fetch it first.
    if (state.mediaInfo == null) {
      await fetchPreview();
      if (state.mediaInfo == null) return;
    }

    final media = state.mediaInfo!;
    _cancelToken = CancelToken();

    state = state.copyWith(
      status: SaverStatus.downloading,
      progress: 0.0,
      receivedBytes: 0,
      totalBytes: media.fileSizeBytes ?? 0,
      speedBytesPerSec: 0.0,
      currentItemIndex: 1,
      totalItems: media.mediaType.isVideoLike
          ? 1
          : (media.photoUrls.isNotEmpty ? media.photoUrls.length : 1),
      clearError: true,
      lastFailedDuringDownload: false,
    );

    try {
      final savedItems = await ref.read(downloadServiceProvider).downloadAndSave(
            media: media,
            quality: state.selectedQuality,
            cancelToken: _cancelToken,
            onProgress: ({
              required double progress,
              required int receivedBytes,
              required int totalBytes,
              required double speedBytesPerSec,
              required int currentIndex,
              required int totalItems,
            }) {
              if (state.status != SaverStatus.downloading) return;
              state = state.copyWith(
                progress: progress,
                receivedBytes: receivedBytes,
                totalBytes: totalBytes,
                speedBytesPerSec: speedBytesPerSec,
                currentItemIndex: currentIndex,
                totalItems: totalItems,
              );
            },
          );

      await ref.read(historyProvider.notifier).addItems(savedItems);

      state = state.copyWith(
        status: SaverStatus.success,
        progress: 1.0,
        savedCount: savedItems.length,
        clearError: true,
        lastFailedDuringDownload: false,
      );
    } on DioException catch (e) {
      if (CancelToken.isCancel(e)) {
        state = state.copyWith(
          status: SaverStatus.previewReady,
          progress: 0.0,
          speedBytesPerSec: 0.0,
          clearError: true,
        );
        return;
      }
      state = state.copyWith(
        status: SaverStatus.error,
        errorMessage: const FbSaverException(FbErrorType.network).userMessage,
        lastFailedDuringDownload: true,
      );
    } on FbSaverException catch (e) {
      state = state.copyWith(
        status: SaverStatus.error,
        errorMessage: e.userMessage,
        lastFailedDuringDownload: true,
      );
    } catch (_) {
      state = state.copyWith(
        status: SaverStatus.error,
        errorMessage: const FbSaverException(FbErrorType.unknown).userMessage,
        lastFailedDuringDownload: true,
      );
    } finally {
      _cancelToken = null;
    }
  }

  void cancelDownload() {
    if (_cancelToken != null && !_cancelToken!.isCancelled) {
      _cancelToken!.cancel('User cancelled download');
    }
    _cancelToken = null;
  }

  Future<void> retry() async {
    if (state.lastFailedDuringDownload && state.mediaInfo != null) {
      await startDownload();
    } else {
      await fetchPreview();
    }
  }
}
