# 🤖 Multi AI WebView — Apk Multi Manager

**Semua AI dalam 1 aplikasi Android, tiap akun sesinya terpisah.**

Aplikasi Android (Kotlin) untuk membuka banyak layanan AI web dalam satu APK,
masing-masing sebagai **profil/agent terpisah** dengan sesi login sendiri.
Tidak perlu lagi buka-tutup browser buat ganti akun.

---

## ⬇️ Download Latest

### 👉 [Download APK versi terbaru (Latest Release)](https://github.com/henarimualimin/Apk-Multi-Manager-New/releases/latest)

Semua versi: [halaman Releases](https://github.com/henarimualimin/Apk-Multi-Manager-New/releases)

- Versi terbaru: **v1.8.7** · ukuran ±2,8 MB · Android 8 ke atas (minSdk 26)
- File: `Multi-AI-WebView.apk`
- SHA-256 v1.8.7: `5741c9f2641dee1eef8cde133ab5707af52b0dcfe2d0adea27405e476965ea28`

---


## 📣 Baru di v1.8.7

- **Bubble pengumuman mengambang** yang bisa digeser, dengan tombol silang untuk menyembunyikannya sementara; bubble muncul lagi saat aplikasi dibuka kembali.
- **Pengumuman online** diperbarui dari `announcement.json`, jadi info terbaru bisa tampil tanpa update APK.
- **Cek update sederhana** saat aplikasi dibuka: bila ada release lebih baru, muncul tawaran download. Install menimpa versi lama, profil dan sesi login tetap aman.
- Ukuran APK lebih ringan, sekitar 2,8 MB.

## 📖 Tutorial

### 1. Cara instal APK

1. Buka menu **Download Latest** di atas, unduh `Multi-AI-WebView.apk`.
2. Ketuk file APK → izinkan **"Instal aplikasi tidak dikenal"** untuk
   aplikasi yang membuka file-nya (File Manager/WhatsApp) → **Instal**.
3. Update dari versi sebelumnya tinggal instal timpa, profil & sesi login
   tetap aman, tidak perlu hapus aplikasi lama.

---

## ✨ Fitur

- **Preset Add Profile** bisa digeser horizontal: **Muse paling kiri/pertama**,
  lalu ChatGPT, Claude, Gemini, Grok, Perplexity, DeepSeek.
  Layanan lain tetap bisa ditambah manual dengan nama + URL bebas.
- **Sesi login benar-benar terpisah per profil** (multi-profile WebView):
  2 akun ChatGPT / 2 akun Muse tidak tercampur, tidak saling logout,
  walau URL-nya sama.
- **Pindah profil TIDAK refresh** — halaman, posisi scroll, dan isian yang
  belum terkirim tetap utuh.
- **Sakelar ON/OFF per profil** (ON hijau / OFF merah) buat hemat RAM:
  profil dimatikan dibebaskan dari memori, tapi sesi login tetap tersimpan.
- **Proxy opsional per profil** (baru di v1.8): format `host:port` atau
  `host:port:user:password`, support **sticky session**, tiap profil bisa
  beda IP dan setting-nya tidak bentrok. Bawaan mati/kosong — yang mau
  pakai isi sendiri sesuai kebutuhan, yang tidak mau dibiarkan kosong saja.
  Password proxy tersimpan lokal di HP dan tampil bertopeng `••••`.
- **Menu di kiri**: tombol ☰ membuka panel daftar profil, layar utama
  WebView full dengan bar atas tipis (back, refresh, menu profil).
- **Tema hitam + biru** premium, logo **HM + robot Android** di launcher
  dan header panel menu.
- ⭐ **Fitur unggulan v1.8.5 — bisa upload semua file, gambar & media:**
  tombol upload/lampiran di situs mana pun di dalam aplikasi sekarang
  membuka menu **"Upload dari mana?"** dengan pilihan
  **🖼️ Galeri / Foto bawaan** paling atas (juga Galeri/Video dan
  Audio/Musik sesuai tipe yang diminta situs), **📁 File Manager /
  Semua file**, dan **kamera foto/video + perekam suara**.
  Semua bentuk file bisa diupload: **gambar, video, audio, dokumen,
  zip, dan tipe file lain apa pun**, pilih satu atau
  **banyak file sekaligus**. Batal memilih tidak macet — tombol
  upload bisa ditekan lagi.
- ⭐ **Bisa menyimpan & download media** (sejak v1.8.3):
  download video, gambar, audio, dan file dari dalam aplikasi —
  termasuk video dari Muse — sekarang benar-benar tersimpan di HP:
  **video ke folder Movies**, **gambar ke Pictures**,
  **audio ke Music**, **file lain ke Download**, dan langsung muncul
  di **Galeri**. Ada notifikasi progres dan notifikasi selesai yang
  bisa diketuk untuk membuka file-nya. Tahan lama gambar di halaman
  juga bisa **Simpan gambar ke Pictures**.
- **Add Profile bebas, tidak lemot** — tambah profil sebanyak yang kamu
  mau, gunakan secukupnya saja menyesuaikan RAM kalian; profil yang
  sedang tidak dipakai tinggal di-OFF-kan.
- Semua data profil & sesi login tersimpan persisten di HP, tidak hilang
  saat aplikasi ditutup, kecuali kamu sendiri yang logout/hapus.

### 2. Tambah profil & login

1. Tekan **☰** di kiri atas, lalu **＋ Add Profile**.
2. Pilih preset — **Muse paling kiri/pertama**, lalu ChatGPT, Claude,
   Gemini, Grok, Perplexity, DeepSeek (deretannya bisa digeser) — atau
   isi **nama bebas + URL tujuan** untuk layanan apa pun, lalu pilih ikon
   profil (deretan ikon juga bisa digeser).
3. Tekan **Done** — profil dibuat dan langsung membuka URL tersebut.
4. **Login resmi** seperti di Chrome (email + password / kode email).
   Sesi login tersimpan di profil itu saja dan tidak tercampur profil lain,
   walau layanannya sama. Satu layanan boleh ditambah berkali-kali dengan
   akun berbeda, misalnya 2 profil ChatGPT dan 2 profil Muse.
5. Pindah profil lewat panel **☰** — halaman **tidak refresh**, posisi
   scroll dan isian yang belum terkirim tetap utuh.
6. Menu **⋮** tiap profil: buka/forward/refresh/halaman awal, edit nama &
   ikon, **🌐 Proxy**, logout/bersihkan sesi profil itu saja, hapus agent.

### 3. Sakelar ON/OFF (hemat RAM)

- Tiap profil di panel menu punya sakelar: **ON hijau** = profil hidup di
  memori, **OFF merah** = profil dimatikan dan dibebaskan dari RAM.
- Mematikan profil **bukan logout** — sesi login tetap tersimpan.
  Menyalakan lagi membuka halaman terakhirnya, langsung dalam keadaan login.
- Add Profile bebas, aplikasinya tidak lemot — buat profil sebanyak yang
  kamu mau, gunakan yang ON secukupnya saja menyesuaikan RAM kalian,
  sisanya OFF.

### 4. Proxy per profil (opsional)

Buka **⋮** di profil → **🌐 Proxy**, isi satu baris:

- `host:port` — proxy HTTP tanpa login
- `host:port:user:password` — proxy HTTP dengan login (sticky session:
  isi persis dari penyedia proxy, session ID di user-nya nempel, IP
  keluarnya tetap selama session sama)
- Kosongkan untuk **tanpa proxy** (mematikan proxy profil itu)

Setelah disimpan, profil itu saja dimuat ulang supaya proxy berlaku.
Profil lain tidak di-refresh.

### 5. Download video, gambar & file

Klik download/simpan di situs mana pun di dalam aplikasi, file-nya
tersimpan otomatis sesuai jenisnya:

- **Video** → folder **Movies**, langsung muncul di Galeri
- **Gambar** → folder **Pictures**, langsung muncul di Galeri
  (tahan lama gambar di halaman → **Simpan gambar ke Pictures**)
- **Audio** → folder **Music**
- **File lain** → folder **Download**

Download memakai sesi login dan proxy profil yang sedang kamu pakai,
jadi file dari akun profil itu tidak tercampur profil lain. Ada
notifikasi progres dan notifikasi selesai yang menyebut folder
tujuannya. Di Android 10 ke atas tidak perlu izin penyimpanan;
izin notifikasi (Android 13+) hanya buat menampilkan notifikasinya.

### 6. Upload gambar, media & file

Tekan tombol upload/lampiran di situs mana pun di dalam aplikasi
(mis. lampiran di Muse), menu **"Upload dari mana?"** akan muncul:

- **🖼️ Galeri / Foto bawaan** — selalu pilihan pertama, membuka
  aplikasi Galeri bawaan HP (juga ada Galeri/Video dan Audio/Musik
  sesuai tipe yang diterima situs).
- **📁 File Manager / Semua file** — untuk **dokumen, zip, atau
  file apa pun** lainnya.
- **📷 Kamera foto, 📹 kamera video, dan 🎙️ perekam suara**
  langsung, sesuai jenis file yang diminta situs.
- Situs yang mendukung **banyak file** bisa dipilih sekaligus.
- Batal memilih tidak masalah, tekan upload lagi menunya muncul lagi.
- Izin penyimpanan hanya diminta sekali di Android 12 ke bawah;
  Android 13 ke atas memakai pemilih foto/file bawaan tanpa izin media.

## ⚠️ Batas jujur (baca dulu)

- **Proxy:** Android tidak menyediakan proxy per WebView/per profil —
  proxy WebView itu global satu proses aplikasi. Jadi aplikasi menerapkan
  cara terbaik yang jujur: proxy yang terpasang **selalu mengikuti profil
  yang sedang aktif**; pindah profil, proxy otomatis ganti mengikuti
  setting profil tujuan. Profil yang sedang kamu buka selalu memakai
  proxy-nya sendiri dan setting antar profil tidak bentrok. Konsekuensinya,
  trafik latar halaman profil lain yang tetap hidup mengikuti proxy profil
  aktif — matikan profil latar dengan sakelar OFF bila tidak diinginkan.
- **SOCKS5 belum didukung** (batasan WebView Android). Yang didukung
  proxy HTTP/HTTPS. Kalau proxy-mu ada mode HTTP, pakai itu.
- **Sesi terpisah** butuh Android System WebView/Chrome versi modern.
  Pastikan terupdate dari Play Store, kalau tidak sesi antar profil bisa
  tercampur.
- Ini WebView Android, bukan Chrome penuh. Sebagian layanan (terutama
  **Login dengan Google**) kadang menolak login di WebView; kalau itu
  terjadi, pakai login **email + password / kode email**.

## 🛠️ Build dari source

Proyek Kotlin satu Activity:
`app/src/main/java/com/rogi/multiwebview/MainActivity.kt`
(package `com.rogi.multiwebview`, minSdk 26, targetSdk 34).

- Build normal: buka di Android Studio (file Gradle disertakan).
- Build manual tanpa Gradle: `./build-manual.sh`
  (butuh JDK 17, Android SDK build-tools 34, kotlinc, androidx.webkit).
- Catatan: file ikon PNG (mipmap/logo) dan APK hasil build tidak ikut di
  repo ini; APK siap instal ada di menu **Download** di atas.

## 👤 Build by @henarimualimin

- Facebook: https://www.facebook.com/share/18ooJxCM6Z/
- GitHub: https://github.com/henarimualimin
- Telegram: https://t.me/airdropdiggerid
