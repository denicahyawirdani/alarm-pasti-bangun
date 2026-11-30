# Pemberitahuan pihak ketiga

Kode Pasti Bangun memakai lisensi di [`LICENSE`](LICENSE). Komponen di bawah ini **bukan** milik pemilik repo ini dan tetap memakai lisensinya sendiri.

## Font

Kedua font dimasukkan ke dalam aplikasi (`app/src/main/res/font/`) sebagai berkas aslinya dari repositori Google Fonts, tanpa diubah. Teks lisensinya ikut dikemas di dalam APK (`app/src/main/assets/licenses/`) dan ada di repo ini.

| Font | Hak cipta | Lisensi |
| --- | --- | --- |
| **Pixelify Sans** | Copyright 2021 The Pixelify Sans Project Authors (https://github.com/eifetx/Pixelify-Sans) | SIL Open Font License 1.1 ([teks](app/src/main/assets/licenses/OFL-PixelifySans.txt)) |
| **Press Start 2P** | Copyright 2012 The Press Start 2P Project Authors (cody@zone38.net), with Reserved Font Name "Press Start 2P" | SIL Open Font License 1.1 ([teks](app/src/main/assets/licenses/OFL-PressStart2P.txt)) |

Ringkas (bukan nasihat hukum; yang berlaku adalah teks lisensinya):

- **Boleh:** memakai font di aplikasi (gratis maupun berbayar), menyertakannya di dalam APK, membagikannya, dan mengubahnya.
- **Syarat:** setiap salinan font yang dibagikan harus menyertakan pemberitahuan hak cipta dan teks lisensi OFL; font tidak boleh dijual berdiri sendiri; font yang kamu ubah tidak boleh memakai *Reserved Font Name* ("Press Start 2P").
- Syarat atribusi pada `LICENSE` repo ini berlaku untuk **kode** Pasti Bangun, bukan untuk font.

## Pustaka

Ringkasan lisensi pustaka utama (untuk rincian lengkap, lihat lisensi masing-masing proyek):

| Pustaka | Lisensi |
| --- | --- |
| Kotlin, Jetpack Compose, Material 3, AndroidX (termasuk CameraX) | Apache License 2.0 |
| ZXing core (pembuat QR pada kartu) | Apache License 2.0 |
| Google ML Kit (pemindai barcode) | Ketentuan Layanan Google ML Kit |
| Robolectric, JUnit (hanya untuk pengujian, tidak ikut di APK) | MIT, Eclipse Public License 1.0 |

Berkas prototype `prototype/PROTOTYPE-qr-card.html` menyertakan pustaka *qrcode-generator* (Kazuhiko Arase, lisensi MIT) hanya untuk keperluan prototype; pustaka ini tidak ikut di dalam aplikasi.

## Suara dan gambar

Semua lagu lofi, suara cuaca, nada alarm, gambar pixel, dan ikon dibuat oleh kode di repo ini sendiri (disintesis atau digambar lewat kode), bukan diambil dari pihak lain.
