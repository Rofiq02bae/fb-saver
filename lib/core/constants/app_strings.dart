class AppStrings {
  AppStrings._();

  // App
  static const appName = 'FB Saver';
  static const albumName = 'FB Saver';

  // Navigation
  static const navHome = 'Beranda';
  static const navHistory = 'Riwayat';

  // Legal / Ethical notice
  static const ownershipNotice =
      'Only download content you own or have permission to download.';
  static const ownershipNoticeId =
      'Hanya unduh konten yang Anda miliki atau yang Anda memiliki izin untuk mengunduhnya.';

  // Home screen
  static const homeSubtitle = 'Unduh foto, video, dan Reel Facebook publik';
  static const urlHint = 'Tempel tautan postingan Facebook di sini...';
  static const pasteButton = 'Tempel';
  static const clearButton = 'Hapus';
  static const fetchPreviewButton = 'Cek Tautan';
  static const downloadButton = 'Unduh';
  static const downloadAllButton = 'Unduh Semua';
  static const retryButton = 'Coba Lagi';
  static const cancelButton = 'Batal';
  static const qualityLabel = 'Kualitas Video';
  static const qualityHd = 'HD';
  static const qualitySd = 'SD';
  static const hdUnavailable = 'HD tidak tersedia';
  static const albumPhotosCount = 'foto dalam album';
  static const openGalleryButton = 'Buka Galeri';

  // Media types
  static const typePhoto = 'Foto';
  static const typeVideo = 'Video';
  static const typeReel = 'Reel';
  static const typeAlbum = 'Album';

  // States
  static const fetchingPreview = 'Mengambil informasi media...';
  static const downloading = 'Mengunduh...';
  static const savingToGallery = 'Menyimpan ke galeri...';
  static const downloadSuccess = 'Berhasil disimpan ke Galeri!';
  static const downloadSuccessAlbum = 'Semua foto berhasil disimpan ke Galeri!';
  static const downloadFailed = 'Unduhan gagal';
  static const clipboardEmpty = 'Papan klip kosong';
  static const permissionDenied =
      'Izin penyimpanan ke galeri ditolak. Silakan aktifkan izin di Pengaturan.';
  static const unknownSize = 'Ukuran tidak diketahui';
  static const noCaption = 'Tanpa keterangan';
  static const sharedLinkReceived = 'Tautan dari aplikasi lain berhasil dimuat';

  // History screen
  static const historyTitle = 'Riwayat Unduhan';
  static const historyEmptyTitle = 'Belum ada unduhan';
  static const historyEmptySubtitle =
      'Foto dan video yang Anda unduh akan muncul di sini.';
  static const deleteHistoryTitle = 'Hapus dari Riwayat?';
  static const deleteHistoryContent =
      'File di galeri tidak akan terhapus jika hanya dihapus dari riwayat.';
  static const deleteAction = 'Hapus';
  static const shareAction = 'Bagikan';
  static const openAction = 'Buka';
  static const fileNotFound = 'File lokal tidak ditemukan atau telah dipindahkan.';
  static const clearAllHistory = 'Hapus Semua';
  static const clearAllHistoryContent =
      'Hapus seluruh daftar riwayat unduhan? File di galeri tetap aman.';
  static const itemOptionsHint = 'Ketuk untuk membuka • Tekan lama untuk opsi';
  static const deletedFromHistory = 'Dihapus dari riwayat';

  // Error messages
  static const errInvalidLink =
      'Tautan tidak valid. Masukkan tautan postingan Facebook yang benar.';
  static const errUnsupportedLink =
      'Tautan ini belum didukung. Gunakan tautan foto, video, Reel, atau album publik Facebook.';
  static const errPrivateOrDeleted =
      'Postingan ini bersifat pribadi, hanya untuk teman, memerlukan login, atau sudah dihapus.';
  static const errNetwork =
      'Terjadi gangguan jaringan. Periksa koneksi internet Anda dan coba lagi.';
  static const errFormatChanged =
      'Facebook mengubah format halamannya, coba lagi nanti.';
  static const errStorageSave =
      'Gagal menyimpan file ke galeri perangkat.';
  static const errUnknown =
      'Terjadi kesalahan yang tidak terduga. Silakan coba lagi.';
}
