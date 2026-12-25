import 'package:fb_saver/models/fb_media.dart';
import 'package:fb_saver/services/fb_extractor_service.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  late FbExtractorService service;

  setUp(() {
    service = FbExtractorService();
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
