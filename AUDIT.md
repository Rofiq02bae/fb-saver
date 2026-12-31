# Audit Aplikasi Flutter Lama (Tahap 1)

Tanggal audit: 2026-12-31

## Ringkasan

Aplikasi Flutter lama di repositori ini adalah **FB Saver** (`fb_saver`), yaitu pengunduh foto, video, Reel, dan album Facebook publik. Target rewrite sesuai `AGENTS.md`/`INIT.md` adalah **WhatsApp Status Saver** Android Native (Kotlin + Jetpack Compose). Logika domain Facebook tidak dibawa ke target baru, tetapi pola UI, tema, penyimpanan galeri, riwayat, dan share Intent dicatat sebagai referensi migrasi.

## Struktur & Teknologi Lama

- Flutter 3.x / Dart `^3.11.0`, Material 3, Riverpod untuk state management.
- Dependensi utama: `dio`, `html`, `gal`, `permission_handler`, `share_plus`, `receive_sharing_intent`, `cached_network_image`, `path_provider`, `shared_preferences`, `open_filex`, `intl`.
- Struktur `lib/`: `core/`, `models/`, `providers/`, `screens/`, `services/`, `widgets/`.
- Platform runner: Android (`android/`, applicationId `com.fbsaver.app`, compileSdk 37, minSdk 24) dan iOS (`ios/`).

## Fitur & Alur Navigasi Lama

1. **Shell utama** (`MainShellScreen`):
   - `NavigationBar` Material 3 dengan dua tab: **Beranda** dan **Riwayat**.
   - State tab dipertahankan dengan `IndexedStack`.
2. **Beranda** (`HomeScreen`):
   - Input satu URL Facebook, tombol **Tempel**, **Hapus**, dan tombol utama **Unduh** / **Unduh Semua**.
   - Menerima **Share Intent** teks/URL dari aplikasi lain (termasuk saat cold start), lalu mengekstrak URL dan otomatis mengambil pratinjau.
   - Menerima tautan pendek `fb.watch`, tautan Reel, dan membersihkan parameter pelacakan.
   - Kartu pratinjau media: thumbnail 16:9, badge tipe (Foto/Video/Reel/Album), caption, ukuran file, jumlah foto album, pilihan kualitas video **HD/SD**.
   - Progres unduhan real-time: persentase, progress bar, byte diterima/total, kecepatan unduhan, indeks item album, tombol **Batal**.
   - Kartu sukses dengan tombol **Buka Galeri**, kartu error dengan tombol **Coba Lagi**.
   - Notice etika kepemilikan konten (Inggris + Indonesia).
3. **Riwayat** (`HistoryScreen`):
   - Daftar item tersimpan (urutan terbaru), thumbnail, nama file, tanggal format Indonesia, badge tipe media, ukuran file.
   - Ketuk untuk membuka file, tekan lama / menu titik tiga untuk **Buka**, **Bagikan**, **Hapus dari riwayat** (dengan dialog konfirmasi).
   - Aksi **Hapus Semua** riwayat dengan konfirmasi.
   - Riwayat disimpan di `SharedPreferences` (JSON), file media di dokumen aplikasi dan galeri publik.
4. **Layanan**:
   - `FbExtractorService`: fetch halaman publik via Dio dengan desktop User-Agent, parsing Open Graph dan JSON inline untuk URL HD/SD, album, foto resolusi tinggi, deteksi login wall/konten privat, probe ukuran file.
   - `DownloadService`: unduh via Dio (progress + kecepatan + cancel), simpan ke galeri lewat `gal` ke album **FB Saver**, cache thumbnail.
   - `HistoryStorageService`: baca/tulis riwayat JSON.

## Tema & Tipografi Lama

- Material 3 `ColorScheme.fromSeed` dengan seed color **`#1877F2`** (biru Facebook).
- Mode terang & gelap otomatis (`ThemeMode.system`).
- Light: background `#F6F8FC`, card/surface `#FFFFFF`.
- Dark: background `#0E1117`, card/surface `#161B22`.
- AppBar: `centerTitle = false`, elevation 0, scrolledUnderElevation 1, judul 22sp weight 700 letterSpacing -0.3.
- Card: elevation 0, radius 20, border tipis `outlineVariant`.
- Input: filled, radius 16, border fokus primary 1.8dp, padding 16.
- FilledButton: radius 16, text 16sp weight 600.
- NavigationBar: elevation 0, indicator `primaryContainer`.
- Seluruh label UI berbahasa Indonesia.

## Pola Workflow GitHub Actions Lama

File: `.github/workflows/build-apk.yml`

- Nama: `Build FB Saver APK`.
- Trigger: `push` dan `pull_request` ke branch `main`, plus `workflow_dispatch`.
- Permission: `contents: read`.
- Runner: `ubuntu-latest`, `ANDROID_HOME=/usr/local/lib/android/sdk`.
- Langkah:
  1. `actions/checkout@v4`.
  2. `actions/setup-java@v4` (Temurin, Java 17, cache Gradle).
  3. `subosito/flutter-action@v2` (Flutter 3.50.4 stable).
  4. `android-actions/setup-android@v3`.
  5. Cache & install Android SDK 37 (`platforms;android-37.0`).
  6. `flutter pub get`, `flutter analyze --no-fatal-infos`, `flutter test`.
  7. Build debug APK dengan retry 3x khusus error `429/Too Many Requests`.
  8. Upload artefak `actions/upload-artifact@v4` dengan nama **`fb-saver-debug-apk`** dari `build/app/outputs/flutter-apk/app-debug.apk`.
- Catatan untuk Tahap 5: workflow ini masih khusus Flutter. Nantinya diganti menjadi native Gradle (`./gradlew assembleDebug` dan `assembleRelease`) dengan JDK 17, Gradle caching, dan `upload-artifact@v4`; nama artefak diselaraskan dengan pola lama (mis. `fb-saver-debug-apk` / `fb-saver-release-apk` atau nama baru yang konsisten).

## Pemetaan ke Target Android Native (FB Saver + WA Status Saver)

Sesuai arahan lanjutan pengguna, **fitur FB Saver dipertahankan** dan **fitur WhatsApp Status Saver ditambahkan** dalam satu aplikasi native.

| Aspek lama | Tindakan di target baru |
|---|---|
| Input URL + ekstraksi Facebook + download jaringan | **Dipertahankan & diport** ke `FbRepository`/`FbViewModel` native (HttpURLConnection, parser Open Graph + JSON inline, kualitas HD/SD, album, progres/kecepatan/batal/retry) |
| Tema seed biru, light/dark, radius 20/16, tipografi | **Dimigrasi** ke `ui/theme/` Material 3 Compose (Tahap 2) |
| Label Bahasa Indonesia, notice etika | **Dipertahankan/diadaptasi** untuk kedua fitur |
| Simpan ke galeri via MediaStore | **FB Saver**: album `Pictures/FB Saver` & `Movies/FB Saver`; **Status WA**: `Pictures/StatusSaver` & `Movies/StatusSaver` |
| Buka galeri, bagikan file, buka file | **Dimigrasi** via Intent + `FileProvider` (share/repost) |
| Riwayat unduhan FB | **Dipertahankan** sebagai tab **Riwayat** (SharedPreferences JSON + file lokal) |
| Share Intent / tautan masuk | **Dipertahankan** untuk FB Saver (terima teks/URL dari aplikasi lain) |
| Multi-item/progres/batal | **Dipertahankan** untuk album FB dan ditambah batch multi-select untuk Status WA |
| Status WA (baru) | **Ditambahkan**: SAF folder `.Statuses` WA Reguler & WA Business, tab Foto/Video/Tersimpan, grid long-press multi-select, preview zoomable/ExoPlayer, simpan single/batch |
| Navigasi 2 tab (Beranda/Riwayat) | **Menjadi 3 tab**: **FB Saver**, **Status WA**, **Riwayat** + PreviewScreen |
| iOS/Flutter runner | **Dihapus** (kode lama tersimpan di riwayat git) |

## Status Tahap 1

- [x] Audit struktur, fitur, navigasi, tema, dan workflow lama.
- [x] Pola workflow dicatat.
- [x] File khusus Flutter dihapus dan kerangka proyek Android Native Gradle Kotlin DSL disiapkan.
- [x] Revisi lingkup: fitur FB Saver dipertahankan di versi native dan fitur WA Status Saver ditambahkan.
