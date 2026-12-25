import '../../models/fb_media.dart';

class FbUrlUtils {
  FbUrlUtils._();

  static const Set<String> _allowedHosts = {
    'facebook.com',
    'www.facebook.com',
    'm.facebook.com',
    'mbasic.facebook.com',
    'web.facebook.com',
    'touch.facebook.com',
    'fb.watch',
    'www.fb.watch',
    'fb.com',
    'www.fb.com',
  };

  /// Query parameters that are strictly tracking/referral noise and should be stripped.
  /// Content-identifying parameters like `v`, `fbid`, `set`, `story_fbid`, `id` are preserved.
  static const Set<String> _trackingParams = {
    'fbclid',
    'mibextid',
    'ref',
    'refid',
    'refsrc',
    'rdid',
    'share_url',
    'sfnsn',
    'paipv',
    'eav',
    '__tn__',
    's',
    'locale',
    'hc_ref',
    'fref',
    'notif_id',
    'notif_t',
    'utm_source',
    'utm_medium',
    'utm_campaign',
    'utm_term',
    'utm_content',
  };

  static final RegExp _urlInTextRegex = RegExp(
    r'https?://[^\s<>"]+',
    caseSensitive: false,
  );

  /// Extracts the first URL found in shared text, or returns the trimmed input.
  static String extractUrlFromText(String raw) {
    final trimmed = raw.trim();
    if (trimmed.isEmpty) return '';
    final match = _urlInTextRegex.firstMatch(trimmed);
    if (match != null) {
      return match.group(0)!.replaceAll(RegExp(r'[.,;!?)\]]+$'), '');
    }
    return trimmed;
  }

  /// Validates whether [rawUrl] is a syntactically valid Facebook URL.
  static bool isValidFacebookUrl(String rawUrl) {
    final uri = _tryParseUrl(rawUrl);
    if (uri == null) return false;
    final host = uri.host.toLowerCase();
    return _allowedHosts.contains(host);
  }

  /// Returns true if the URL points to an unsupported Facebook section
  /// (e.g., profiles, settings, marketplace, messenger).
  static bool isUnsupportedPath(Uri uri) {
    final path = uri.path.toLowerCase();
    const unsupportedPrefixes = [
      '/messages',
      '/marketplace',
      '/settings',
      '/notifications',
      '/friends',
      '/login',
      '/recover',
      '/help',
      '/privacy',
      '/policies',
    ];
    if (path.isEmpty || path == '/') return true;
    return unsupportedPrefixes.any(path.startsWith);
  }

  /// Strips tracking query parameters and normalizes scheme to HTTPS.
  /// Keeps `www.facebook.com` / `fb.watch` as appropriate.
  static Uri normalizeAndCleanUrl(String rawUrl) {
    final extracted = extractUrlFromText(rawUrl);
    final parsed = _tryParseUrl(extracted);
    if (parsed == null || !_allowedHosts.contains(parsed.host.toLowerCase())) {
      throw const FbSaverException(FbErrorType.invalidLink);
    }

    if (isUnsupportedPath(parsed)) {
      throw const FbSaverException(FbErrorType.unsupportedLink);
    }

    final cleanParams = <String, String>{};
    parsed.queryParameters.forEach((key, value) {
      final lower = key.toLowerCase();
      if (_trackingParams.contains(lower) || lower.startsWith('__cft__')) {
        return;
      }
      cleanParams[key] = value;
    });

    final host = parsed.host.toLowerCase();
    final isShortLink = host == 'fb.watch' || host == 'www.fb.watch';

    return Uri(
      scheme: 'https',
      host: isShortLink ? 'fb.watch' : host,
      path: parsed.path,
      queryParameters: cleanParams.isEmpty ? null : cleanParams,
    );
  }

  /// Best-effort media type detection from URL path/query before HTML is fetched.
  static MediaType detectMediaTypeFromUrl(Uri uri) {
    final path = uri.path.toLowerCase();
    final query = uri.queryParameters;
    final host = uri.host.toLowerCase();

    if (host.contains('fb.watch')) {
      return MediaType.video;
    }
    if (path.contains('/reel/') || path.contains('/reels/')) {
      return MediaType.reel;
    }
    if (path.contains('/media/set/') ||
        (query['set']?.toLowerCase().startsWith('a.') ?? false)) {
      return MediaType.album;
    }
    if (path.contains('/watch') ||
        path.contains('/videos/') ||
        path.contains('/video.php') ||
        query.containsKey('v')) {
      return MediaType.video;
    }
    if (path.contains('/photo') ||
        path.contains('/photos/') ||
        query.containsKey('fbid')) {
      return MediaType.photo;
    }
    if (path.contains('/share/r/')) {
      return MediaType.reel;
    }
    if (path.contains('/share/v/')) {
      return MediaType.video;
    }
    if (path.contains('/share/p/')) {
      return MediaType.photo;
    }

    return MediaType.unknown;
  }

  static Uri? _tryParseUrl(String raw) {
    var candidate = raw.trim();
    if (candidate.isEmpty) return null;
    if (!candidate.startsWith('http://') && !candidate.startsWith('https://')) {
      candidate = 'https://$candidate';
    }
    final uri = Uri.tryParse(candidate);
    if (uri == null || uri.host.isEmpty) return null;
    if (uri.scheme != 'http' && uri.scheme != 'https') return null;
    return uri;
  }
}
