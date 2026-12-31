# FB Saver + Status Saver (Android Native)

Aplikasi Android Native berbasis **Kotlin + Jetpack Compose (Material 3)** yang menggabungkan:

1. **FB Saver** — mengunduh foto, video, Reel, dan album Facebook publik yang Anda miliki atau memiliki izin untuk mengunduhnya (mempertahankan fitur aplikasi Flutter lama).
2. **WhatsApp Status Saver** — menyimpan status foto dan video dari **WhatsApp** dan **WhatsApp Business** ke galeri perangkat.

Proyek ini merupakan hasil *rewrite* dari Flutter menjadi Android Native dengan target APK ringan, hemat RAM, dan akses langsung ke API Android.

## Fitur

### FB Saver
- Input URL Facebook, tombol Tempel, Hapus, dan dukungan Share Intent dari aplikasi lain.
- Deteksi foto, video, Reel, dan album; pratinjau thumbnail, caption, dan ukuran file.
- Pilihan kualitas video HD/SD.
- Progres unduhan real-time (persentase, kecepatan, item album), batal, dan coba lagi.
- Simpan ke galeri album **FB Saver** via MediaStore.
- Riwayat unduhan dengan aksi buka, bagikan, hapus, dan hapus semua.
- Tema terang/gelap otomatis dan seluruh label Bahasa Indonesia.

### WhatsApp Status Saver
- Akses folder `.Statuses` via Storage Access Framework (SAF) untuk WhatsApp Reguler dan WhatsApp Business, dengan izin persisten.
- Tab **Foto**, **Video**, dan **Tersimpan**.
- Grid thumbnail dengan long-press multi-select dan simpan batch.
- Preview layar penuh: gambar zoomable, video diputar dengan ExoPlayer.
- Simpan ke `Pictures/StatusSaver` / `Movies/StatusSaver` via MediaStore.
- Bagikan / repost via `FileProvider` + `Intent.ACTION_SEND`.

## Target Teknis

- Package: `com.app.statussaver`
- Min SDK 24 (Android 7.0), compile/target SDK 35 (Android 15)
- Kotlin, Jetpack Compose Material 3, MVVM + `StateFlow`
- Coil 3 (image + video thumbnail), Media3 ExoPlayer, DocumentFile
- R8/ProGuard aktif untuk release

## Struktur

```text
app/src/main/java/com/app/statussaver/
├── MainActivity.kt
├── data/
│   ├── model/          # StatusModel, FbModels
│   └── repository/     # StatusRepository, FbRepository
├── ui/
│   ├── theme/          # Color, Theme, Type
│   ├── viewmodel/      # StatusViewModel, FbViewModel
│   ├── screens/        # MainScreen, FbSaverScreen, WaStatusScreen, PreviewScreen, HistoryScreen
│   └── components/     # StatusGridItem, PermissionCard, VideoPlayer, ...
└── utils/              # PermissionHelper, FbUrlUtils, Formatters, MediaActions
```

## Build

```bash
./gradlew assembleDebug
./gradlew assembleRelease
```

Workflow otomatis tersedia di `.github/workflows/android-build.yml`.
