
---

### 2. `INIT.md`
File ini berisi rencana kerja bertahap (*step-by-step*) untuk menginspeksi kode Flutter lama, membersihkan struktur lama, membangun proyek Kotlin + Jetpack Compose, menambahkan fitur Status Saver lengkap, hingga menyiapkan *workflow* GitHub Actions.

```markdown
# INIT.md - Rencana Eksekusi Rewrite Flutter ke Kotlin + Jetpack Compose

> STATUS 2027-01-01: Tahap 1–6 SELESAI (rewrite selesai 2026-12-31, commit `c3ecf5f` + `d5c9a3e` + `e8e6f38`). Jangan ulangi tahap itu. Kerja berikutnya adalah **Tahap 7** (multi-platform saver) di bawah.

Ikuti langkah-langkah di bawah ini secara berurutan untuk menulis ulang proyek ini dan menyiapkan *automated build* di GitHub Actions. Patuhi seluruh aturan teknis pada `AGENTS.md`.

## Tahap 1: Audit Kode Flutter Lama & Pembersihan Struktur
- [ ] Periksa struktur repositori saat ini (`lib/`, `pubspec.yaml`, `.github/workflows/` jika sudah ada) untuk mengidentifikasi seluruh fitur, alur navigasi, dan tema warna dari aplikasi Flutter sebelumnya.
- [ ] Catat pola *workflow* GitHub Actions lama (jika ada di `.github/workflows/`) agar konfigurasi nama artefak/rilis tetap selaras.
- [ ] Hapus file-file khusus Flutter (`lib/`, `pubspec.yaml`, `pubspec.lock`, `ios/`, `web/`, `test/`) setelah seluruh fitur dipetakan, dan siapkan kerangka proyek **Android Native (Gradle Kotlin DSL)**.

## Tahap 2: Setup Fondasi Android Native, Jetpack Compose & R8 Minification
- [ ] Konfigurasi `settings.gradle.kts`, `build.gradle.kts` (root), dan `app/build.gradle.kts` dengan Jetpack Compose (Material 3), Coil 3 (image + video), Media3 ExoPlayer, dan `androidx.documentfile`.
- [ ] Aktifkan R8/ProGuard (`isMinifyEnabled = true`, `isShrinkResources = true`) pada konfigurasi release di `app/build.gradle.kts` untuk meminimalkan ukuran APK.
- [ ] Migrasi tema warna & tipografi dari aplikasi Flutter lama ke `ui/theme/` (Material 3).

## Tahap 3: Implementasi Core Status Saver (SAF + MediaStore)
- [ ] Buat `PermissionHelper.kt` untuk membangun intent `ACTION_OPEN_DOCUMENT_TREE` menuju `.Statuses` (WhatsApp Reguler & WA Business) beserta manajemen `takePersistableUriPermission`.
- [ ] Buat `StatusRepository.kt` untuk:
  - Membaca daftar file foto/video dari URI SAF menggunakan `DocumentFile`.
  - Menyalin status (single maupun batch/multi-select) ke galeri publik via `MediaStore`.
  - Meng-query daftar status yang sudah tersimpan di `Pictures/StatusSaver` & `Movies/StatusSaver`.
- [ ] Buat `StatusViewModel.kt` menggunakan `StateFlow` untuk mengelola state tab (**Foto**, **Video**, **Tersimpan**), filter sumber (**WA Reguler** / **WA Business**), dan mode multi-select.

## Tahap 4: Implementasi UI Jetpack Compose & Fitur Pendukung
- [ ] Bangun `MainScreen.kt` dengan TopAppBar, Source Switcher (WA / WA Business), TabRow (Foto, Video, Tersimpan), Pull-to-Refresh, dan Grid thumbnail dengan dukungan *long-press multi-select*.
- [ ] Bangun `PreviewScreen.kt` untuk melihat gambar layar penuh (zoomable) atau memutar video dengan ExoPlayer, dilengkapi tombol **Simpan** dan **Bagikan / Repost** (`Intent.ACTION_SEND` via `FileProvider`).
- [ ] Migrasi fitur tambahan lain yang ditemukan pada audit Tahap 1 ke dalam layar/komponen Compose.

## Tahap 5: Setup GitHub Actions untuk Build APK Otomatis
- [ ] Buat atau perbarui file `.github/workflows/android-build.yml` agar berjalan pada setiap `push` dan `pull_request` ke branch `main`/`master`:
  - Setup JDK 17 (`actions/setup-java@v4`, distribution `temurin`).
  - Setup Gradle caching (`gradle/actions/setup-gradle@v4`).
  - Jalankan `./gradlew assembleDebug` dan `./gradlew assembleRelease`.
  - Unggah hasil file `.apk` sebagai artefak menggunakan `actions/upload-artifact@v4`.
- [ ] Verifikasi hasil akhir dengan menjalankan `./gradlew assembleDebug` secara lokal.

## Tahap 6: Fitur "Save for 48 Hours" (Profil > Settings)
- [ ] Tambahkan dependensi `androidx.work:work-runtime-ktx` pada `app/build.gradle.kts`.
- [ ] Buat `StatusTempWorker.kt` (`CoroutineWorker`) yang bertugas:
  1. Membaca URI SAF `.Statuses` (WA Reguler & WA Business) yang sudah memiliki *persisted permission*, lalu menyalin file media baru ke `File(context.filesDir, "temp_statuses")`.
  2. Menghapus otomatis file di `temp_statuses` jika `System.currentTimeMillis() - file.lastModified() > 172_800_000L` (48 jam).
- [ ] Tambahkan menu **Profil > Settings** (atau layar/dialog Settings dari ikon Profil di TopAppBar) yang berisi:
  - Toggle/Switch **"Save for 48 Hours"** (menjadwalkan `PeriodicWorkRequest` 2 jam + langsung menjalankan `OneTimeWorkRequest` pertama kali saat diaktifkan, serta membatalkan worker saat dimatikan).
  - Tombol **"Bersihkan Cache Sementara"** untuk menghapus isi `temp_statuses` secara manual.
- [ ] Perbarui `StatusRepository.kt` dan `StatusModel.kt` agar membaca gabungan file dari SAF `.Statuses` dan `temp_statuses` (tanpa duplikat), serta menampilkan badge sisa waktu (contoh: `"36j tersisa"`) pada item yang berasal dari folder sementara.

## Tahap 7: Multi-Platform Saver — Threads, Instagram, X (post PUBLIK saja)
Aturan lengkap ada di `AGENTS.md` §6. Scope dikunci: post publik saja, tanpa login/cookie/kredensial, tanpa konten privat/dihapus, tanpa IG Story.

- [ ] Perluas deteksi URL (di `FbUrlUtils` atau `PlatformUrlUtils` baru): kenali `threads.net` / `threads.com`, `instagram.com` (post `/p/`, Reel `/reel/`), `x.com` / `twitter.com` (`/status/`), beserta jenis medianya. Satu link yang tidak dikenali → error yang jelas, jangan ditebak.
- [ ] Buat `ThreadsRepository.kt` (cerminan `FbRepository`): fetch halaman post dengan `FbRepository.defaultHeaders` (desktop headers — JANGAN mobile UA), parse JSON tertanam untuk `video_url` / gambar, sediakan pilihan MP4 + JPEG.
- [ ] Buat `IgRepository.kt`: fetch halaman post dengan desktop headers; baca OG meta (`og:video`, `og:image`) + JSON tertanam (`video_url`, `display_url`, carousel `edges` semua slide berurutan). Login wall / HTML kosong tanpa media → `PRIVATE_OR_DELETED`, jangan di-retry.
- [ ] Buat `XRepository.kt`: fetch halaman tweet dengan desktop headers; ambil varian video dari JSON tertanam (`extended_entities` / `video_info.variants`), pilih MP4 bitrate tertinggi; GIF pakai varian MP4-nya; foto `media_url_https` resolusi penuh.
- [ ] Pakai ulang `DownloadService` (download + progres + cancel) dan `HistoryStorageService` (riwayat) yang sudah ada — jangan duplikasi logika download. Taksonomi error sama: `FbErrorType.NETWORK` / `PRIVATE_OR_DELETED` / `FORMAT_CHANGED`.
- [ ] Tambah tab/pilihan platform di UI (ikuti pola `FbSaverScreen`): satu kolom link yang sama, platform terdeteksi otomatis dari URL; preview + pilihan kualitas (HD/SD) seperti FB Saver.
- [ ] Verifikasi: unit test per platform dengan fixture HTML asli (satu halaman post publik per platform, disimpan sebagai fixture — jangan fetch live di test); `./gradlew testDebugUnitTest` hijau; lalu uji manual satu link publik asli per platform di HP dan laporkan hasilnya.
- [ ] Referensi cara kerja (dibaca 2027-01-01): X → https://x-downloader.com/en/ ; Threads → https://www.threadsdownloader.com/ ; IG → https://sssinstagram.com/id (halamannya tidak bisa dibuka langsung saat riset — klaim IG dari deskripsi sekunder, WAJIB verifikasi live sebelum dianggap benar).

---

## Instruksi Awal untuk Agen OpenCode
Mulai sekarang dengan **Tahap 7**: baca `AGENTS.md` §6 sampai paham (scope post publik saja, tanpa login), lalu kerjakan checklist Tahap 7 di atas secara berurutan. Tahap 1–6 sudah selesai — jangan diulangi. Kalau ada platform yang mentok login wall saat verifikasi live, laporkan apa adanya, jangan diakali dengan cookie/WebView.