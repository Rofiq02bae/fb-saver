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

## 5. Aturan Teknis Fitur "Save for 48 Hours" (Temporary Cache)
- **Direktori Penyimpanan Sementara:** Gunakan `File(context.filesDir, "temp_statuses")` agar file tidak membanjiri Galeri publik (`MediaStore`) sebelum pengguna menekan tombol Simpan Permanen.
- **Background Scheduler:** Wajib menggunakan `androidx.work:work-runtime-ktx` (`CoroutineWorker` + `PeriodicWorkRequest`, interval 2 jam) untuk menyalin file baru dari SAF `.Statuses` dan menghapus file yang sudah berumur `> 48 jam` (`48 * 60 * 60 * 1000L` berdasarkan `file.lastModified()`).
- **Preferensi Pengguna:** Simpan status aktif/nonaktif toggle menggunakan `DataStore Preferences` atau `SharedPreferences` ringan.
- **Deduplikasi:** Saat menggabungkan status dari SAF `.Statuses` dan `temp_statuses` di `StatusRepository`, hindari duplikat berdasarkan nama file (`fileName`) dan utamakan sumber SAF jika keduanya masih ada.

## 6. Fitur Multi-Platform Saver: Threads, Instagram, X (post PUBLIK saja)
Status: direncanakan 2027-01-01. Rewrite Kotlin (Tahap 1–6) SUDAH selesai 2026-12-31 — jangan ulangi tahap itu. Kerja berikutnya adalah Tahap 7 di `INIT.md`.

### 6.1 Scope yang dikunci (keputusan user 2027-01-01)
- **Hanya post publik.** Foto, video, Reel, carousel (IG), video/GIF (X), video/foto (Threads) dari post yang bisa dilihat tanpa login.
- **DILARANG:** login / session cookie / kredensial apa pun, konten akun privat, konten yang dihapus/dibatasi, dan IG Story (di luar scope "post publik").
- Kalau halaman mengembalikan login wall / privat / dihapus → lempar error yang jelas (`PRIVATE_OR_DELETED`), JANGAN diakali dengan cookie, WebView login, atau API pihak ketiga.
- Motivasi user: muak dengan aplikasi saver di Play Store yang penuh iklan + langganan — aplikasi ini harus tetap tanpa iklan, tanpa langganan, tanpa akun.
- Hanya download konten yang dimiliki user atau yang ia punya izin untuk mengunduh (aturan yang sama seperti FB Saver).

### 6.2 Referensi cara kerja (situs web, dibaca 2027-01-01)
- **X — https://x-downloader.com/en/:** tempel link video X → MP4, kualitas asli sampai Full HD/4K, tanpa signup; file di-stream langsung dari CDN X, tanpa re-encode; akun privat tidak bisa (butuh ekstensi browser mereka — di luar scope).
- **Threads — https://www.threadsdownloader.com/:** hanya post publik; tempel link → "Load Videos" → pilihan MP4/JPEG sesuai yang tersedia di post; tidak membypass privasi akun.
- **Instagram — https://sssinstagram.com/id:** tempel link post publik (video, Reel, foto, carousel) → preview → simpan; video MP4 sampai 1080p, foto resolusi penuh, carousel semua slide sekaligus; tanpa login, akun privat tidak terjangkau. CATATAN: halaman sssinstagram.com tidak bisa dibuka langsung saat riset (domain diblokir di tool baca), jadi klaim di atas diambil dari deskripsi sekunder (hasil pencarian) — metode IG di bawah ini WAJIB diverifikasi dulu terhadap satu post publik asli sebelum dianggap benar.

### 6.3 Aturan ekstraksi per platform (ikuti pola `FbRepository.kt`)
- **Aturan header yang sama seperti fix FB (`ad939c9`):** fetch halaman post WAJIB pakai desktop headers (`DESKTOP_USER_AGENT` Chrome 131 + `Accept`, `Accept-Language`, `Sec-Fetch-*` di `FbRepository.defaultHeaders`). JANGAN PERNAH pakai mobile UA untuk fetch halaman — Facebook membuktikan mobile UA dibalas HTTP 400. Mobile UA hanya boleh untuk download file langsung dari CDN (seperti `downloadSingleFile` sekarang).
- **X (`XRepository`):** gunakan endpoint embed first-party milik X tanpa login/cookie: `GET https://cdn.syndication.twimg.com/tweet-result?id={tweetId}&token={token}&lang=en` (tetap dengan desktop headers). Token dihitung lokal dari `tweetId` mengikuti rumus `react-tweet`: `((Number(id) / 1e15) * Math.PI).toString(36).replace(/(0+|\.)/g, '')` dengan konversi basis-36 presisi penuh IEEE-754 (contoh vektor: `20` → `6dq1a2xwd93`). Ambil varian video dari `mediaDetails[].video_info.variants` (filter `content_type == "video/mp4"`, pilih bitrate tertinggi, abaikan HLS `.m3u8`); cek `quoted_tweet.mediaDetails` bila post utama tidak punya media; GIF diperlakukan sebagai video (varian MP4-nya); foto dari `media_url_https` resolusi penuh (`?name=orig`). `404`, JSON kosong `{}`, atau `__typename == "TweetTombstone"` dipetakan ke `PRIVATE_OR_DELETED` (post tidak tersedia / privat / dibatasi usia / dihapus). DILARANG memakai proxy/API pihak ketiga (mis. `api.fxtwitter.com`).
- **Threads (`ThreadsRepository`):** fetch halaman post `threads.net` dengan desktop headers; ambil media dari JSON yang tertanam di halaman (data post: `video_url` / daftar gambar); sediakan pilihan MP4 dan JPEG; post tanpa media → error `FORMAT_CHANGED` yang jelas.
- **Instagram (`IgRepository`):** fetch halaman post dengan desktop headers; baca OG meta (`og:video`, `og:image`) + JSON yang tertanam (`video_url`, `display_url`, carousel `edges` — semua slide berurutan). IG paling agresif soal login wall: kalau HTML yang kembali adalah halaman login / kosong tanpa media, itu `PRIVATE_OR_DELETED`, bukan `FORMAT_CHANGED` — jangan di-retry berkali-kali.
- **Arsitektur:** satu repository per platform (cerminan `FbRepository`), dipakai ulang: `DownloadService` (download + progres + cancel), `HistoryStorageService` (riwayat), taksonomi error `FbErrorType` yang sama (`NETWORK` / `PRIVATE_OR_DELETED` / `FORMAT_CHANGED`). Deteksi platform + jenis media di `FbUrlUtils` (diperluas) atau `PlatformUrlUtils` baru — jangan tulis validator kedua.
- **DILARANG:** WebView, API pihak ketiga / API key downloader, login/cookie, dan library berat baru. Semua ekstraksi on-device, tanpa server perantara.
- **Verifikasi sebelum selesai:** unit test per platform dengan fixture HTML asli (satu halaman post publik per platform, disimpan sebagai fixture — jangan fetch live di test); `./gradlew testDebugUnitTest` hijau; lalu uji manual satu link publik asli per platform di HP dan laporkan hasilnya.
