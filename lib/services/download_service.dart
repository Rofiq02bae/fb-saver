import 'dart:io';

import 'package:dio/dio.dart';
import 'package:gal/gal.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';

import '../core/constants/app_strings.dart';
import '../models/fb_media.dart';

typedef DownloadProgressCallback = void Function({
  required double progress,
  required int receivedBytes,
  required int totalBytes,
  required double speedBytesPerSec,
  required int currentIndex,
  required int totalItems,
});

class DownloadService {
  DownloadService({Dio? dio}) : _dio = dio ?? _createDio();

  final Dio _dio;

  static const String _mobileUserAgent =
      'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 '
      '(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36';

  static Dio _createDio() {
    return Dio(
      BaseOptions(
        connectTimeout: const Duration(seconds: 20),
        receiveTimeout: const Duration(minutes: 5),
        followRedirects: true,
        headers: const {'User-Agent': _mobileUserAgent},
      ),
    );
  }

  /// Ensures gallery permission via `gal` (MediaStore on Android, Photos on iOS).
  Future<void> ensureGalleryPermission() async {
    try {
      final hasPermission = await Gal.hasPermission(toAlbum: true);
      if (!hasPermission) {
        final granted = await Gal.requestPermission(toAlbum: true);
        if (!granted) {
          throw const FbSaverException(FbErrorType.permissionDenied);
        }
      }
    } on FbSaverException {
      rethrow;
    } on GalException catch (e) {
      if (e.type == GalExceptionType.permissionDenied) {
        throw const FbSaverException(FbErrorType.permissionDenied);
      }
      throw FbSaverException(FbErrorType.storageSave, e.type.name);
    }
  }

  /// Downloads the requested media (photo, video, Reel, or album) and saves it
  /// to the device gallery under the "FB Saver" album.
  Future<List<DownloadHistoryItem>> downloadAndSave({
    required FbMediaInfo media,
    required VideoQuality quality,
    required DownloadProgressCallback onProgress,
    CancelToken? cancelToken,
  }) async {
    await ensureGalleryPermission();

    final docsDir = await getApplicationDocumentsDirectory();
    final savedDir = Directory(p.join(docsDir.path, 'fb_saver_media'));
    if (!savedDir.existsSync()) {
      await savedDir.create(recursive: true);
    }

    final thumbDir = Directory(p.join(docsDir.path, 'fb_saver_thumbs'));
    if (!thumbDir.existsSync()) {
      await thumbDir.create(recursive: true);
    }

    final timestamp = DateTime.now().millisecondsSinceEpoch;
    final results = <DownloadHistoryItem>[];

    if (media.mediaType.isVideoLike) {
      final url = media.videoUrlForQuality(quality);
      if (url == null || url.isEmpty) {
        throw const FbSaverException(FbErrorType.formatChanged, 'No video URL');
      }

      final qualitySuffix = (quality == VideoQuality.hd && media.hasHd)
          ? 'hd'
          : 'sd';
      final fileName = 'FB_${media.mediaType.name}_${timestamp}_$qualitySuffix.mp4';
      final localPath = p.join(savedDir.path, fileName);

      final size = await _downloadSingleFile(
        url: url,
        savePath: localPath,
        currentIndex: 1,
        totalItems: 1,
        onProgress: onProgress,
        cancelToken: cancelToken,
      );

      // Save to Gallery / Photos library
      await _saveToGallery(localPath, isVideo: true);

      // Cache thumbnail locally for reliable history display
      final localThumb = await _cacheThumbnail(
        media.thumbnailUrl,
        p.join(thumbDir.path, 'thumb_$timestamp.jpg'),
      );

      results.add(
        DownloadHistoryItem(
          id: '$timestamp',
          fileName: fileName,
          filePath: localPath,
          mediaType: media.mediaType,
          downloadedAt: DateTime.now(),
          thumbnailPath: localThumb,
          thumbnailUrl: media.thumbnailUrl,
          fileSizeBytes: size,
          sourceUrl: media.sourceUrl,
        ),
      );
    } else {
      final urls = media.photoUrls.isNotEmpty
          ? media.photoUrls
          : (media.thumbnailUrl != null ? [media.thumbnailUrl!] : <String>[]);
      if (urls.isEmpty) {
        throw const FbSaverException(FbErrorType.formatChanged, 'No photo URL');
      }

      for (var i = 0; i < urls.length; i++) {
        final ext = _inferImageExtension(urls[i]);
        final indexLabel = urls.length > 1 ? '_${i + 1}' : '';
        final fileName = 'FB_photo_$timestamp$indexLabel$ext';
        final localPath = p.join(savedDir.path, fileName);

        final size = await _downloadSingleFile(
          url: urls[i],
          savePath: localPath,
          currentIndex: i + 1,
          totalItems: urls.length,
          onProgress: onProgress,
          cancelToken: cancelToken,
        );

        await _saveToGallery(localPath, isVideo: false);

        results.add(
          DownloadHistoryItem(
            id: '${timestamp}_$i',
            fileName: fileName,
            filePath: localPath,
            mediaType: MediaType.photo,
            downloadedAt: DateTime.now(),
            thumbnailPath: localPath,
            thumbnailUrl: urls[i],
            fileSizeBytes: size,
            sourceUrl: media.sourceUrl,
          ),
        );
      }
    }

    return results;
  }

  Future<int> _downloadSingleFile({
    required String url,
    required String savePath,
    required int currentIndex,
    required int totalItems,
    required DownloadProgressCallback onProgress,
    CancelToken? cancelToken,
  }) async {
    final stopwatch = Stopwatch()..start();
    var lastReceived = 0;
    var lastElapsedMs = 0;
    var smoothedSpeed = 0.0;

    try {
      await _dio.download(
        url,
        savePath,
        cancelToken: cancelToken,
        onReceiveProgress: (received, total) {
          final elapsedMs = stopwatch.elapsedMilliseconds;
          final deltaMs = elapsedMs - lastElapsedMs;
          if (deltaMs >= 200 || (total > 0 && received == total)) {
            final deltaBytes = received - lastReceived;
            if (deltaMs > 0 && deltaBytes >= 0) {
              final instantSpeed = (deltaBytes * 1000.0) / deltaMs;
              smoothedSpeed = smoothedSpeed == 0
                  ? instantSpeed
                  : (smoothedSpeed * 0.65) + (instantSpeed * 0.35);
            }
            lastReceived = received;
            lastElapsedMs = elapsedMs;
          }

          final fileProgress = total > 0 ? (received / total).clamp(0.0, 1.0) : 0.0;
          final overallProgress = totalItems > 1
              ? (((currentIndex - 1) + fileProgress) / totalItems).clamp(0.0, 1.0)
              : fileProgress;

          onProgress(
            progress: overallProgress,
            receivedBytes: received,
            totalBytes: total > 0 ? total : 0,
            speedBytesPerSec: smoothedSpeed,
            currentIndex: currentIndex,
            totalItems: totalItems,
          );
        },
      );
    } on DioException catch (e) {
      if (CancelToken.isCancel(e)) {
        final f = File(savePath);
        if (f.existsSync()) await f.delete();
        rethrow;
      }
      throw FbSaverException(FbErrorType.network, e.message);
    } finally {
      stopwatch.stop();
    }

    final file = File(savePath);
    if (!file.existsSync()) {
      throw const FbSaverException(FbErrorType.storageSave, 'File missing after download');
    }
    return file.length();
  }

  Future<void> _saveToGallery(String path, {required bool isVideo}) async {
    try {
      if (isVideo) {
        await Gal.putVideo(path, album: AppStrings.albumName);
      } else {
        await Gal.putImage(path, album: AppStrings.albumName);
      }
    } on GalException catch (e) {
      if (e.type == GalExceptionType.permissionDenied) {
        throw const FbSaverException(FbErrorType.permissionDenied);
      }
      throw FbSaverException(FbErrorType.storageSave, e.type.name);
    } catch (e) {
      throw FbSaverException(FbErrorType.storageSave, e.toString());
    }
  }

  Future<String?> _cacheThumbnail(String? url, String destPath) async {
    if (url == null || url.isEmpty) return null;
    try {
      await _dio.download(url, destPath);
      return File(destPath).existsSync() ? destPath : null;
    } catch (_) {
      return null;
    }
  }

  String _inferImageExtension(String url) {
    final uri = Uri.tryParse(url);
    final path = (uri?.path ?? '').toLowerCase();
    if (path.endsWith('.png')) return '.png';
    if (path.endsWith('.webp')) return '.webp';
    return '.jpg';
  }
}
