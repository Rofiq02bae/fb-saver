# Referensi Blocker Tahap 7 FB Saver (Threads / Instagram / X)

- **Tanggal:** 2027-01-02 (~00:07 WIB)
- **Repo:** `Rofiq02bae/fb-saver` (Kotlin + Jetpack Compose, commit `90fa828`)
- **Scope terkunci:** post PUBLIK saja, **tanpa login/cookies**, **tanpa WebView**, **tanpa API pihak ketiga**
- **Catatan pengujian:** tidak ada fetch URL live Threads/IG/X dari VM selama build APK; seluruh analisis merujuk pada dokumentasi resmi, repositori open-source, dan pengujian fixture lokal.

## Ringkasan Jalur Tanpa Login

| Platform | Jalur Tanpa Login | URL Media Langsung | Catatan / Batas |
| :--- | :--- | :--- | :--- |
| **Threads** (`/share/{kode}`) | Threads oEmbed tokenless (`graph.threads.com/v1.0/oembed`) atau resolusi redirect ke URL kanonis `/@{user}/post/{kode}` / `/t/{kode}` lalu `/embed` | oEmbed: tidak. `/embed`: sebagian post publik | Ketentuan Meta melarang ekstraksi/penyimpanan metadata dari respons oEmbed; `/share/` dapat mengembalikan JS shell ke klien anonim |
| **Instagram** (`/p/`, `/reel/`) | Fallback `GET https://www.instagram.com/p/{shortcode}/embed/captioned/` (serta Instagram oEmbed tokenless) | Kadang ya (`video_url` / `EmbeddedMediaImage`). oEmbed: tidak | Banyak post/Reel tetap menyembunyikan URL video atau mengarah ke login wall; pesan login wall jujur tetap diperlukan |
| **X** (`/status/{id}`) | `GET https://cdn.syndication.twimg.com/tweet-result?id={tweetId}&token={token}&lang=en` | Ya (`mediaDetails[].video_info.variants` dengan `content_type == "video/mp4"`) | Endpoint internal widget embed tanpa SLA; post *age-restricted* umumnya `404`, post privat/dihapus mengembalikan `TweetTombstone` atau `{}` |

## 1. Threads

- **Penyebab saat ini:** `PlatformUrlUtils.parseThreads` hanya menerima path `/@user/post/<kode>` dan `/t/<kode>`, sehingga `/share/<kode>` langsung ditolak `UNSUPPORTED_LINK` sebelum fetch.
- **Tindak lanjut yang aman dalam scope:**
  - Perluas `parseThreads` agar menerima path `/share/<kode>` lalu lakukan resolusi ke URL kanonis bila redirect mengarah ke `/@user/post/<kode>` atau `/t/<kode>`.
  - Pastikan `PlatformNet.fetchHtml` mempertahankan header permintaan secara konsisten di setiap hop redirect.
  - Untuk ekstraksi media, arahkan ke halaman `/embed` dan kenali pesan pembatasan audiens seperti `"This content isn't available to everyone"` untuk menampilkan pesan error yang spesifik.
  - Hindari mengekstrak/menyimpan data dari endpoint resmi oEmbed karena dibatasi ketentuan layanan Meta.
- **Fixture lokal yang disarankan:**
  1. Respons redirect / JS shell dari `/share/<kode>`
  2. Respons `/embed` publik dengan media
  3. Respons pembatasan audiens

## 2. Instagram

- **Penyebab saat ini:** fetch HTML polos ke `instagram.com` hampir selalu berakhir di `/accounts/login` atau `/challenge` (`ig_login_wall.html`).
- **Tindak lanjut yang aman dalam scope:**
  - Tambahkan satu percobaan fallback ke `https://www.instagram.com/p/{shortcode}/embed/captioned/` saat halaman utama mengarah ke login wall.
  - Periksa field `video_url` (termasuk format JSON escape) atau fallback gambar `EmbeddedMediaImage`.
  - Apabila jalur utama dan fallback embed sama-sama gagal atau ikut mengarah ke halaman login, kembalikan pesan error login wall jujur yang sudah ada.
- **Fixture lokal yang disarankan:**
  1. `/embed/captioned/` dengan `video_url`
  2. `/embed/captioned/` hanya dengan `EmbeddedMediaImage`
  3. `/embed/captioned/` yang ikut mengarah ke login wall

## 3. X (Twitter)

- **Penyebab saat ini:** halaman status polos `x.com` mengarah ke `/i/flow/login`, `/login`, atau `/account/access` untuk sesi anonim.
- **Jalur publik widget embed:**
  - Endpoint: `GET https://cdn.syndication.twimg.com/tweet-result?id={tweetId}&token={token}&lang=en`
  - Token dihitung lokal dari `tweetId` (rumus `react-tweet`):
    `((Number(id) / 1e15) * Math.PI).toString(36).replace(/(0+|\.)/g, '')`
  - Di Kotlin/JVM, gunakan konversi `Double` ke basis-36 presisi penuh (bukan `Double.toString()` basis-10 atau `Long.toString(36)` bilangan bulat).
  - Catatan vektor uji: `id = "20"` memiliki prefix 4 digit `6dq1`; cocokkan hasil penuh di lokal dengan `node -e "console.log(((Number('20') / 1e15) * Math.PI).toString(36).replace(/(0+|\.)/g, ''))"`.
  - Media video dibaca dari `mediaDetails[].video_info.variants` dengan filter `content_type == "video/mp4"` dan pemilihan `bitrate` tertinggi; cek `quoted_tweet.mediaDetails` bila post utama tidak memiliki media.
  - Status `404`, JSON kosong `{}`, atau `__typename == "TweetTombstone"` dipetakan ke error jujur bahwa post tidak tersedia, privat, dibatasi usia, atau telah dihapus.
  - Proxy pihak ketiga (misalnya `api.fxtwitter.com`) **tidak dipakai** karena melanggar scope Tahap 7.
- **Fixture lokal yang disarankan:**
  1. `x_syndication_video.json` (multi-bitrate MP4 + HLS `.m3u8`)
  2. `x_syndication_quoted_video.json` (`quoted_tweet` berisi video/GIF MP4 `bitrate: 0`)
  3. `x_syndication_tombstone.json` (`__typename: "TweetTombstone"`)
  4. `x_syndication_empty.json` (`{}`)

## Urutan Prioritas Implementasi

1. **X (`XRepository`):** integrasikan `cdn.syndication.twimg.com/tweet-result` dengan `XSyndicationToken` dan `XSyndicationParser`, lalu jalankan unit test fixture lokal.
2. **Threads (`PlatformUrlUtils` + `ThreadsRepository`):** terima `/share/<kode>`, audit perilaku redirect `PlatformNet.fetchHtml`, dan siapkan fixture `/embed` serta pesan pembatasan audiens.
3. **Instagram (`IgRepository`):** tambahkan satu fallback `/p/{shortcode}/embed/captioned/` sebelum mengembalikan error login wall.

## Checklist Verifikasi Sebelum Uji HP

- [ ] `XSyndicationToken.getToken("20")` cocok karakter-per-karakter dengan output `node -e` lokal
- [ ] Seluruh unit test fixture X lulus tanpa koneksi jaringan
- [ ] Tidak ada cookie, WebView, atau API pihak ketiga yang ditambahkan
- [ ] Uji lapangan di HP memakai satu link publik non-sensitif per platform setelah build selesai
