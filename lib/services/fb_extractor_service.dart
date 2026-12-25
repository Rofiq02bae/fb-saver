import 'package:dio/dio.dart';
import 'package:html/parser.dart' as html_parser;

import '../core/utils/fb_url_utils.dart';
import '../models/fb_media.dart';

class FbExtractorService {
  FbExtractorService({Dio? dio}) : _dio = dio ?? _createDefaultDio();

  final Dio _dio;

  /// Desktop browser headers, exposed for testing.
  ///
  /// A bare mobile User-Agent gets HTTP 400 / a login wall from Facebook
  /// (verified 2026-12-25 on a facebook.com/share/ link: mobile UA ->
  /// 400 + 3.6 KB error page with no media markers; desktop UA -> 200,
  /// redirect to the /posts/ URL, browser_native_sd/hd_url present).
  /// Do not switch this back to a mobile UA.
  static const String desktopUserAgent =
      'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 '
      '(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';

  static const Map<String, String> defaultHeaders = {
    'User-Agent': desktopUserAgent,
    'Accept':
        'text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8',
    'Accept-Language': 'en-US,en;q=0.9',
    'Cache-Control': 'no-cache',
    'Sec-Fetch-Dest': 'document',
    'Sec-Fetch-Mode': 'navigate',
    'Sec-Fetch-Site': 'none',
    'Sec-Fetch-User': '?1',
  };

  static Dio _createDefaultDio() {
    return Dio(
      BaseOptions(
        connectTimeout: const Duration(seconds: 20),
        receiveTimeout: const Duration(seconds: 25),
        followRedirects: true,
        maxRedirects: 8,
        validateStatus: (status) => status != null && status < 500,
        headers: defaultHeaders,
      ),
    );
  }

  /// Fetches a public Facebook post page and extracts media information.
  /// Does not send cookies, credentials, or bypass login walls.
  Future<FbMediaInfo> extractMedia(String rawUrl) async {
    final cleanedUri = FbUrlUtils.normalizeAndCleanUrl(rawUrl);
    final initialType = FbUrlUtils.detectMediaTypeFromUrl(cleanedUri);

    Response<String> response;
    try {
      response = await _dio.get<String>(cleanedUri.toString());
    } on DioException catch (e) {
      throw _mapDioError(e);
    } catch (e) {
      throw FbSaverException(FbErrorType.unknown, e.toString());
    }

    final statusCode = response.statusCode ?? 0;
    if (statusCode == 404 || statusCode == 410) {
      throw const FbSaverException(FbErrorType.privateOrDeleted, 'HTTP 404/410');
    }
    if (statusCode == 401 || statusCode == 403) {
      throw const FbSaverException(FbErrorType.privateOrDeleted, 'HTTP 401/403');
    }
    if (statusCode == 400) {
      // Facebook rejects the request itself (e.g. bare mobile UA on a
      // /share/ link returns 400 + an error page). That is a request
      // problem, not a changed page format.
      throw const FbSaverException(FbErrorType.network, 'HTTP 400');
    }
    if (statusCode >= 500) {
      throw FbSaverException(FbErrorType.network, 'HTTP $statusCode');
    }

    final finalUri = response.realUri;
    final finalPath = finalUri.path.toLowerCase();
    if (finalPath.contains('/login') || finalPath.contains('/checkpoint')) {
      throw const FbSaverException(
        FbErrorType.privateOrDeleted,
        'Redirected to login page',
      );
    }

    final htmlBody = response.data ?? '';
    if (htmlBody.trim().isEmpty) {
      throw const FbSaverException(FbErrorType.formatChanged, 'Empty HTML');
    }

    final info = parseHtml(
      htmlBody: htmlBody,
      sourceUrl: finalUri.toString(),
      hintedType: initialType,
    );

    // Probe content length for the primary media URL (best-effort)
    final primaryUrl = info.mediaType.isVideoLike
        ? info.videoUrlForQuality(VideoQuality.hd)
        : (info.photoUrls.isNotEmpty ? info.photoUrls.first : null);

    if (primaryUrl != null) {
      final size = await _probeFileSize(primaryUrl);
      if (size != null) {
        return info.copyWith(fileSizeBytes: size);
      }
    }

    return info;
  }

  /// Pure parser for Facebook public page HTML.
  /// Exposed for unit testing.
  FbMediaInfo parseHtml({
    required String htmlBody,
    required String sourceUrl,
    MediaType hintedType = MediaType.unknown,
  }) {
    final document = html_parser.parse(htmlBody);
    final metaTags = <String, String>{};

    for (final meta in document.querySelectorAll('meta')) {
      final property =
          (meta.attributes['property'] ?? meta.attributes['name'] ?? '')
              .toLowerCase()
              .trim();
      final content = meta.attributes['content']?.trim();
      if (property.isNotEmpty && content != null && content.isNotEmpty) {
        metaTags.putIfAbsent(property, () => content);
      }
    }

    // Check explicit unavailable / private / login-wall markers
    if (_looksLikePrivateOrDeleted(htmlBody, metaTags)) {
      throw const FbSaverException(
        FbErrorType.privateOrDeleted,
        'Login wall or unavailable marker found',
      );
    }

    final ogTitle = _cleanText(
      metaTags['og:title'] ?? document.querySelector('title')?.text,
    );
    final ogDescription = _cleanText(metaTags['og:description']);
    final title = (ogDescription != null && ogDescription.isNotEmpty)
        ? ogDescription
        : ogTitle;

    final ogImage = metaTags['og:image:secure_url'] ?? metaTags['og:image'];
    final ogVideo = metaTags['og:video:secure_url'] ??
        metaTags['og:video:url'] ??
        metaTags['og:video'];

    // Fallback extraction from inline JSON/script fields
    final hdVideoUrl = _firstMatch(htmlBody, [
      RegExp(r'"browser_native_hd_url"\s*:\s*"([^"]+)"'),
      RegExp(r'"playable_url_quality_hd"\s*:\s*"([^"]+)"'),
      RegExp(r'"hd_src_no_ratelimit"\s*:\s*"([^"]+)"'),
      RegExp(r'"hd_src"\s*:\s*"([^"]+)"'),
    ]);

    final sdVideoUrl = _firstMatch(htmlBody, [
      RegExp(r'"browser_native_sd_url"\s*:\s*"([^"]+)"'),
      RegExp(r'"playable_url"\s*:\s*"([^"]+)"'),
      RegExp(r'"sd_src_no_ratelimit"\s*:\s*"([^"]+)"'),
      RegExp(r'"sd_src"\s*:\s*"([^"]+)"'),
    ]) ??
        (ogVideo != null && _isLikelyMediaUrl(ogVideo) ? ogVideo : null);

    final hasVideo = (hdVideoUrl != null && hdVideoUrl.isNotEmpty) ||
        (sdVideoUrl != null && sdVideoUrl.isNotEmpty);

    if (hasVideo) {
      final resolvedType =
          hintedType == MediaType.reel ? MediaType.reel : MediaType.video;
      return FbMediaInfo(
        sourceUrl: sourceUrl,
        mediaType: resolvedType,
        title: title,
        thumbnailUrl: ogImage,
        hdVideoUrl: hdVideoUrl,
        sdVideoUrl: sdVideoUrl,
      );
    }

    // Check album / multi-photo extraction
    final albumPhotos = _extractAlbumPhotoUrls(htmlBody, ogImage);
    if (hintedType == MediaType.album && albumPhotos.isNotEmpty) {
      return FbMediaInfo(
        sourceUrl: sourceUrl,
        mediaType: MediaType.album,
        title: title,
        thumbnailUrl: ogImage ?? albumPhotos.first,
        photoUrls: albumPhotos,
      );
    }

    // Single photo extraction
    final bestPhoto = _extractHighResPhotoUrl(htmlBody) ?? ogImage;
    if (bestPhoto != null && _isLikelyMediaUrl(bestPhoto)) {
      return FbMediaInfo(
        sourceUrl: sourceUrl,
        mediaType: albumPhotos.length > 1 ? MediaType.album : MediaType.photo,
        title: title,
        thumbnailUrl: ogImage ?? bestPhoto,
        photoUrls: albumPhotos.length > 1 ? albumPhotos : [bestPhoto],
      );
    }

    throw const FbSaverException(
      FbErrorType.formatChanged,
      'No Open Graph or fallback media URLs found',
    );
  }

  Future<int?> _probeFileSize(String url) async {
    try {
      final res = await _dio.head<void>(
        url,
        options: Options(
          sendTimeout: const Duration(seconds: 6),
          receiveTimeout: const Duration(seconds: 6),
          followRedirects: true,
        ),
      );
      final header = res.headers.value('content-length');
      return header != null ? int.tryParse(header) : null;
    } catch (_) {
      return null;
    }
  }

  bool _looksLikePrivateOrDeleted(
    String htmlBody,
    Map<String, String> metaTags,
  ) {
    final hasAnyMedia = metaTags.containsKey('og:video') ||
        metaTags.containsKey('og:video:url') ||
        metaTags.containsKey('og:video:secure_url') ||
        metaTags.containsKey('og:image');

    final lower = htmlBody.toLowerCase();
    final pageTitle = (metaTags['og:title'] ?? '').toLowerCase();

    if (!hasAnyMedia) {
      if (lower.contains('content isn\'t available') ||
          lower.contains('this content isn&#039;t available') ||
          lower.contains('konten ini tidak tersedia') ||
          lower.contains('halaman tidak ditemukan') ||
          lower.contains('page not found') ||
          lower.contains('must log in to continue') ||
          lower.contains('masuk untuk melanjutkan') ||
          pageTitle.contains('log in') ||
          pageTitle.contains('masuk ke facebook')) {
        return true;
      }
    }
    return false;
  }

  String? _firstMatch(String source, List<RegExp> patterns) {
    for (final pattern in patterns) {
      final match = pattern.firstMatch(source);
      if (match != null && match.groupCount >= 1) {
        final raw = match.group(1);
        if (raw != null && raw.isNotEmpty) {
          final decoded = _unescapeJsonUrl(raw);
          if (_isLikelyMediaUrl(decoded)) return decoded;
        }
      }
    }
    return null;
  }

  String? _extractHighResPhotoUrl(String htmlBody) {
    return _firstMatch(htmlBody, [
      RegExp(r'"viewer_image"\s*:\s*\{"uri"\s*:\s*"([^"]+)"'),
      RegExp(r'"full_view_image"\s*:\s*\{"uri"\s*:\s*"([^"]+)"'),
      RegExp(r'"currMedia"\s*:\s*\{[^}]*"image"\s*:\s*\{"uri"\s*:\s*"([^"]+)"'),
    ]);
  }

  List<String> _extractAlbumPhotoUrls(String htmlBody, String? ogImage) {
    final urls = <String>{};
    final patterns = [
      RegExp(r'"viewer_image"\s*:\s*\{"uri"\s*:\s*"([^"]+)"'),
      RegExp(r'"photo_image"\s*:\s*\{"uri"\s*:\s*"([^"]+)"'),
      RegExp(
        r'"url"\s*:\s*"(https:\\/\\/scontent[^"]+?\.jpg[^"]*)"',
        caseSensitive: false,
      ),
    ];

    for (final pattern in patterns) {
      for (final match in pattern.allMatches(htmlBody)) {
        final raw = match.group(1);
        if (raw == null) continue;
        final decoded = _unescapeJsonUrl(raw);
        if (_isLikelyMediaUrl(decoded) && decoded.contains('scontent')) {
          urls.add(decoded);
        }
      }
    }

    if (urls.isEmpty && ogImage != null && _isLikelyMediaUrl(ogImage)) {
      urls.add(ogImage);
    }
    return urls.toList();
  }

  String _unescapeJsonUrl(String raw) {
    return raw
        .replaceAll(r'\/', '/')
        .replaceAll(r'\u0025', '%')
        .replaceAll(r'\u0026', '&')
        .replaceAll(r'\u003C', '<')
        .replaceAll(r'\u003E', '>')
        .replaceAll(r'\u002F', '/')
        .replaceAll(r'&amp;', '&');
  }

  String? _cleanText(String? input) {
    if (input == null) return null;
    final trimmed = input.replaceAll(RegExp(r'\s+'), ' ').trim();
    return trimmed.isEmpty ? null : trimmed;
  }

  bool _isLikelyMediaUrl(String url) {
    final lower = url.toLowerCase();
    return lower.startsWith('http://') || lower.startsWith('https://');
  }

  FbSaverException _mapDioError(DioException e) {
    switch (e.type) {
      case DioExceptionType.connectionTimeout:
      case DioExceptionType.sendTimeout:
      case DioExceptionType.receiveTimeout:
      case DioExceptionType.connectionError:
        return FbSaverException(FbErrorType.network, e.message);
      case DioExceptionType.badResponse:
        final code = e.response?.statusCode ?? 0;
        if (code == 401 || code == 403 || code == 404 || code == 410) {
          return FbSaverException(FbErrorType.privateOrDeleted, 'HTTP $code');
        }
        return FbSaverException(FbErrorType.network, 'HTTP $code');
      default:
        return FbSaverException(FbErrorType.network, e.message);
    }
  }
}
