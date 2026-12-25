import 'package:fb_saver/core/utils/fb_url_utils.dart';
import 'package:fb_saver/models/fb_media.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('FbUrlUtils.extractUrlFromText', () {
    test('extracts URL embedded inside shared Indonesian caption text', () {
      const shared = 'Lihat video ini! https://fb.watch/abc123XYZ/?mibextid=123.';
      expect(
        FbUrlUtils.extractUrlFromText(shared),
        'https://fb.watch/abc123XYZ/?mibextid=123',
      );
    });
  });

  group('FbUrlUtils.normalizeAndCleanUrl', () {
    test('strips tracking params while preserving content params', () {
      final uri = FbUrlUtils.normalizeAndCleanUrl(
        'https://www.facebook.com/watch/?v=123456789&fbclid=ABC&mibextid=XYZ&utm_source=test',
      );
      expect(uri.host, 'www.facebook.com');
      expect(uri.queryParameters, {'v': '123456789'});
    });

    test('normalizes fb.watch short link', () {
      final uri = FbUrlUtils.normalizeAndCleanUrl(
        'http://www.fb.watch/demo123/?ref=share',
      );
      expect(uri.scheme, 'https');
      expect(uri.host, 'fb.watch');
      expect(uri.queryParameters, isEmpty);
    });

    test('throws invalidLink for non-Facebook URL', () {
      expect(
        () => FbUrlUtils.normalizeAndCleanUrl('https://example.com/video'),
        throwsA(
          isA<FbSaverException>().having(
            (e) => e.type,
            'type',
            FbErrorType.invalidLink,
          ),
        ),
      );
    });

    test('throws unsupportedLink for unsupported Facebook path', () {
      expect(
        () => FbUrlUtils.normalizeAndCleanUrl('https://www.facebook.com/messages/t/1'),
        throwsA(
          isA<FbSaverException>().having(
            (e) => e.type,
            'type',
            FbErrorType.unsupportedLink,
          ),
        ),
      );
    });
  });

  group('FbUrlUtils.detectMediaTypeFromUrl', () {
    test('detects reel, video, photo, and album', () {
      expect(
        FbUrlUtils.detectMediaTypeFromUrl(
          Uri.parse('https://www.facebook.com/reel/987654321'),
        ),
        MediaType.reel,
      );
      expect(
        FbUrlUtils.detectMediaTypeFromUrl(
          Uri.parse('https://fb.watch/xyz/'),
        ),
        MediaType.video,
      );
      expect(
        FbUrlUtils.detectMediaTypeFromUrl(
          Uri.parse('https://www.facebook.com/photo/?fbid=111222'),
        ),
        MediaType.photo,
      );
      expect(
        FbUrlUtils.detectMediaTypeFromUrl(
          Uri.parse('https://www.facebook.com/media/set/?set=a.12345'),
        ),
        MediaType.album,
      );
    });
  });
}
