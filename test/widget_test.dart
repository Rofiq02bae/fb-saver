import 'package:fb_saver/core/constants/app_strings.dart';
import 'package:fb_saver/main.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  setUp(() {
    SharedPreferences.setMockInitialValues({});
  });

  testWidgets('FB Saver app renders home screen and navigation', (
    WidgetTester tester,
  ) async {
    // Build our app and trigger a frame.
    await tester.pumpWidget(const ProviderScope(child: FbSaverApp()));
    await tester.pump();

    // Verify core app chrome and home screen controls appear.
    expect(find.text(AppStrings.appName), findsOneWidget);
    expect(find.text(AppStrings.ownershipNotice), findsOneWidget);
    expect(find.text(AppStrings.pasteButton), findsOneWidget);
    expect(find.text(AppStrings.clearButton), findsOneWidget);
    expect(find.text(AppStrings.downloadButton), findsOneWidget);
    expect(find.text(AppStrings.navHome), findsOneWidget);
    expect(find.text(AppStrings.navHistory), findsOneWidget);
  });
}
