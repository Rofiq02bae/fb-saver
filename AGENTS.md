# AGENTS.md - Panduan Rewrite Flutter ke Kotlin Native & Jetpack Compose

## 1. Konteks & Tujuan Migrasi
- **Misi Utama:** Melakukan *rewrite* (penulisan ulang) dari aplikasi Flutter lama yang ada di repositori ini menjadi aplikasi **Android Native (Kotlin + Jetpack Compose)** agar jauh lebih ringan (target APK < 6 MB), hemat RAM, dan memiliki akses langsung ke API sistem Android tanpa plugin pihak ketiga.
- **Target SDK:** Min SDK 24 (Android 7.0), Compile/Target SDK 35 (Android 15).
- **Arsitektur:** MVVM (Model-View-ViewModel) dengan Unidirectional Data Flow (`StateFlow` + Jetpack Compose).

## 2. Aturan Teknis & Standar Kode (WAJIB)
1. **UI & Komponen:**
   - Gunakan **Jetpack Compose** dengan **Material 3** (`androidx.compose.material3`).
   - Dilarang menggunakan XML layout kecuali untuk konfigurasi manifest, tema dasar, dan `file_paths.xml` (`FileProvider`).
2. **Optimasi Ukuran APK (Lightness First):**
   - Aktifkan `isMinifyEnabled = true` dan `isShrinkResources = true` pada `buildTypes.release` di `app/build.gradle.kts` menggunakan ProGuard/R8.
   - Hindari library berat; gunakan library resmi yang efisien:
     - `androidx.documentfile:documentfile` (pembacaan folder SAF).
     - `io.coil-kt.coil3:coil-compose` & `coil-video` (thumbnail foto & frame video).
     - `androidx.media3:media3-exoplayer` & `media3-ui` (pemutar video status).
3. **Fitur Inti: WhatsApp Status Saver (Android 11+ Scoped Storage):**
   - **Akses Folder (SAF):** Wajib menggunakan `Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)` dengan `DocumentsContract.EXTRA_INITIAL_URI` dan menyimpan izin secara permanen via `contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)`.
   - **Dukungan Multi-Akun:** Dukung dua jalur folder:
     - WhatsApp Reguler: `primary:Android%2Fmedia%2Fcom.whatsapp%2FWhatsApp%2FMedia%2F.Statuses`
     - WhatsApp Business: `primary:Android%2Fmedia%2Fcom.whatsapp.w4b%2FWhatsApp%20Business%2FMedia%2F.Statuses`
   - **Filter File:** Abaikan `.nomedia`; hanya proses `.jpg`, `.jpeg`, `.png`, `.webp`, dan `.mp4`.
   - **Simpan ke Galeri:** Wajib menggunakan `MediaStore.Images` dan `MediaStore.Video` (`RELATIVE_PATH = Pictures/StatusSaver` atau `Movies/StatusSaver`) agar file tersimpan tanpa meminta izin `WRITE_EXTERNAL_STORAGE`.
4. **CI/CD GitHub Actions:**
   - Pastikan Gradle Wrapper (`gradlew`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`) tersedia dan valid di root repo agar workflow GitHub Actions dapat berjalan otomatis tanpa error.

## 3. Struktur Proyek Android Target
```text
├── .github/workflows/
│   └── android-build.yml          # Workflow build APK otomatis
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/xml/file_paths.xml # Untuk FileProvider (fitur Share/Repost)
│       └── java/com/app/statussaver/
│           ├── MainActivity.kt
│           ├── data/
│           │   ├── model/         # StatusModel, WhatsAppSource
│           │   └── repository/    # StatusRepository (SAF & MediaStore)
│           ├── ui/
│           │   ├── theme/         # Color, Theme, Type (Material 3)
│           │   ├── viewmodel/     # StatusViewModel
│           │   ├── screens/       # MainScreen, PreviewScreen
│           │   └── components/    # StatusGridItem, PermissionCard, VideoPlayer
│           └── utils/
│               └── PermissionHelper.kt
├── build.gradle.kts
└── settings.gradle.kts
