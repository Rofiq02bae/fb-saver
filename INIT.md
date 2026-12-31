
---

### 2. `INIT.md`
File ini berisi rencana kerja bertahap (*step-by-step*) untuk menginspeksi kode Flutter lama, membersihkan struktur lama, membangun proyek Kotlin + Jetpack Compose, menambahkan fitur Status Saver lengkap, hingga menyiapkan *workflow* GitHub Actions.

```markdown
# INIT.md - Rencana Eksekusi Rewrite Flutter ke Kotlin + Jetpack Compose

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

---

## Instruksi Awal untuk Agen OpenCode
Mulai sekarang dengan **Tahap 1**: inspeksi isi folder `lib/`, `pubspec.yaml`, dan `.github/workflows/` (jika ada), lalu rangkum fitur-fitur yang ada pada aplikasi Flutter lama sebelum mulai membuat kerangka proyek Kotlin + Jetpack Compose.