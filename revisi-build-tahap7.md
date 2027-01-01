# Revisi Build Tahap 7 — FB Saver (Threads / Instagram / X)

Tanggal: 2027-01-02. Repo: `Rofiq02bae/fb-saver`, Kotlin + Jetpack Compose.
Mulai dari main terbaru (saat revisi ini ditulis: `90fa828`). Jangan ulangi Tahap 1–6.

## Latar: 3 blocker dari tes HP (2027-01-02 ~00:07 WIB)

1. **Threads** — link share `threads.com/share/<kode>` ditolak validator sebelum
   fetch (`PlatformUrlUtils.parseThreads` hanya terima `/@user/post/` dan `/t/`).
   Error: "Tautan Threads ini belum didukung."
2. **Instagram** — link post/Reel publik kena login wall (`/accounts/login` /
   `/challenge`), dilempar error "memerlukan login".
3. **X** — link status kena login wall (`/i/flow/login`, `/login`,
   `/account/access`), error yang sama.

Akar: fetch HTML polos tanpa sesi ke IG/X/Threads mentok di tembok login.
Facebook tidak bermasalah (halaman publik masih dilayani dengan desktop headers).

## Scope yang tetap dikunci (keputusan user, tidak boleh diubah)

- Hanya post PUBLIK. Tanpa login / session cookie / kredensial apa pun.
- Tanpa WebView. Tanpa API pihak ketiga / API key downloader / proxy downloader.
- Konten privat / dihapus / dibatasi usia → error jujur (`PRIVATE_OR_DELETED`),
  jangan diakali.
- Tanpa iklan, tanpa langganan, tanpa akun. Tanpa library berat baru.
- Satu repository per platform (cerminan `FbRepository`), pakai ulang
  `DownloadService`, `HistoryStorageService`, dan taksonomi error `FbErrorType`.
- Fetch halaman WAJIB pakai desktop headers (`FbRepository.defaultHeaders`).
  Mobile UA hanya untuk download file langsung dari CDN.

## Revisi 1 — X: pakai endpoint syndication X (prioritas pertama)

Alasan: halaman tweet polos sudah tidak bisa di-fetch tanpa login. Pengganti yang
masih dalam scope: endpoint embed milik X sendiri (first-party, tanpa auth,
tanpa cookie, token dihitung lokal). **Ini mengubah metode X di AGENTS.md §6.3**
(dari "fetch halaman tweet + JSON tertanam" menjadi endpoint syndication) —
perubahan ini sudah disetujui user lewat referensi yang ia berikan; update
AGENTS.md §6.3 di repo agar cocok dengan implementasi.

- Endpoint: `GET https://cdn.syndication.twimg.com/tweet-result?id={tweetId}&token={token}&lang=en`
- Token dihitung lokal dari `tweetId`, rumus `react-tweet`:
  `((Number(id) / 1e15) * Math.PI).toString(36).replace(/(0+|\.)/g, '')`
- Di Kotlin/JVM: konversi `Double` ke basis-36 presisi penuh (digit terpendek yang
  kembali membulat ke nilai bit Double yang sama) — BUKAN `Double.toString()`
  basis-10, BUKAN `Long.toString(36)` bilangan bulat.
- Vektor uji: `id = "20"` → token `6dq1a2xwd93` (prefix `6dq1`). Cocokkan
  karakter-per-karakter dengan
  `node -e "console.log(((Number('20') / 1e15) * Math.PI).toString(36).replace(/(0+|\.)/g, ''))"`.
- Referensi implementasi (disediakan user, sesuaikan package ke
  `com.app.statussaver`):
  - `XSyndicationToken.kt` — hitung token, validasi ID numerik, maks 40 digit.
  - `XSyndicationParser.kt` — parse JSON `org.json` (sudah tersedia di Android,
    tanpa dependensi baru).
  - Media video: `mediaDetails[].video_info.variants`, filter
    `content_type == "video/mp4"`, pilih `bitrate` tertinggi; abaikan HLS
    (`.m3u8`). Cek `quoted_tweet.mediaDetails` bila post utama tidak punya media
    (GIF: varian MP4 dengan `bitrate: 0`).
  - `404`, JSON kosong `{}`, atau `__typename == "TweetTombstone"` → error jujur
    post tidak tersedia / privat / dibatasi usia / dihapus.
- Integrasi: `XRepository.extractMedia` memakai jalur syndication ini sebagai
  pengganti fetch halaman tweet. Foto (bukan video) tetap dari `media_url_https`
  bila tersedia di respons.
- DILARANG: proxy pihak ketiga (misal `api.fxtwitter.com`) — di luar scope.
- Fixture lokal (disediakan user, tanpa koneksi jaringan):
  `x_syndication_video.json` (multi-bitrate MP4 + HLS), `x_syndication_quoted_video.json`
  (GIF MP4 `bitrate: 0`), `x_syndication_tombstone.json`, `x_syndication_empty.json`.

## Revisi 2 — Threads: terima link `/share/`, lalu `/embed`

- Perluas `PlatformUrlUtils.parseThreads` agar menerima path `/share/<kode>`.
- Resolusi: `PlatformNet.fetchHtml` sudah mengikuti redirect (maks 8 hop) dengan
  desktop headers yang dipertahankan tiap hop — pastikan perilaku ini tetap
  terjaga. Bila redirect mengarah ke URL kanonis `/@user/post/<kode>` atau
  `/t/<kode>`, lanjutkan ekstraksi seperti biasa.
- Bila halaman share yang kembali adalah JS shell tanpa media, coba halaman
  `/embed` dari URL kanonis tersebut dan ekstrak media dari sana.
- Kenali pesan pembatasan audiens (`"This content isn't available to everyone"`)
  dan tampilkan error spesifik, bukan error generik.
- DILARANG: mengekstrak / menyimpan data dari endpoint resmi oEmbed
  (`graph.threads.com/v1.0/oembed`) — dibatasi ketentuan layanan Meta.
- Fixture lokal yang disiapkan: (1) respons redirect / JS shell dari `/share/`,
  (2) respons `/embed` publik berisi media, (3) respons pembatasan audiens.

## Revisi 3 — Instagram: fallback halaman embed

- Saat fetch halaman utama mengarah ke login wall, coba SATU fallback:
  `GET https://www.instagram.com/p/{shortcode}/embed/captioned/`
  (untuk Reel, varian analognya `/reel/{shortcode}/embed/captioned/`).
- Periksa field `video_url` (termasuk format JSON escape) atau fallback gambar
  `EmbeddedMediaImage`.
- Bila jalur utama DAN fallback embed sama-sama gagal atau ikut mengarah ke
  halaman login → kembalikan pesan error login wall jujur yang sudah ada
  (`PRIVATE_OR_DELETED`). Jangan retry berkali-kali.
- Fixture lokal yang disiapkan: (1) `/embed/captioned/` dengan `video_url`,
  (2) `/embed/captioned/` hanya dengan `EmbeddedMediaImage`,
  (3) `/embed/captioned/` yang ikut mengarah ke login wall.

## Urutan pengerjaan

1. X (`XRepository` + `XSyndicationToken` + `XSyndicationParser`) + unit test fixture.
2. Threads (`PlatformUrlUtils` + `ThreadsRepository`) + fixture `/embed` dan pesan audiens.
3. Instagram (`IgRepository` fallback embed) + fixture.

## Verifikasi sebelum selesai

- [ ] `XSyndicationToken.getToken("20")` sama karakter-per-karakter dengan output `node -e` (`6dq1a2xwd93`).
- [ ] Seluruh unit test fixture (X, Threads, IG) lulus TANPA koneksi jaringan.
- [ ] `./gradlew testDebugUnitTest` hijau.
- [ ] Tidak ada cookie, WebView, API pihak ketiga, atau dependensi baru yang ditambahkan.
- [ ] AGENTS.md §6.3 di repo diperbarui: metode X menjadi endpoint syndication.
- [ ] Uji lapangan di HP memakai satu link publik non-sensitif per platform setelah build selesai, dan laporkan hasilnya per platform (berhasil / masih kena login wall).
- [ ] Bila satu platform tetap mentok di login wall setelah semua jalur dalam scope dicoba, laporkan apa adanya — jangan diakali dengan login/cookie/WebView.
