# FB Saver

Aplikasi mobile lintas platform (Android & iOS) berbasis **Flutter 3.x**, **Dart**, **Material 3**, dan **Riverpod** untuk mengunduh foto, video, Reel, dan album Facebook **publik** yang Anda miliki atau memiliki izin untuk mengunduh.

> **Pemberitahuan:** Only download content you own or have permission to download. Aplikasi ini tidak meminta kredensial login Facebook, tidak menyimpan cookie, dan tidak mengakses konten privat atau khusus teman.

## Fitur Utama

- **Beranda bersih & modern** dengan kolom URL tunggal, tombol **Tempel**, **Hapus**, dan **Unduh** besar, serta dukungan **Share Intent** dari aplikasi Facebook.
- **Deteksi otomatis & pratinjau media**: foto, video, Reel, atau album beserta thumbnail, keterangan/caption, badge tipe media, dan ukuran file jika tersedia.
- **Pilihan kualitas video** (HD jika tersedia, atau SD). Foto diunduh pada resolusi tertinggi yang tersedia; album diunduh sebagai file terpisah.
- **Progres unduhan real-time**: persentase, progress bar, kecepatan unduhan, pembatalan, dan tombol coba lagi jika gagal.
- **Simpan langsung ke Galeri / Photos** menggunakan `gal`:
  - Android: `MediaStore` (scoped storage, album `FB Saver` di Pictures / Movies).
  - iOS: Photos library (album `FB Saver`).
- **Riwayat Unduhan**: daftar file dengan thumbnail, nama file, tanggal, ukuran, dan badge tipe. Ketuk untuk membuka/memutar, tekan lama untuk **Bagikan** atau **Hapus**.
- **Tema terang & gelap otomatis** (Material 3) dengan seluruh label UI dalam **Bahasa Indonesia**.
- **Penanganan URL**: mendukung tautan pendek `fb.watch`, tautan Reel, dan menghapus parameter pelacakan (`fbclid`, `mibextid`, `utm_*`, dll.).

## Struktur Proyek

```text
lib/
├── core/
│   ├── constants/app_strings.dart
│   ├── theme/app_theme.dart
│   └── utils/
│       ├── fb_url_utils.dart
│       └── formatters.dart
├── models/fb_media.dart
├── providers/
│   ├── history_provider.dart
│   └── saver_provider.dart
├── screens/
│   ├── history_screen.dart
│   └── home_screen.dart
├── services/
│   ├── download_service.dart
│   ├── fb_extractor_service.dart
│   └── history_storage_service.dart
├── widgets/media_preview_card.dart
└── main.dart
test/
├── fb_extractor_service_test.dart
└── fb_url_utils_test.dart
```

## Cara Menjalankan

### Prasyarat
- Flutter SDK (`>=3.41.0` / Dart `^3.11.0`) — *jika Anda memakai versi Flutter 3.x yang lebih lama, Anda dapat menurunkan versi `gal` ke `^2.3.0` di `pubspec.yaml` dan menyesuaikan `Gal.hasPermission` / `Gal.requestPermission` ke `Gal.hasAccess` / `Gal.requestAccess`.*
- Android Studio / Android SDK + JDK 17 (untuk build Android).
- macOS + Xcode + CocoaPods (untuk build iOS).

### 1. Lengkapi file runner platform (jika belum ada)
Jika Anda menjalankan proyek di mesin baru yang memiliki Flutter SDK, Anda dapat melengkapi file ikon launcher, `gradlew`, dan `Runner.xcodeproj` bawaan tanpa menimpa kode di `lib/`, `AndroidManifest.xml`, atau `Info.plist`:

```bash
flutter create --platforms=android,ios --org com.fbsaver .
```

### 2. Ambil dependensi & jalankan pengujian

```bash
flutter pub get
flutter test
flutter analyze
```

### 3. Jalankan aplikasi

```bash
flutter run
```

### 4. Build Debug APK (Android)

```bash
flutter build apk --debug
```

Hasil APK berada di:
`build/app/outputs/flutter-apk/app-debug.apk`

Pasang ke perangkat Android dengan:

```bash
adb install build/app/outputs/flutter-apk/app-debug.apk
```

## Catatan Khusus iOS

Beberapa hal bekerja berbeda di iOS dibandingkan Android:

1. **Build iOS membutuhkan macOS & Xcode**: Anda tidak dapat mengompilasi file `.ipa` / Xcode project dari Windows.
2. **Izin Photos Library**: `ios/Runner/Info.plist` sudah mencantumkan `NSPhotoLibraryAddUsageDescription`. Saat unduhan pertama, iOS akan menampilkan dialog izin "Tambahkan ke Foto".
3. **Share Extension (`receive_sharing_intent`)**: Di Android, menerima tautan cukup dengan `<intent-filter>` di `AndroidManifest.xml`. Di iOS, Anda perlu menambahkan target **Share Extension** di Xcode, mengaktifkan **App Groups** pada `Runner` dan target Share Extension, serta mencocokkan `CFBundleURLSchemes` (`ShareMedia-$(PRODUCT_BUNDLE_IDENTIFIER)`) di `Info.plist`.
4. **Konfigurasi `UISceneDelegate`**: `Info.plist` dan `ios/Runner/SceneDelegate.swift` sudah disiapkan agar kompatibel dengan `receive_sharing_intent` v1.9+.

## Izin yang Digunakan

- **Android** (`android/app/src/main/AndroidManifest.xml`):
  - `INTERNET` — mengambil halaman publik & mengunduh media.
  - `POST_NOTIFICATIONS` — notifikasi opsional di Android 13+.
  - Menggunakan **scoped storage / MediaStore** melalui `gal`, sehingga **tidak memerlukan** izin penyimpanan lama (`READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE`).
- **iOS** (`ios/Runner/Info.plist`):
  - `NSPhotoLibraryAddUsageDescription` — menyimpan foto dan video ke Photos library.

## Cara Menguji dengan Tautan Publik

Buka aplikasi **FB Saver**, lalu coba tempel salah satu format tautan **postingan publik** berikut:

1. **Video publik (Facebook Watch)**:
   `https://www.facebook.com/watch/?v=10153231379946729`
2. **Tautan pendek `fb.watch`** (ganti dengan tautan publik milik Anda atau halaman publik):
   `https://fb.watch/xxxxxxxx/`
3. **Reel atau Foto publik**:
   `https://www.facebook.com/reel/<ID_REEL_PUBLIK>`
   `https://www.facebook.com/photo/?fbid=<ID_FOTO_PUBLIK>`

**Langkah pengujian:**
1. Tempel tautan (atau bagikan langsung dari aplikasi Facebook ke **FB Saver**).
2. Pastikan kartu pratinjau muncul (thumbnail, keterangan, badge tipe, ukuran jika tersedia).
3. Untuk video, pilih kualitas **HD** atau **SD**.
4. Ketuk **Unduh**, pantau persentase, progress bar, dan kecepatan unduhan.
5. Setelah selesai, ketuk **Buka Galeri** untuk memastikan file muncul di album **FB Saver** pada aplikasi Galeri / Photos, dan periksa daftar di tab **Riwayat**.

> **Catatan:** Struktur HTML halaman publik Facebook dapat berubah sewaktu-waktu dan beberapa postingan mungkin dilindungi pembatasan login atau wilayah. Jika ekstraksi gagal karena perubahan struktur, aplikasi akan menampilkan pesan: *"Facebook mengubah format halamannya, coba lagi nanti."*
