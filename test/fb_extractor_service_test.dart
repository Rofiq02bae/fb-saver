import 'package:fb_saver/models/fb_media.dart';
import 'package:fb_saver/services/fb_extractor_service.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  late FbExtractorService service;

  setUp(() {
    service = FbExtractorService();
  });

  test('uses desktop browser headers by default (mobile UA gets HTTP 400)', () {
    // Regression: the app shipped with a bare mobile UA and every
    // facebook.com/share/ link failed with HTTP 400 + an error page,
    // surfacing as a misleading "format changed" error.
    expect(FbExtractorService.desktopUserAgent, contains('Windows NT 10.0'));
    expect(FbExtractorService.desktopUserAgent, isNot(contains('Mobile')));
    expect(
      FbExtractorService.defaultHeaders['Sec-Fetch-Dest'],
      'document',
    );
    expect(
      FbExtractorService.defaultHeaders['User-Agent'],
      FbExtractorService.desktopUserAgent,
    );
  });

  test('parses real desktop-page fbcdn URLs from a share link', () {
    // Shape of the HTML Facebook returns for a /share/ link when fetched
    // with desktop headers (verified 2026-12-25): escaped fbcdn URLs.
    const html = '''
      <html>
        <head>
          <meta property="og:title" content="Video Share" />
          <meta property="og:image" content="https://scontent.example.com/thumb.jpg" />
        </head>
        <body>
          <script>
            {"browser_native_hd_url":"https:\\/\\/video-dfw5-2.xx.fbcdn.net\\/o1\\/v\\/t2\\/f2\\/m366\\/clip.mp4?oe=6B340F40",
             "browser_native_sd_url":"https:\\/\\/video-dfw6-1.xx.fbcdn.net\\/o1\\/v\\/t2\\/f2\\/m412\\/clip.mp4?oe=6B3422CF"}
          </script>
        </body>
      </html>
    ''';

    final info = service.parseHtml(
      htmlBody: html,
      sourceUrl: 'https://www.facebook.com/share/1DVHHSgTAM/',
      hintedType: MediaType.unknown,
    );

    expect(info.mediaType, MediaType.video);
    expect(info.hasHd, isTrue);
    expect(info.hasSd, isTrue);
    expect(info.sdVideoUrl, startsWith('https://video-dfw6-1.xx.fbcdn.net/'));
    expect(info.hdVideoUrl, startsWith('https://video-dfw5-2.xx.fbcdn.net/'));
  });

  test('parses HD and SD video URLs and Open Graph metadata', () {
    const html = '''
      <html>
        <head>
          <meta property="og:title" content="Video Publik Keren" />
          <meta property="og:image" content="https://scontent.example.com/thumb.jpg" />
          <meta property="og:video" content="https://video.example.com/og.mp4" />
        </head>
        <body>
          <script>
            {"browser_native_hd_url":"https:\\/\\/video.example.com\\/hd.mp4?token=1\\u0026a=2",
             "browser_native_sd_url":"https:\\/\\/video.example.com\\/sd.mp4"}
          </script>
        </body>
      </html>
    ''';

    final info = service.parseHtml(
      htmlBody: html,
      sourceUrl: 'https://www.facebook.com/watch/?v=123',
      hintedType: MediaType.video,
    );

    expect(info.mediaType, MediaType.video);
    expect(info.title, 'Video Publik Keren');
    expect(info.hasHd, isTrue);
    expect(info.hasSd, isTrue);
    expect(info.hdVideoUrl, 'https://video.example.com/hd.mp4?token=1&a=2');
    expect(info.sdVideoUrl, 'https://video.example.com/sd.mp4');
  });

  test('parses public photo from og:image', () {
    const html = '''
      <html>
        <head>
          <meta property="og:description" content="Foto pemandangan" />
          <meta property="og:image" content="https://scontent.example.com/photo.jpg" />
        </head>
        <body></body>
      </html>
    ''';

    final info = service.parseHtml(
      htmlBody: html,
      sourceUrl: 'https://www.facebook.com/photo/?fbid=123',
      hintedType: MediaType.photo,
    );

    expect(info.mediaType, MediaType.photo);
    expect(info.title, 'Foto pemandangan');
    expect(info.photoUrls, ['https://scontent.example.com/photo.jpg']);
  });

  test('detects private or login-wall page', () {
    const html = '''
      <html>
        <head>
          <meta property="og:title" content="Masuk ke Facebook" />
        </head>
        <body><p>You must log in to continue.</p></body>
      </html>
    ''';

    expect(
      () => service.parseHtml(
        htmlBody: html,
        sourceUrl: 'https://www.facebook.com/watch/?v=999',
        hintedType: MediaType.video,
      ),
      throwsA(
        isA<FbSaverException>().having(
          (e) => e.type,
          'type',
          FbErrorType.privateOrDeleted,
        ),
      ),
    );
  });

  test('throws formatChanged when no media tags are present', () {
    const html = '<html><head><title>Facebook</title></head><body></body></html>';

    expect(
      () => service.parseHtml(
        htmlBody: html,
        sourceUrl: 'https://www.facebook.com/watch/?v=999',
        hintedType: MediaType.video,
      ),
      throwsA(
        isA<FbSaverException>().having(
          (e) => e.type,
          'type',
          FbErrorType.formatChanged,
        ),
      ),
    );
  });
}
